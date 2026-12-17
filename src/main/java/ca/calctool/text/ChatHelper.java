// SPDX-License-Identifier: MPL-2.0

package ca.calctool.text;

/**
 * 表达式片段切分。
 *
 * <p>纯字符串逻辑，不依赖 Minecraft。Tab 只作用于"光标所在的表达式片段"，
 * 片段的两端由 {@link #getSmartStartOfSection} / {@link #getEndOfSection} 给出。
 */
public final class ChatHelper {

    /** 替换后聊天框允许的最大长度。 */
    public static final int MAX_LENGTH = 256;

    private ChatHelper() {}

    public static boolean isExprChar(char c) {
        if (Character.isLetterOrDigit(c) || c == '.' || c == ',' || c == ';' || c == '_') {
            return true;
        }
        switch (c) {
            case '+':
            case '-':
            case '*':
            case '/':
            case '%':
            case '^':
            case '=':
            case '[':
            case ']':
            case '(':
            case ')':
            case '~':
            case '@':
            case ':':
            case '!':
            case '\\':
            case '|':
            case '\u221a': // √
            case '\u03c0': // π
                return true;
            default:
                return false;
        }
    }

    public static boolean isOperator(char c) {
        switch (c) {
            case '+':
            case '-':
            case '*':
            case '/':
            case '%':
            case '^':
            case '=':
            case '!':
            case '\\':
                return true;
            default:
                return false;
        }
    }

    /** Walk in one direction so a cursor inside a parenthesis sees the same span as at its end. */
    static int[] bounds(String s, int cursor, ca.calctool.math.UserFunctions functions) {
        int start = 0, depth = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(' || c == '[') depth++;
            if (c == ')' || c == ']') depth = Math.max(0, depth - 1);
            if (depth != 0 || !Character.isWhitespace(c)) continue;
            int end = i;
            while (i + 1 < s.length() && Character.isWhitespace(s.charAt(i + 1))) i++;
            if (end > start && i + 1 < s.length()) {
                char before = s.charAt(end - 1), after = s.charAt(i + 1);
                if (isOperator(before) || isOperator(after)) continue;
                if (after == '(') {
                    int j = end;
                    while (j > start
                            && (Character.isLetterOrDigit(s.charAt(j - 1))
                                    || s.charAt(j - 1) == '_')) j--;
                    String name = s.substring(j, end);
                    if (ca.calctool.math.Builtins.isFunction(name)
                            || (functions != null && functions.has(name))) continue;
                }
            }
            if (cursor <= end) return new int[] {start, end};
            if (cursor <= i) return new int[] {cursor, cursor};
            start = i + 1;
        }
        return new int[] {start, s.length()};
    }

    public static int getSmartStartOfSection(String s, int cursor) {
        return bounds(s, cursor, null)[0];
    }

    public static int getEndOfSection(String s, int cursor) {
        return bounds(s, cursor, null)[1];
    }

    /** 光标所在的完整片段。 */
    public static String getSection(String s, int cursor) {
        return s.substring(getSmartStartOfSection(s, cursor), getEndOfSection(s, cursor));
    }

    /**
     * 用 {@code replacement} 覆盖 {@code [start, end)}，返回新文本。
     *
     * @return 新文本；超过 {@link #MAX_LENGTH} 时返回 {@code null}（调用方应保持原样）
     */
    public static String replaceRange(String s, int start, int end, String replacement) {
        String out = s.substring(0, start) + replacement + s.substring(end);
        return out.length() <= MAX_LENGTH ? out : null;
    }
}
