// SPDX-License-Identifier: MPL-2.0

package ca.calctool.text;

import static ca.calctool.Lang.tr;

import ca.calctool.math.Builtins;
import ca.calctool.math.CalcException;
import ca.calctool.math.Engine;

import java.util.Optional;

/**
 * Tab 三态状态机。
 *
 * <p>一次 Tab 把光标所在片段替换成"小数"形态；再按 Tab 依次切到"分数"、"原式"。
 * 片段以 {@code =} 结尾时改为**追加**：表达式留着，结果接在 {@code =} 后面。
 *
 * <p>本类不碰 Minecraft 的 {@code TextFieldWidget}，只做字符串进、字符串出，
 * 方便直接用 JDK 单测。
 */
public final class TabController {

    /** 一次 Tab 的结果。 */
    public static final class Outcome {
        /** 替换后的完整文本。 */
        public final String text;

        /** 替换后的光标位置。 */
        public final int cursor;

        /** 这次插入了什么。 */
        public final String inserted;

        /** 当前态：{@code decimal} / {@code fraction} / {@code source}（追加模式下原式态是空串）。 */
        public final String state;

        /** 求值结果；快捷替换时为 {@code null}。 */
        public final Engine.Result value;

        Outcome(String text, int cursor, String inserted, String state, Engine.Result value) {
            this.text = text;
            this.cursor = cursor;
            this.inserted = inserted;
            this.state = state;
            this.value = value;
        }
    }

    private static final String[] NO_STATES = new String[0];

    private Engine engine;

    void refresh(Engine next) {
        reset();
        engine = next;
    }

    boolean matches(String text, int cursor) {
        return active && text.equals(fullText) && cursor == cursorAfter;
    }

    private boolean active;
    private String fullText;
    private int cursorAfter;
    private int spanStart;
    private int spanEnd;
    private String[] states = NO_STATES;
    private String[] labels = NO_STATES;
    private int index;
    private Engine.Result value;
    private String original;
    private int originalStart;

    Engine.Result cycleResult() {
        return value;
    }

    String cycleSource() {
        return original;
    }

    int cycleStart() {
        return originalStart;
    }

    String currentLabel() {
        return labels[index];
    }

    /**
     * 快捷替换后的完整文本。只要输入框还是这段文本，Tab 一律不拦截——
     * 用户想对替换结果再做计算，得先动一下文本。
     */
    private String shortcutText;

    /** 最近一次 Tab「没反应」的原因（纯文本，给屏幕下方的行动栏提示用）；没有就给 null。 */
    private String lastMessage;

    public TabController(Engine engine) {
        this.engine = engine;
    }

    /** 用户改了输入框，循环作废。 */
    public void reset() {
        active = false;
        states = NO_STATES;
        labels = NO_STATES;
        value = null;
        original = null;
        shortcutText = null;
    }

    /** 输入框内容变了；快捷留下的"免拦截"标记只在原文没动时有效。 */
    private boolean stillShortcutText(String text) {
        if (shortcutText == null) {
            return false;
        }
        if (text.equals(shortcutText)) {
            return true;
        }
        shortcutText = null;
        return false;
    }

    /** 上一次 Tab 为什么没反应；{@code null} 表示"本来就该静默"。 */
    public String lastMessage() {
        return lastMessage;
    }

    public boolean isCycleActive() {
        return active;
    }

    /** 循环态的文本（预览用）。 */
    public String[] states() {
        return states.clone();
    }

    /** 循环态的名字：decimal / fraction / source。 */
    public String[] labels() {
        return labels.clone();
    }

    /** 当前处于第几态。 */
    public int index() {
        return index;
    }

    /**
     * 按一次 Tab。
     *
     * @return 需要改写输入框时返回结果；返回 {@code null} 表示"不处理"（把 Tab 让给原版补全）
     */
    public Outcome press(String text, int cursor, Shortcuts.World world) {
        return press(text, cursor, world, false);
    }

    public Outcome press(String text, int cursor, Shortcuts.World world, boolean reverse) {
        return press(text, cursor, world, reverse, true);
    }

    Outcome press(String text, int cursor, Shortcuts.World world, boolean reverse, boolean alias) {
        lastMessage = null;
        if (stillShortcutText(text)) {
            return null;
        }
        if (active && text.equals(fullText) && cursor == cursorAfter) {
            return advance(text, reverse);
        }
        reset();
        return start(text, cursor, world, alias);
    }

    private Outcome start(String text, int cursor, Shortcuts.World world, boolean alias) {
        ExpressionSpan span = ExpressionSpan.find(text, cursor, alias, engine.functions());
        if (span == null) return null;
        int start = span.start, end = span.end;
        String section = text.substring(start, end);

        Optional<Shortcuts.Token> shortcut = Shortcuts.parse(section);
        if (shortcut.isPresent()) {
            return replaceShortcut(text, start, end, shortcut.get(), world);
        }
        // 片段里带快捷符却不是合法快捷（例如 ~~+1）→ 不处理，避免元组被当成乘法
        if (section.indexOf('~') >= 0 || section.indexOf('@') >= 0) {
            lastMessage = tr("chat.shortcut");
            return null;
        }

        boolean append = section.endsWith("=");
        if (!append && isPlainNumber(section)) {
            return null;
        }
        Engine.Result result;
        try {
            result =
                    engine.evaluate(
                            span.local
                                    ? ca.calctool.command.Commands.expression(
                                            section, engine.functions())
                                    : section);
        } catch (CalcException error) {
            lastMessage = explain(error, section);
            return null;
        }

        if (span.command && result.value.isText() && !span.local) return null;
        buildStates(result, append ? "" : section, span.command);
        if (append) {
            // 原式留着，结果接在后面；"原式"态 = 把追加的那段删掉
            spanStart = end;
            spanEnd = end;
        } else {
            spanStart = start;
            spanEnd = end;
        }
        index = 0;
        value = result;
        original = section;
        originalStart = start;
        String inserted = states[0];
        String out = text.substring(0, spanStart) + inserted + text.substring(spanEnd);
        if (out.length() > ChatHelper.MAX_LENGTH) {
            states = NO_STATES;
            lastMessage = tr("chat.too_long", ChatHelper.MAX_LENGTH);
            return null;
        }
        spanEnd = spanStart + inserted.length();
        String state = stateName(0);
        rememberIfNumeric(state, result);
        markActive(out, spanStart + inserted.length());
        return new Outcome(out, cursorAfter, inserted, state, result);
    }

    private Outcome advance(String text, boolean reverse) {
        if (states.length == 0) {
            reset();
            return null;
        }
        int next = (index + (reverse ? states.length - 1 : 1)) % states.length;
        String inserted = states[next];
        String out = text.substring(0, spanStart) + inserted + text.substring(spanEnd);
        if (out.length() > ChatHelper.MAX_LENGTH) {
            lastMessage = tr("chat.too_long", ChatHelper.MAX_LENGTH);
            return null;
        }
        index = next;
        spanEnd = spanStart + inserted.length();
        String state = stateName(next);
        rememberIfNumeric(state, value);
        markActive(out, spanEnd);
        return new Outcome(out, cursorAfter, inserted, state, value);
    }

    private Outcome replaceShortcut(
            String text, int start, int end, Shortcuts.Token token, Shortcuts.World world) {
        Optional<String> rendered = Shortcuts.render(token, world);
        if (!rendered.isPresent()) {
            lastMessage = tr("chat.target");
            return null;
        }
        String inserted = rendered.get();
        String out = text.substring(0, start) + inserted + text.substring(end);
        if (out.length() > ChatHelper.MAX_LENGTH) {
            lastMessage = tr("chat.too_long", ChatHelper.MAX_LENGTH);
            return null;
        }
        reset();
        cursorAfter = start + inserted.length();
        fullText = out;
        shortcutText = out;
        return new Outcome(out, cursorAfter, inserted, "shortcut", null);
    }

    /** 把求值失败翻译成一句给玩家看的话；自带函数用错了附上正确写法。 */
    private static String explain(CalcException error, String section) {
        String message = error.getMessage();
        CalcException.Kind kind = error.kind();
        if (kind == CalcException.Kind.HELP) {
            return message;
        }
        if (kind == CalcException.Kind.NOT_A_CALL
                || kind == CalcException.Kind.NEEDS_ARGS
                || kind == CalcException.Kind.BAD_ARGS) {
            String name = leadingWord(section);
            if (name != null
                    && Builtins.isFunction(name)
                    && !message.contains(Builtins.usage(name))) {
                message = tr("chat.usage", message, Builtins.usage(name));
            }
        }
        return message;
    }

    private static String leadingWord(String section) {
        int i = 0;
        while (i < section.length()) {
            char c = section.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_') {
                i++;
            } else {
                break;
            }
        }
        return i == 0 ? null : section.substring(0, i);
    }

    private void markActive(String text, int cursor) {
        active = true;
        fullText = text;
        cursorAfter = cursor;
    }

    private void rememberIfNumeric(String state, Engine.Result result) {
        if (result != null && ("decimal".equals(state) || "fraction".equals(state))) {
            engine.remember(result.value);
        }
    }

    private String stateName(int at) {
        return labels[at];
    }

    /**
     * 造出循环态与各自的标签。相邻重复态合并（例如 {@code 1/3} 的分数态就是原式，
     * 不必再多出一格）。
     */
    private void buildStates(Engine.Result result, String source, boolean command) {
        java.util.List<String> texts = new java.util.ArrayList<String>(3);
        java.util.List<String> tags = new java.util.ArrayList<String>(3);
        String decimal = result.decimal;
        if (command && !result.value.isText()) {
            if (decimal.endsWith("…")) decimal = decimal.substring(0, decimal.length() - 1);
            decimal = new java.math.BigDecimal(decimal).stripTrailingZeros().toPlainString();
        }
        add(texts, tags, decimal, "decimal");
        if (result.hasFraction()) {
            add(texts, tags, result.fraction, "fraction");
        }
        add(texts, tags, source, "source");
        states = texts.toArray(new String[0]);
        labels = tags.toArray(new String[0]);
    }

    private static void add(
            java.util.List<String> texts, java.util.List<String> tags, String text, String tag) {
        if (!texts.isEmpty() && texts.get(texts.size() - 1).equals(text)) {
            return;
        }
        texts.add(text);
        tags.add(tag);
    }

    private static boolean isPlainNumber(String s) {
        boolean dot = false;
        boolean digit = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                digit = true;
            } else if (c == '.' && !dot) {
                dot = true;
            } else {
                return false;
            }
        }
        return digit;
    }
}
