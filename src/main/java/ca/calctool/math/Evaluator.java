// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import static ca.calctool.Lang.tr;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 在 AST 上求值。
 *
 * <p>同时充当解析器的符号表：解析阶段只判断"这个名字是不是函数/值"，
 * 具体值到求值阶段才取。
 */
public final class Evaluator implements Parser.Symbols {

    private final Env env;
    private final Engine.AngleMode mode;
    private final UserFunctions functions;

    /** 自定义函数的参数绑定；顶层求值为 null。 */
    private final Map<String, Value> locals;

    private int depth;

    public Evaluator(Env env, Engine.AngleMode mode) {
        this(env, mode, new UserFunctions(), null);
    }

    public Evaluator(Env env, Engine.AngleMode mode, UserFunctions functions) {
        this(env, mode, functions, null);
    }

    Evaluator(Env env, Engine.AngleMode mode, UserFunctions functions, Map<String, Value> locals) {
        this.env = env;
        this.mode = mode;
        this.functions = functions;
        this.locals = locals;
    }

    // ------------------------------------------------------------ Symbols

    @Override
    public boolean isFunction(String name) {
        return Builtins.isFunction(name) || functions.has(name);
    }

    @Override
    public boolean isValue(String name) {
        if (Builtins.isConstant(name) || name.equals("ans")) {
            return true;
        }
        if (locals != null && locals.containsKey(name)) {
            return true;
        }
        return functions.isZeroArg(name);
    }

    // ------------------------------------------------------------ 求值

    public Value eval(Nodes.Node node) {
        Limits.checkTime();
        if (node instanceof Nodes.Num) {
            return ((Nodes.Num) node).value;
        }
        if (node instanceof Nodes.Ident) {
            return ident(((Nodes.Ident) node).name);
        }
        if (node instanceof Nodes.Unary) {
            Nodes.Unary u = (Nodes.Unary) node;
            Value v = eval(u.child);
            return u.op == '-' ? v.negate() : v;
        }
        if (node instanceof Nodes.Binary) {
            return binary((Nodes.Binary) node);
        }
        if (node instanceof Nodes.Postfix) {
            return postfix((Nodes.Postfix) node);
        }
        if (node instanceof Nodes.Call) {
            return call((Nodes.Call) node);
        }
        if (node instanceof Nodes.Unit) {
            // 单位后缀只影响外层三角函数的判定，值本身不变
            return eval(((Nodes.Unit) node).child);
        }
        throw CalcException.syntax(tr("error.node"));
    }

    private Value ident(String name) {
        if (locals != null && locals.containsKey(name)) {
            return locals.get(name);
        }
        functions.invoked(name);
        if (name.equals("ans")) {
            return env.ans();
        }
        if (Builtins.isConstant(name)) {
            return Builtins.constant(name);
        }
        UserFunctions.Function f = functions.get(name, 0);
        if (f != null) {
            return invokeUser(f, new ArrayList<Value>(0));
        }
        if (functions.has(name)) {
            throw CalcException.badArgs(tr("error.missing", name, functions.arityText(name)));
        }
        throw CalcException.unknown(name);
    }

    private Value binary(Nodes.Binary b) {
        Value l = eval(b.left);
        Value r = eval(b.right);
        switch (b.op) {
            case '+':
                return l.add(r);
            case '-':
                return l.subtract(r);
            case '*':
                return l.multiply(r);
            case '/':
                return l.divide(r);
            case '\\':
                return l.intDiv(r);
            case '%':
                return l.mod(r);
            case '^':
                return l.pow(r);
            default:
                throw CalcException.syntax(tr("error.operator", b.op));
        }
    }

    private Value postfix(Nodes.Postfix p) {
        Value v = eval(p.child);
        if (p.op == '!') {
            List<Value> args = new ArrayList<Value>(1);
            args.add(v);
            return Builtins.invoke("factorial", args, false);
        }
        // 百分号：除以 100
        return v.divide(Value.of(100));
    }

    private Value call(Nodes.Call c) {
        functions.invoked(c.name);
        if (!Builtins.isFunction(c.name)) {
            if (c.args.isEmpty() && functions.isZeroArg(c.name)) {
                throw CalcException.badArgs(tr("error.variable", c.name));
            }
            if (!functions.has(c.name)) {
                throw CalcException.unknown(c.name);
            }
            UserFunctions.Function f = functions.get(c.name, c.args.size());
            if (f == null) {
                throw CalcException.badArgs(
                        tr(
                                "error.argument_count",
                                c.name,
                                functions.arityText(c.name),
                                c.args.size()));
            }
            List<Value> args = new ArrayList<Value>(c.args.size());
            for (int i = 0; i < c.args.size(); i++) {
                args.add(eval(c.args.get(i)));
            }
            return invokeUser(f, args);
        }
        List<Value> args = new ArrayList<Value>(c.args.size());
        for (int i = 0; i < c.args.size(); i++) {
            args.add(eval(c.args.get(i)));
        }
        return Builtins.invoke(c.name, args, radiansFor(c));
    }

    private Value invokeUser(UserFunctions.Function f, List<Value> args) {
        if (depth >= UserFunctions.MAX_DEPTH) {
            throw CalcException.badArgs(tr("error.depth"));
        }
        Map<String, Value> bindings = new LinkedHashMap<String, Value>();
        for (int i = 0; i < f.params.length; i++) {
            bindings.put(f.params[i], args.get(i));
        }
        Evaluator inner = new Evaluator(env, mode, functions, bindings);
        inner.depth = depth + 1;
        return inner.eval(f.ast);
    }

    /**
     * 三角函数的角度单位判定：
     * 实参带 {@code deg}/{@code rad} 后缀 → 用它；否则 angle_mode；{@code AUTO} → 看实参子树里有没有 π。
     */
    private boolean radiansFor(Nodes.Call c) {
        String name = c.name;
        boolean trig = name.equals("sin") || name.equals("cos") || name.equals("tan");
        boolean arc =
                name.equals("asin")
                        || name.equals("acos")
                        || name.equals("atan")
                        || name.equals("atan2");
        if (!trig && !arc) {
            return false;
        }
        if (trig && !c.args.isEmpty() && c.args.get(0) instanceof Nodes.Unit) {
            return ((Nodes.Unit) c.args.get(0)).radians;
        }
        if (mode == Engine.AngleMode.RAD) {
            return true;
        }
        if (mode == Engine.AngleMode.DEG) {
            return false;
        }
        return trig && !c.args.isEmpty() && c.args.get(0).hasPi();
    }
}
