// SPDX-License-Identifier: MPL-2.0

package ca.calctool.text;

import static ca.calctool.Lang.tr;

import ca.calctool.command.Commands;
import ca.calctool.math.Engine;

import java.util.ArrayList;
import java.util.List;

/**
 * 聊天层的一次"会话"：把三件事串起来，但一行 Minecraft 代码都不碰。
 *
 * <ul>
 *   <li><b>Tab</b> —— 交给 {@link TabController}，返回 {@code null} 表示把按键让给原版</li>
 *   <li><b>发送</b> —— 命中 {@code /c} 就地处理，其它消息原样放行</li>
 *   <li><b>预览</b> —— 输入框上方的那几行提示</li>
 * </ul>
 *
 * <p>{@code compat} 层只负责"把输入框的文本和光标交上来、把结果写回去"。
 */
public final class ChatSession {

    private static final List<String> NO_LINES = java.util.Collections.emptyList();

    /** 一条聊天消息的上限（原版 256）。 */
    private static final int MAX_CHAT_LENGTH = 256;

    /** {@code @a} 最多发这么多行，防止一屏几十行刷屏。 */
    private static final int MAX_BROADCAST_LINES = 20;

    private final TabController tabs;
    private final Commands.Context context;

    /** 把文本当普通聊天发出去；{@code null} = 没有连接（单测）。 */
    private final java.util.function.Consumer<String> chatSender, commandSender;

    /** 预览在后台线程算，避免 1 秒级的重算式卡住渲染。 */
    private final java.util.concurrent.ScheduledThreadPoolExecutor previewPool =
            new java.util.concurrent.ScheduledThreadPoolExecutor(
                    1,
                    runnable -> {
                        Thread thread = new Thread(runnable, "calctool-preview");
                        thread.setDaemon(true);
                        return thread;
                    });

    private java.util.concurrent.Future<?> pending;
    private final Object previewLock = new Object();
    private String previewText;
    private int previewCursor = -1;
    private List<String> previewLines = NO_LINES;
    private int previewGeneration;

    public ChatSession(Engine engine, Commands.Context context) {
        this(engine, context, null);
    }

    public ChatSession(
            Engine engine,
            Commands.Context context,
            java.util.function.Consumer<String> chatSender) {
        this(engine, context, chatSender, null);
    }

    public ChatSession(
            Engine engine,
            Commands.Context context,
            java.util.function.Consumer<String> chatSender,
            java.util.function.Consumer<String> commandSender) {
        this.commandSender = commandSender;
        previewPool.setRemoveOnCancelPolicy(true);
        this.tabs = new TabController(engine);
        this.context = context;
        this.chatSender = chatSender;
    }

    /** 按 Tab；{@code null} = 不拦截。 */
    public TabController.Outcome tab(String text, int cursor, Shortcuts.World world) {
        return tab(text, cursor, world, false);
    }

    public TabController.Outcome tab(
            String text, int cursor, Shortcuts.World world, boolean reverse) {
        return tabs.press(text, cursor, world, reverse, context.config.shortCommand);
    }

    /** 上一次 Tab 没反应的原因（屏幕下方提示用）；{@code null} 表示无需提示。 */
    public String lastMessage() {
        return tabs.lastMessage();
    }

    /** 输入框内容被用户改过（含每次按键）；循环作废，后台预览的结果也作废。 */
    public void edited() {
        tabs.reset();
        synchronized (previewLock) {
            previewGeneration++;
            if (pending != null) pending.cancel(true);
            previewText = null;
            previewLines = NO_LINES;
        }
    }

    public boolean local(String text) {
        return ExpressionSpan.local(text, context.config.shortCommand);
    }

    public Commands.Reply send(String message) {
        if (message == null || !local(message)) {
            return null;
        }
        String trimmed = message.trim().replaceFirst("^/calctool(?= |$)", "/c");
        String prefix = "/" + Commands.NAME;
        if (!trimmed.equals(prefix) && !trimmed.startsWith(prefix + " ")) {
            return null;
        }
        edited();
        Commands.Reply reply = Commands.handle(trimmed, context);
        ca.calctool.math.Limits.setExactDigits(context.config.exactDigits);
        tabs.refresh(context.engine());
        if (reply.whispers != null) {
            if (commandSender == null) reply.lines.add(tr("chat.disconnected"));
            else if (reply.whispers.stream().anyMatch(cmd -> cmd.length() + 1 > MAX_CHAT_LENGTH))
                reply.lines.add(tr("chat.length", MAX_CHAT_LENGTH));
            else reply.whispers.forEach(commandSender);
        } else if (reply.broadcast != null && !reply.broadcast.isEmpty()) {
            if (chatSender == null) {
                reply.lines.add(tr("chat.disconnected"));
            } else if (reply.broadcast.size() > MAX_BROADCAST_LINES) {
                reply.lines.add(tr("chat.lines", reply.broadcast.size(), MAX_BROADCAST_LINES));

            } else if (tooLong(reply.broadcast)) {
                reply.lines.add(tr("chat.length", MAX_CHAT_LENGTH));
            } else {
                for (String text : reply.broadcast) {
                    chatSender.accept(text);
                }
            }
        }
        return reply;
    }

    private static boolean tooLong(List<String> texts) {
        for (String text : texts) {
            if (text.length() > MAX_CHAT_LENGTH) {
                return true;
            }
        }
        return false;
    }

    /** 预览行；没有可显示的内容时返回空表（由渲染层决定画不画）。同步版，测试用。 */
    public List<String> preview(String text, int cursor, Shortcuts.World world) {
        if (!context.config.displayAbove) return NO_LINES;
        if (tabs.isCycleActive() && !tabs.matches(text, cursor)) edited();
        if (tabs.isCycleActive()) {
            return cycleLines();
        }
        ExpressionSpan span =
                ExpressionSpan.find(text, cursor, context.config.shortCommand, context.functions);
        String section = sectionAt(text, span);
        if (section == null) {
            return NO_LINES;
        }
        return evaluateLines(section, snapshot(), span.local);
    }

    /**
     * 渲染层用的预览：重算式丢到后台线程，输入一变就作废旧结果（代际号）。
     *
     * <p>第一帧返回的可能是空表，算完后下一帧才显示；这样 1 秒级的表达式不会卡住画面。
     */
    public List<String> previewAsync(String text, int cursor, Shortcuts.World world) {
        if (!context.config.displayAbove) return NO_LINES;
        if (tabs.isCycleActive() && !tabs.matches(text, cursor)) edited();
        if (tabs.isCycleActive()) {
            return cycleLines();
        }
        ExpressionSpan span =
                ExpressionSpan.find(text, cursor, context.config.shortCommand, context.functions);
        String section = sectionAt(text, span);
        if (section == null) {
            return NO_LINES;
        }
        synchronized (previewLock) {
            if (section.equals(previewText) && cursor == previewCursor) {
                return previewLines;
            }
            previewText = section;
            previewCursor = cursor;
            previewLines = NO_LINES;
            final int generation = ++previewGeneration;
            final String body = section;
            final Engine engine = snapshot();
            if (pending != null) pending.cancel(true);
            pending =
                    previewPool.schedule(
                            () -> {
                                List<String> lines = evaluateLines(body, engine, span.local);
                                synchronized (previewLock) {
                                    if (generation == previewGeneration) {
                                        previewLines = lines;
                                    }
                                }
                            },
                            50,
                            java.util.concurrent.TimeUnit.MILLISECONDS);
            return NO_LINES;
        }
    }

    /** Keep the same anchor when Tab inserts an ellipsis or appends after '='. */
    public int previewStart(String text, int cursor) {
        if (tabs.matches(text, cursor)) return tabs.cycleStart();
        ExpressionSpan span =
                ExpressionSpan.find(text, cursor, context.config.shortCommand, context.functions);
        return span == null ? cursor : span.start;
    }

    private String sectionAt(String text, ExpressionSpan span) {
        if (span == null) return null;
        String section = text.substring(span.start, span.end);
        if (section.indexOf('~') >= 0 || section.indexOf('@') >= 0) {
            return null;
        }
        return section;
    }

    private Engine snapshot() {
        ca.calctool.math.Env env = new ca.calctool.math.Env();
        if (context.env.hasAns()) env.setAns(context.env.ans());
        return new Engine(
                env,
                context.config.mode(),
                context.config.decimalDigits,
                context.functions.snapshot());
    }

    private List<String> evaluateLines(String section, Engine engine, boolean local) {
        List<String> lines = new ArrayList<String>();
        String name = section.trim().replaceFirst("\\($", "");
        if (ca.calctool.math.Builtins.isFunction(name)) {
            lines.add("§7" + ca.calctool.math.Builtins.help(name));
            return lines;
        }
        try {
            Engine.Result result =
                    ca.calctool.math.Limits.timed(
                            100,
                            () ->
                                    engine.evaluate(
                                            local
                                                    ? Commands.expression(
                                                            section, engine.functions())
                                                    : section));
            return resultLines(result, section, "source");
        } catch (RuntimeException halfTyped) {
            // 半截表达式很正常，预览静默
        }
        return lines;
    }

    private List<String> cycleLines() {
        return resultLines(tabs.cycleResult(), tabs.cycleSource(), tabs.currentLabel());
    }

    // The three display rows stay put even when Tab skips duplicate or unavailable values.
    private static List<String> resultLines(Engine.Result result, String source, String current) {
        return java.util.Arrays.asList(
                row("decimal", result.decimal, current),
                row("fraction", result.fraction, current),
                row("source", source, current));
    }

    private static String row(String label, String text, String current) {
        String marker = label.equals(current) ? "§e▶ " : "§7  ";
        return marker + tr("preview." + label) + (text == null ? " §8—" : " §f" + text);
    }

    public TabController tabs() {
        return tabs;
    }
}
