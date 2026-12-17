// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

/**
 * 词法单元。
 *
 * <p>{@code start}/{@code end} 是归一化后文本中的偏移，用来判断"紧邻"（隐式调用需要）。
 */
public final class Token {

    public enum Kind {
        NUMBER,
        IDENT,
        PLUS,
        MINUS,
        STAR,
        SLASH,
        BACKSLASH,
        PERCENT,
        CARET,
        BANG,
        LPAREN,
        RPAREN,
        LBRACKET,
        RBRACKET,
        COMMA,
        SEMI,
        EQUALS,
        TILDE,
        AT,
        EOF
    }

    public final Kind kind;
    public final String text;
    public final int start;
    public final int end;

    /** 仅 NUMBER 有值。 */
    public final Rational number;

    Token(Kind kind, String text, int start, int end, Rational number) {
        this.kind = kind;
        this.text = text;
        this.start = start;
        this.end = end;
        this.number = number;
    }

    public boolean is(Kind k) {
        return kind == k;
    }

    @Override
    public String toString() {
        return kind + "(" + text + ")";
    }
}
