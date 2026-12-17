// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import static ca.calctool.Lang.tr;

import java.util.ArrayList;
import java.util.List;

/**
 * 递归下降解析器。
 *
 * <pre>
 * expression    → additive
 * additive      → multiplicative (('+'|'-') multiplicative)*
 * multiplicative→ implicit (('*'|'/'|'\'|'%') implicit)*
 * implicit      → power (power)*               // 隐式乘法：比 * / 紧、比 ^ 松
 * power         → unary ('^' power)?           // 右结合
 * unary         → ('-'|'+') unary | postfix
 * postfix       → primary ('!' | '%' | 'deg' | 'rad')*
 * primary       → NUMBER | IDENT [(args)] | '(' expression ')'
 * </pre>
 */
public final class Parser {

    /** 解析器需要知道的符号表（内置 + 用户定义）。 */
    public interface Symbols {
        boolean isFunction(String name);

        boolean isValue(String name);
    }

    private final List<Token> tokens;
    private final Symbols symbols;
    private int idx;

    private Parser(List<Token> tokens, Symbols symbols) {
        this.tokens = tokens;
        this.symbols = symbols;
    }

    public static Nodes.Node parse(String text, Symbols symbols) {
        List<Token> tokens = Lexer.tokenize(text, symbols);
        for (int i = 1; i < tokens.size(); i++) {
            if (tokens.get(i - 1).is(Token.Kind.NUMBER) && tokens.get(i).is(Token.Kind.NUMBER))
                throw CalcException.syntax(tr("syntax.adjacent"));
        }
        Parser p = new Parser(tokens, symbols);
        Nodes.Node node = p.expression();
        Token t = p.peek();
        if (!t.is(Token.Kind.EOF)) {
            if (t.is(Token.Kind.EQUALS)) {
                throw CalcException.syntax(tr("syntax.equals"));
            }
            if (t.is(Token.Kind.TILDE) || t.is(Token.Kind.AT)) {
                throw CalcException.syntax(tr("syntax.shortcut"));
            }
            throw CalcException.syntax(tr("syntax.unexpected", t.text));
        }
        return node;
    }

    // ---------------------------------------------------------------- 各层

    private Nodes.Node expression() {
        return additive();
    }

    private Nodes.Node additive() {
        Nodes.Node left = multiplicative();
        while (true) {
            Token t = peek();
            if (t.is(Token.Kind.PLUS) || t.is(Token.Kind.MINUS)) {
                idx++;
                Nodes.Node right = multiplicative();
                left = new Nodes.Binary(t.text.charAt(0), left, right, false);
            } else {
                return left;
            }
        }
    }

    private Nodes.Node multiplicative() {
        Nodes.Node left = implicit(false);
        while (true) {
            Token t = peek();
            if (t.is(Token.Kind.STAR) || t.is(Token.Kind.SLASH) || t.is(Token.Kind.BACKSLASH)) {
                idx++;
                Nodes.Node right = implicit(false);
                left = new Nodes.Binary(t.text.charAt(0), left, right, false);
            } else if (t.is(Token.Kind.PERCENT) && startsOperand(peek(1))) {
                // 取余：% 后面跟着能开始一个操作数的 token
                idx++;
                Nodes.Node right = implicit(false);
                left = new Nodes.Binary('%', left, right, false);
            } else {
                return left;
            }
        }
    }

    /**
     * 隐式乘法层：并列的乘方单元。
     *
     * <p>优先级高于 {@code * / \ %}、低于 {@code ^}：{@code 1/2pi} 是 {@code 1/(2π)}，
     * {@code 2pi^2} 是 {@code 2π²}。
     *
     * @param inCallArgs 为 true 时表示这是"函数名的隐式实参"，遇到下一个函数名就收手
     *                   （{@code sin2pi=sin(2π)}、{@code 2sin30cos60=2·sin30·cos60}）
     */
    private Nodes.Node implicit(boolean inCallArgs) {
        Nodes.Node left = unary();
        while (true) {
            Token t = peek();
            if (!startsPrimary(t)) {
                return left;
            }
            // 函数名的隐式实参是一个隐式乘积，但下一个因子是函数名时到此为止：
            // sin2pi=sin(2π)、sin30cos60=sin30·cos60、2sin30cos60=2·sin30·cos60
            if (inCallArgs
                    && t.is(Token.Kind.IDENT)
                    && symbols.isFunction(t.text)
                    && !isAngleSuffix(t.text)) {
                return left;
            }
            Nodes.Node right = unary();
            left = new Nodes.Binary('*', left, right, true);
        }
    }

    private Nodes.Node unary() {
        Token t = peek();
        if (t.is(Token.Kind.MINUS)) {
            idx++;
            return new Nodes.Unary('-', unary());
        }
        if (t.is(Token.Kind.PLUS)) {
            idx++;
            return new Nodes.Unary('+', unary());
        }
        return power();
    }

    /** {@code ^} 右结合，且允许 {@code 2^-2}；一元负号比它松（{@code -2^2 = -4}）。 */
    private Nodes.Node power() {
        Nodes.Node base = postfix();
        if (peek().is(Token.Kind.CARET)) {
            idx++;
            Nodes.Node exponent = unary();
            return new Nodes.Binary('^', base, exponent, false);
        }
        return base;
    }

    private Nodes.Node postfix() {
        Nodes.Node node = primary();
        while (true) {
            Token t = peek();
            if (t.is(Token.Kind.BANG)) {
                idx++;
                node = new Nodes.Postfix('!', node);
            } else if (t.is(Token.Kind.PERCENT) && !startsOperand(peek(1))) {
                idx++;
                node = new Nodes.Postfix('%', node);
            } else if (t.is(Token.Kind.IDENT) && isAngleSuffix(t.text)) {
                idx++;
                node = new Nodes.Unit(t.text.equalsIgnoreCase("rad"), node);
            } else {
                return node;
            }
        }
    }

    private Nodes.Node primary() {
        Token t = next();
        switch (t.kind) {
            case NUMBER:
                return new Nodes.Num(Value.of(t.number));
            case LPAREN:
                {
                    Nodes.Node inner = expression();
                    expect(Token.Kind.RPAREN, "syntax.close");
                    return inner;
                }
            case IDENT:
                return ident(t);
            case LBRACKET:
                throw CalcException.syntax(tr("syntax.brackets"));
            default:
                throw CalcException.syntax(tr("syntax.expected", describe(t)));
        }
    }

    private Nodes.Node ident(Token t) {
        String name = t.text;
        if (peek().is(Token.Kind.LPAREN)) {
            if (!symbols.isFunction(name)) {
                throw CalcException.unknown(name);
            }
            return call(name);
        }
        if (symbols.isValue(name)) {
            // 零参用户函数在这里就当成"值"用：{@code a}、{@code a*2}
            return new Nodes.Ident(name);
        }
        if (symbols.isFunction(name)) {
            Token n = peek();
            // 隐式调用：函数名与实参紧邻；实参是一个隐式乘积，允许前导正负号（sin-90）
            boolean starts = startsPrimary(n) || n.is(Token.Kind.MINUS) || n.is(Token.Kind.PLUS);
            if (starts && n.start == t.end) {
                Nodes.Node arg = implicit(true);
                List<Nodes.Node> args = new ArrayList<Nodes.Node>(1);
                args.add(arg);
                return new Nodes.Call(name, args);
            }
            throw CalcException.needsArgs(name);
        }
        // 词法把 sin30 整体当成一个名字，这里退回"函数名 + 数字"的拆法
        Nodes.Node split = trySplit(name);
        if (split != null) {
            return split;
        }
        throw CalcException.unknown(name);
    }

    /**
     * 把 {@code sin30}、{@code log1000}、{@code pi2} 拆成"名字 + 数字"。
     *
     * <p>只在整词不是已知名字时才尝试，所以用户变量 {@code x2} 不会被误拆。
     */
    private Nodes.Node trySplit(String name) {
        for (int cut = name.length() - 1; cut > 0; cut--) {
            String head = name.substring(0, cut);
            String tail = name.substring(cut);
            if (!isAllDigits(tail) || tail.length() > 18) {
                continue;
            }
            Nodes.Num number = new Nodes.Num(Value.of(new java.math.BigInteger(tail)));
            if (symbols.isFunction(head)) {
                // 数字后面可能还跟着 ^、!、% 或 deg/rad，先当成实参的一部分
                Nodes.Node arg = postfixTail(number);
                arg = powerTail(arg);
                List<Nodes.Node> args = new ArrayList<Nodes.Node>(1);
                args.add(arg);
                return new Nodes.Call(head, args);
            }
            if (symbols.isValue(head)) {
                return new Nodes.Binary('*', new Nodes.Ident(head), number, true);
            }
        }
        return null;
    }

    /** 把数字后面的 {@code !}、{@code %}、{@code deg/rad} 接到它身上（trySplit 用）。 */
    private Nodes.Node postfixTail(Nodes.Node node) {
        while (true) {
            Token t = peek();
            if (t.is(Token.Kind.BANG)) {
                idx++;
                node = new Nodes.Postfix('!', node);
            } else if (t.is(Token.Kind.PERCENT) && !startsOperand(peek(1))) {
                idx++;
                node = new Nodes.Postfix('%', node);
            } else if (t.is(Token.Kind.IDENT) && isAngleSuffix(t.text)) {
                idx++;
                node = new Nodes.Unit(t.text.equalsIgnoreCase("rad"), node);
            } else {
                return node;
            }
        }
    }

    /** {@code sin30^2} 的 {@code ^2} 属于实参（{@code sin(900)}），不能算到函数外面。 */
    private Nodes.Node powerTail(Nodes.Node base) {
        if (peek().is(Token.Kind.CARET)) {
            idx++;
            return new Nodes.Binary('^', base, unary(), false);
        }
        return base;
    }

    private static boolean isAllDigits(String s) {
        if (s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private Nodes.Node call(String name) {
        expect(Token.Kind.LPAREN, "syntax.open");
        List<Nodes.Node> args = new ArrayList<Nodes.Node>();
        if (peek().is(Token.Kind.RPAREN)) {
            idx++;
            return new Nodes.Call(name, args);
        }
        while (true) {
            args.add(expression());
            if (args.size() > Limits.MAX_ARGS) {
                throw CalcException.badArgs(tr("syntax.too_many", Limits.MAX_ARGS));
            }
            Token t = peek();
            if (t.is(Token.Kind.COMMA) || t.is(Token.Kind.SEMI)) {
                idx++;
                continue;
            }
            break;
        }
        expect(Token.Kind.RPAREN, "syntax.close");
        return new Nodes.Call(name, args);
    }

    // ---------------------------------------------------------------- 工具

    private static boolean isAngleSuffix(String s) {
        return s.equalsIgnoreCase("deg") || s.equalsIgnoreCase("rad");
    }

    private static boolean startsPrimary(Token t) {
        return t.is(Token.Kind.NUMBER) || t.is(Token.Kind.IDENT) || t.is(Token.Kind.LPAREN);
    }

    /**
     * {@code %} 后面跟什么才算取余。
     *
     * <p>注意 {@code +} 不在其中：{@code 15%+1} 按"15% 加 1"解释（1.15），而
     * {@code 5%-3} 按"5 mod -3"解释（2）。这样既支持百分比加法，也允许除数为负数。
     */
    private static boolean startsOperand(Token t) {
        return startsPrimary(t) || t.is(Token.Kind.MINUS);
    }

    private static String describe(Token t) {
        return t.is(Token.Kind.EOF) ? tr("syntax.end") : t.text;
    }

    private Token peek() {
        return tokens.get(idx);
    }

    private Token peek(int ahead) {
        int i = idx + ahead;
        return i < tokens.size() ? tokens.get(i) : tokens.get(tokens.size() - 1);
    }

    private Token next() {
        Token t = tokens.get(idx);
        if (!t.is(Token.Kind.EOF)) {
            idx++;
        }
        return t;
    }

    private void expect(Token.Kind kind, String messageKey) {
        Token t = peek();
        if (!t.is(kind)) {
            throw CalcException.syntax(tr(messageKey));
        }
        idx++;
    }
}
