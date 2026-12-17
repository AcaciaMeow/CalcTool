// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import static ca.calctool.Lang.tr;

import java.util.ArrayList;
import java.util.List;

/**
 * 词法分析。
 *
 * <p>先把全角字符归一化，再切 token。数字字面量在词法阶段就解析成精确有理数。
 */
public final class Lexer {

    private final String src;
    private final Parser.Symbols symbols;
    private int pos;

    private Lexer(String src, Parser.Symbols symbols) {
        this.src = src;
        this.symbols = symbols;
    }

    public static List<Token> tokenize(String text) {
        return tokenize(text, null);
    }

    /**
     * @param symbols 已知名字表；非空时支持「名字带数字」（{@code f2(3)}、参数 {@code p1}）：
     *                字母串后面紧跟的数字，只有在能拼成已知名字时才并入标识符，
     *                否则退回字母串、数字留给字面量（{@code sin2pi} 仍是 {@code sin(2π)}）。
     */
    public static List<Token> tokenize(String text, Parser.Symbols symbols) {
        return new Lexer(normalize(text), symbols).run();
    }

    // ---------------------------------------------------------------- 全角归一化

    public static String normalize(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            sb.append(normalizeChar(c));
        }
        return sb.toString();
    }

    private static char normalizeChar(char c) {
        if (c >= '\uFF10' && c <= '\uFF19') { // ０-９
            return (char) (c - '\uFF10' + '0');
        }
        if (c >= '\uFF21' && c <= '\uFF3A') { // Ａ-Ｚ
            return (char) (c - '\uFF21' + 'A');
        }
        if (c >= '\uFF41' && c <= '\uFF5A') { // ａ-ｚ
            return (char) (c - '\uFF41' + 'a');
        }
        switch (c) {
            case '\uFF0B':
                return '+';
            case '\uFF0D':
                return '-';
            case '\uFF0A':
                return '*';
            case '\uFF0F':
                return '/';
            case '\uFF05':
                return '%';
            case '\uFF3E':
                return '^';
            case '\uFF01':
                return '!';
            case '\uFF08':
                return '(';
            case '\uFF09':
                return ')';
            case '\uFF3B':
                return '[';
            case '\uFF3D':
                return ']';
            case '\uFF0C':
                return ',';
            case '\uFF1B':
                return ';';
            case '\uFF1D':
                return '=';
            case '\uFF3C':
                return '\\';
            case '\u3001':
                return '\\'; // 、 —— 中文标点下按 \ 出来的就是它
            case '\uFF5E':
                return '~';
            case '\u301C':
                return '~';
            case '\uFF20':
                return '@';
            case '\uFF0E':
                return '.';
            case '\uFF1A':
                return ':';
            default:
                return c;
        }
    }

    // ---------------------------------------------------------------- 扫描

    private List<Token> run() {
        List<Token> out = new ArrayList<Token>();
        while (true) {
            skipSpaces();
            if (pos >= src.length()) {
                break;
            }
            int start = pos;
            char c = src.charAt(pos);

            if (isDigit(c)
                    || (c == '.' && pos + 1 < src.length() && isDigit(src.charAt(pos + 1)))) {
                out.add(number(start));
                continue;
            }
            if (isIdentStart(c)) {
                // 名字可能是「字母+数字」混排（f2、chi2pdf、参数 p1）：
                // 先吃掉整段 [字母|数字|_]，再从最长前缀往回找符号表里认识的名字；
                // 数字后紧跟小数点时停住（`asin0.5` 的 0.5 留给数字字面量）。
                int runStart = pos;
                while (pos < src.length()) {
                    char r = src.charAt(pos);
                    if (isIdentLetter(r)) {
                        pos++;
                    } else if (isDigit(r)) {
                        if (pos + 1 < src.length() && src.charAt(pos + 1) == '.') {
                            break;
                        }
                        pos++;
                    } else {
                        break;
                    }
                }
                String run = src.substring(runStart, pos);
                String name = null;
                int end = pos;
                if (symbols != null) {
                    for (int len = run.length(); len >= 1; len--) {
                        String candidate = run.substring(0, len);
                        if (symbols.isFunction(candidate) || symbols.isValue(candidate)) {
                            name = candidate;
                            end = runStart + len;
                            break;
                        }
                    }
                }
                // An explicit numbered call must not silently bind to a shorter prefix after
                // deletion.
                int next = pos;
                while (next < src.length() && Character.isWhitespace(src.charAt(next))) next++;
                if (next < src.length()
                        && src.charAt(next) == '('
                        && isDigit(run.charAt(run.length() - 1))
                        && (name == null || !Builtins.isFunction(name))) {
                    name = run;
                    end = pos;
                }
                if (name == null) {
                    // 没命中：只吃字母/下划线的前缀，数字退回给字面量
                    int len = 0;
                    while (len < run.length() && isIdentLetter(run.charAt(len))) {
                        len++;
                    }
                    name = run.substring(0, len);
                    end = runStart + len;
                }
                out.add(new Token(Token.Kind.IDENT, name, runStart, end, null));
                pos = end;
                continue;
            }
            if (c == '\u03C0') { // π
                pos++;
                out.add(new Token(Token.Kind.IDENT, "\u03C0", start, pos, null));
                continue;
            }

            Token.Kind kind = operator(c);
            if (kind == null) {
                throw CalcException.syntax(tr("syntax.character", c));
            }
            pos++;
            out.add(new Token(kind, String.valueOf(c), start, pos, null));
        }
        out.add(new Token(Token.Kind.EOF, "", src.length(), src.length(), null));
        return out;
    }

    private void skipSpaces() {
        while (pos < src.length() && Character.isWhitespace(src.charAt(pos))) {
            pos++;
        }
    }

    private Token number(int start) {
        while (pos < src.length() && isDigit(src.charAt(pos))) {
            pos++;
        }
        if (pos < src.length() && src.charAt(pos) == '.') {
            pos++;
            while (pos < src.length() && isDigit(src.charAt(pos))) {
                pos++;
            }
        }
        // 科学计数：e 后面必须紧跟可选符号 + 至少一位数字
        if (pos < src.length() && (src.charAt(pos) == 'e' || src.charAt(pos) == 'E')) {
            int save = pos;
            int p = pos + 1;
            if (p < src.length() && (src.charAt(p) == '+' || src.charAt(p) == '-')) {
                p++;
            }
            if (p < src.length() && isDigit(src.charAt(p))) {
                pos = p;
                while (pos < src.length() && isDigit(src.charAt(pos))) {
                    pos++;
                }
            } else {
                pos = save;
            }
        }
        String text = src.substring(start, pos);
        try {
            return new Token(Token.Kind.NUMBER, text, start, pos, Rational.parse(text));
        } catch (NumberFormatException e) {
            throw CalcException.syntax(tr("syntax.number", text));
        }
    }

    private static Token.Kind operator(char c) {
        switch (c) {
            case '+':
                return Token.Kind.PLUS;
            case '-':
                return Token.Kind.MINUS;
            case '*':
                return Token.Kind.STAR;
            case '/':
                return Token.Kind.SLASH;
            case '\\':
                return Token.Kind.BACKSLASH;
            case '%':
                return Token.Kind.PERCENT;
            case '^':
                return Token.Kind.CARET;
            case '!':
                return Token.Kind.BANG;
            case '(':
                return Token.Kind.LPAREN;
            case ')':
                return Token.Kind.RPAREN;
            case '[':
                return Token.Kind.LBRACKET;
            case ']':
                return Token.Kind.RBRACKET;
            case ',':
                return Token.Kind.COMMA;
            case ';':
                return Token.Kind.SEMI;
            case '=':
                return Token.Kind.EQUALS;
            case '~':
                return Token.Kind.TILDE;
            case '@':
                return Token.Kind.AT;
            default:
                return null;
        }
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isIdentStart(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_';
    }

    /**
     * 名字的字母部分：只由字母和下划线组成，数字属于「字面量」。
     *
     * <p>所以 {@code sin30} 切成 {@code sin} + {@code 30}，{@code sin2pi} 切成
     * {@code sin} + {@code 2} + {@code pi}，隐式调用自然成立。名字带数字的
     * 自定义函数/参数由 {@link #tokenize(String, Parser.Symbols)} 的符号表合并处理。
     */
    private static boolean isIdentLetter(char c) {
        return isIdentStart(c);
    }
}
