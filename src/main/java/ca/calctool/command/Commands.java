// SPDX-License-Identifier: MPL-2.0

package ca.calctool.command;

import static ca.calctool.Lang.tr;

import ca.calctool.config.Config;
import ca.calctool.math.Builtins;
import ca.calctool.math.CalcException;
import ca.calctool.math.Engine;
import ca.calctool.math.Env;
import ca.calctool.math.NumberTheory;
import ca.calctool.math.Testcases;
import ca.calctool.math.UserFunctions;
import ca.calctool.math.Value;
import ca.calctool.text.Shortcuts;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * {@code /c} 命令。
 *
 * <p>这一层不碰 Minecraft：参数是纯文本，输出是若干行带 {@code §} 颜色码的字符串，
 * 游戏里再由聊天层逐行发出去。
 */
public final class Commands {

    /** 命令前缀，注册到 Brigadier 时用。 */
    public static final String NAME = "c";

    /** 子命令（也是补全列表）。 */
    public static final String[] KEYWORDS = UserFunctions.SUBCOMMANDS.toArray(new String[0]);

    public static boolean isKeyword(String word) {
        for (String keyword : KEYWORDS) {
            if (keyword.equals(word)) {
                return true;
            }
        }
        return false;
    }

    /** 一次分派的结果。 */
    public static final class Reply {
        /** false 表示不是本模组的命令，交给服务端。 */
        public final boolean handled;

        public final List<String> lines;

        /** 非 null = 这条回复要作为普通聊天消息发给别人（{@code /c … @a}），逐行一条。 */
        public final List<String> broadcast;

        /** Private messages must never be passed to the public chat sender. */
        public final List<String> whispers;

        /** 行号 → 该行里可以点击复制的子串（按出现顺序）；只影响客户端显示。 */
        public final Map<Integer, List<String>> copies = new LinkedHashMap<Integer, List<String>>();

        /** Styled help rows share the same plain text as the standalone command API. */
        public final Map<Integer, List<HelpBook.Part>> parts = new LinkedHashMap<>();

        private Reply(boolean handled, List<String> lines, List<String> broadcast) {
            this(handled, lines, broadcast, null);
        }

        private Reply(
                boolean handled,
                List<String> lines,
                List<String> broadcast,
                List<String> whispers) {
            this.whispers = whispers;
            this.handled = handled;
            this.lines = lines;
            this.broadcast = broadcast;
        }

        /** 标记第 {@code line} 行里这些子串可以点击复制。 */
        public Reply copy(int line, String... texts) {
            if (texts == null) {
                return this;
            }
            List<String> out = new ArrayList<String>(texts.length);
            for (String text : texts) {
                if (text != null && !text.isEmpty()) {
                    out.add(text);
                }
            }
            if (!out.isEmpty()) {
                copies.put(line, out);
            }
            return this;
        }

        public static Reply no() {
            return new Reply(false, new ArrayList<String>(0), null);
        }

        public static Reply of(String... lines) {
            List<String> out = new ArrayList<String>(lines.length);
            for (String line : lines) {
                if (line != null && !line.isEmpty()) {
                    out.add(line);
                }
            }
            return new Reply(true, out, null);
        }

        public static Reply of(List<String> lines) {
            return new Reply(true, lines, null);
        }

        Reply withBroadcast(List<String> texts) {
            return withDelivery(texts, null);
        }

        Reply withWhispers(String player, List<String> texts) {
            List<String> commands = new ArrayList<>();
            for (String text : texts) commands.add("msg " + player + " " + text);
            return withDelivery(null, commands);
        }

        private Reply withDelivery(List<String> texts, List<String> commands) {
            Reply out = new Reply(handled, lines, texts, commands);
            out.copies.putAll(copies);
            out.parts.putAll(parts);
            return out;
        }

        Reply withBroadcast(String text) {
            List<String> texts = new ArrayList<String>(1);
            if (text != null && !text.isEmpty()) {
                texts.add(text);
            }
            return withBroadcast(texts);
        }

        /** 多行文本按 {@code \n} 拆开。 */
        public static Reply ofText(String text) {
            List<String> out = new ArrayList<String>();
            if (text != null) {
                for (String line : text.split("\n", -1)) {
                    if (!line.isEmpty()) {
                        out.add(line);
                    }
                }
            }
            return new Reply(true, out, null);
        }
    }

    /** 命令层依赖的运行时状态，游戏里由模组入口创建一次。 */
    public static final class Context {
        public final Env env;
        public final UserFunctions functions;
        public final Path configFile;
        public final Consumer<String> log;
        public Config config;

        /** 游戏内由兼容层注入；纯测试里可以是 {@code null}。 */
        public Shortcuts.World world;

        private java.lang.ref.WeakReference<Object> connection =
                new java.lang.ref.WeakReference<>(null);
        private final java.util.Set<String> notified = new java.util.HashSet<>();

        public void warnConflicts(Consumer<String> sink) {
            List<String> conflicts = functions.takeConflicts();
            if (conflicts.isEmpty()) return;
            Object session = world == null ? null : world.sessionIdentity();
            if (connection.get() != session) {
                notified.clear();
                connection = new java.lang.ref.WeakReference<>(session);
            }
            for (String name : conflicts)
                if (notified.add(name))
                    sink.accept(tr("command.conflict", name, Config.FUNCTIONS_FILE));
        }

        /** 本次 {@code /c … @a} 要求把结果发到聊天（由 {@link Commands#handle} 临时置位）。 */
        public boolean broadcastWanted;

        public HelpBook.Metrics metrics = new HelpBook.Metrics() {};

        public Context(
                Env env,
                Config config,
                UserFunctions functions,
                Path configFile,
                Consumer<String> log) {
            this.env = env;
            this.config = config;
            this.functions = functions;
            this.configFile = configFile;
            this.log = log;
        }

        public Engine engine() {
            return new Engine(env, config.mode(), config.decimalDigits, functions);
        }

        /** @return 保存失败的提示，成功返回 null */
        public String save(String name, UserFunctions.Function value) {
            try {
                if (name != null) config.saveDefinition(name, value, functions);
                else config.saveBase();
                return null;
            } catch (IOException e) {
                return e.getMessage();
            }
        }
    }

    private Commands() {}

    public static boolean matches(String message) {
        String t = message == null ? "" : message.trim();
        return t.equals("/" + NAME) || t.startsWith("/" + NAME + " ");
    }

    /** @return 命令体（{@code /c} 之后的文本）；不是本模组的命令返回 null */
    public static String bodyOf(String message) {
        String t = message == null ? "" : message.trim();
        if (t.equals("/" + NAME)) {
            return "";
        }
        if (t.startsWith("/" + NAME + " ")) {
            return t.substring(NAME.length() + 2).trim();
        }
        return null;
    }

    public static Reply handle(String message, Context ctx) {
        String body = bodyOf(message);
        if (body == null) {
            return Reply.no();
        }
        body = body.trim();
        boolean toChat = body.toLowerCase(Locale.ROOT).endsWith("@a");
        if (toChat) {
            body = body.substring(0, body.length() - 2).trim();
        }
        if (body.isEmpty()) {
            return toChat ? Reply.of(tr("command.broadcast_empty")) : help("", ctx);
        }
        ctx.broadcastWanted = toChat;
        Reply reply;
        try {
            reply = route(body, ctx);
        } finally {
            ctx.broadcastWanted = false;
        }
        ctx.warnConflicts(reply.lines::add);
        if (toChat && reply.handled && reply.broadcast == null) {
            reply.lines.add(tr("command.no_broadcast"));
        }
        return reply;
    }

    private static Reply route(String body, Context ctx) {
        String head = firstWord(body);
        String rest = body.substring(head.length()).trim();
        String key = head.toLowerCase(Locale.ROOT);
        if (UserFunctions.isCommand(key)) ctx.functions.invoked(key);
        switch (key) {
            case "here":
            case "look":
                return PositionCommand.run(key, rest, ctx);
            case "def":
                return FunctionCommand.define(rest, ctx);
            case "del":
                return FunctionCommand.delete(rest, ctx);
            case "listcustom":
                return FunctionCommand.listCustom(rest, ctx);
            case "listnative":
            case "listbase":
                return FunctionCommand.listBuiltins();
            case "signal":
                return SignalCommand.query(rest, ctx);
            case "signallist":
                return SignalCommand.list(rest, ctx);
            case "config":
                return ConfigCommand.run(rest, ctx);
            case "reload":
                return ConfigCommand.reload(ctx);
            case "help":
            case "?":
                return help(rest, ctx);
            case "testcases":
                return Reply.ofText(Testcases.runAll());
            case "factor":
                return numberTheory(rest, ctx);
            default:
                Optional<Shortcuts.Token> token = plainShortcut(body);
                return token.isPresent() ? shortcut(token.get(), ctx) : call(body, ctx);
        }
    }

    /** {@code /c ~~} 这类不带位数、不带 * / 的快捷。 */
    private static Optional<Shortcuts.Token> plainShortcut(String body) {
        Optional<Shortcuts.Token> token = Shortcuts.parse(body);
        if (!token.isPresent()) {
            return Optional.empty();
        }
        Shortcuts.Token t = token.get();
        if (t.digits != 0 || t.hasScale()) {
            return Optional.empty();
        }
        return token;
    }

    private static Reply shortcut(Shortcuts.Token token, Context ctx) {
        if (ctx.world == null) {
            return Reply.of(tr("command.world_needed"));
        }
        Optional<String> rendered = Shortcuts.render(token, ctx.world);
        if (!rendered.isPresent()) {
            return Reply.of(tr("command.no_target"));
        }
        return Reply.of("§f" + rendered.get());
    }

    /**
     * {@code /c factor}：输入先当表达式求值，必须是 2..Long.MAX（64 位正整数）。
     * 与数值体系独立：不算 Tab、不进 {@code ans}、不进预览。质数会在结果里直接说明。
     */
    private static Reply numberTheory(String rest, Context ctx) {
        if (rest.isEmpty()) {
            return Reply.of(tr("command.factor.usage"));
        }
        try {
            Value v = ctx.engine().evaluate(rest).value;
            if (!v.isExact() || !v.asExact().isInteger()) {
                return Reply.of(tr("command.factor.integer"));
            }
            BigInteger n = v.asExact().numerator();
            if (n.compareTo(BigInteger.valueOf(2)) < 0 || n.compareTo(NumberTheory.MAX) > 0) {
                return Reply.of(tr("command.factor.range"));
            }
            String[] line = NumberTheory.factorLine(n, NumberTheory.deadline());
            Reply reply = Reply.of(line[0]).copy(0, line[1]);
            return ctx.broadcastWanted ? reply.withBroadcast(plain(line[0])) : reply;
        } catch (CalcException e) {
            return Reply.of("§c" + e.getMessage());
        }
    }

    /** Used by Enter, preview and Shift+Tab. Keep explicit calls and variable expressions intact. */
    public static String expression(String body, UserFunctions functions) {
        String head = firstWord(body);
        if (!functions.has(head) && !Builtins.isFunction(head)) return body;
        String rest = body.substring(head.length()).trim();
        if (rest.isEmpty()) return functions.isZeroArg(head) ? body : head + "()";
        if (rest.startsWith("(")
                || (functions.isZeroArg(head) && "+-*/%^!".indexOf(rest.charAt(0)) >= 0))
            return body;
        // Shorthand calls keep whitespace as an argument separator outside parentheses.
        StringBuilder expr = new StringBuilder(head).append('(');
        int depth = 0;
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (c == '(' || c == '[') depth++;
            if (c == ')' || c == ']') depth--;
            if (depth == 0 && Character.isWhitespace(c)) {
                expr.append(',');
                while (i + 1 < rest.length() && Character.isWhitespace(rest.charAt(i + 1))) i++;
            } else expr.append(c);
        }
        return expr.append(')').toString();
    }

    private static Reply call(String body, Context ctx) {
        String expr = expression(body, ctx.functions);
        String shown = ctx.functions.has(firstWord(body)) ? body : expr;
        try {
            return calcReply(shown, ctx.engine().evaluateAndRemember(expr), ctx);
        } catch (CalcException e) {
            if (e.kind() == CalcException.Kind.HELP) {
                return Reply.of("§e" + e.getMessage());
            }
            List<String> lines = new ArrayList<String>();
            lines.add("§f" + shown);
            lines.add("§c" + e.getMessage());
            return Reply.of(lines).copy(0, shown);
        }
    }

    /** 先回显原式，再给 {@code = 结果}。 */
    private static Reply calcReply(String shown, Engine.Result result, Context ctx) {
        List<String> lines = new ArrayList<String>();
        lines.add("§f" + shown);
        lines.add("§e= §f" + result.primary());
        Reply reply = Reply.of(lines).copy(0, shown).copy(1, result.primary());
        if (result.hasFraction()) {
            lines.add(tr("command.fraction", result.fraction));
            reply.copy(2, result.fraction);
        }
        return ctx.broadcastWanted ? reply.withBroadcast(shown + " = " + result.primary()) : reply;
    }

    public static int helpPageCount() {
        return HelpBook.count();
    }

    private static Reply help(String query, Context ctx) {
        return HelpBook.open(query, ctx);
    }

    /** 去掉 {@code §x} 颜色码，得到能直接发到聊天的纯文本。 */
    static String plain(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u00a7' && i + 1 < s.length()) {
                i++;
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    private static String firstWord(String s) {
        int sp = indexOfSpace(s);
        return sp < 0 ? s : s.substring(0, sp);
    }

    static int indexOfSpace(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == ' ' || s.charAt(i) == '\t') {
                return i;
            }
        }
        return -1;
    }
}
