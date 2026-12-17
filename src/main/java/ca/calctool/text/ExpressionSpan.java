// SPDX-License-Identifier: MPL-2.0

package ca.calctool.text;

import ca.calctool.command.Commands;

import java.util.Locale;
import java.util.regex.Pattern;

/** The preview and replacement must always operate on exactly the same input. */
final class ExpressionSpan {
    final int start, end;
    final boolean command, local;
    private static final Pattern NUMBER =
            Pattern.compile("[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?");

    private ExpressionSpan(int start, int end, boolean command, boolean local) {
        this.start = start;
        this.end = end;
        this.command = command;
        this.local = local;
    }

    static boolean local(String s, boolean alias) {
        String t = s.trim();
        return t.equals("/calctool")
                || t.startsWith("/calctool ")
                || (alias && (t.equals("/c") || t.startsWith("/c ")));
    }

    static ExpressionSpan find(
            String s, int pos, boolean alias, ca.calctool.math.UserFunctions functions) {
        if (pos < 0 || pos > s.length()) return null;
        int i = skip(s, 0);
        if (i == s.length() || s.charAt(i) != '/') {
            int[] bounds = ChatHelper.bounds(s, pos, functions);
            int start = bounds[0], end = bounds[1];
            return start < end ? new ExpressionSpan(start, end, false, false) : null;
        }
        while (i < s.length() && !Character.isWhitespace(s.charAt(i))) i++;
        i = skip(s, i);
        if (i > pos || i == s.length()) return null;
        if (local(s, alias)) {
            int end = trimEnd(s, s.length());
            if (s.regionMatches(true, end - 2, "@a", 0, 2)) end = trimEnd(s, end - 2);
            if (end <= i || pos > end) return null;
            int j = i;
            while (j < end && !Character.isWhitespace(s.charAt(j))) j++;
            String key = s.substring(i, j).toLowerCase(Locale.ROOT);
            if (Commands.isKeyword(key) || key.equals("listbase") || key.equals("?")) return null;
            return new ExpressionSpan(i, end, true, true);
        }

        // Other commands: consume quoted strings, selectors and structured arguments as units.
        while (i < s.length() && i <= pos) {
            int start = i, depth = 0;
            char quote = 0;
            boolean unsafe = false, math = false;
            for (; i < s.length(); i++) {
                char c = s.charAt(i);
                if (quote != 0) {
                    if (c == '\\' && i + 1 < s.length()) i++;
                    else if (c == quote) quote = 0;
                    continue;
                }
                if (depth == 0 && Character.isWhitespace(c)) break;
                if (c == '"' || c == '\'') {
                    quote = c;
                    unsafe = true;
                }
                if ("[]{}:=;".indexOf(c) >= 0) unsafe = true;
                if ("([{".indexOf(c) >= 0) depth++;
                if (")]}".indexOf(c) >= 0) {
                    depth--;
                    if (depth < 0) return null;
                }
                if ("+-*/%^!\\(√".indexOf(c) >= 0) math = true;
            }
            if (pos <= i) {
                if (unsafe || depth != 0) return null;
                String arg = s.substring(start, i);
                if (arg.contains("~") || arg.contains("@")) {
                    if (!Shortcuts.parse(arg).isPresent()) return null;
                } else if (!math
                        || NUMBER.matcher(arg).matches()
                        || arg.startsWith("^")
                        || arg.startsWith("/")
                        || arg.contains("..")) return null;
                return new ExpressionSpan(start, i, true, false);
            }
            i = skip(s, i);
        }
        return null;
    }

    private static int skip(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i;
    }

    private static int trimEnd(String s, int end) {
        while (end > 0 && Character.isWhitespace(s.charAt(end - 1))) end--;
        return end;
    }
}
