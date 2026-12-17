// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import static ca.calctool.Lang.tr;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 内置函数与常量。
 *
 * <p>角度处理：{@code radians} 由求值器决定（后缀 &gt; angle_mode &gt; 实参含 π）。
 * 对 {@code sin/cos/tan} 它是"输入是弧度"；对 {@code asin/acos/atan/atan2} 它是"输出用弧度"。
 */
public final class Builtins {

    private static final Set<String> FUNCTIONS =
            new HashSet<String>(
                    Arrays.asList(
                            "sin",
                            "cos",
                            "tan",
                            "asin",
                            "acos",
                            "atan",
                            "atan2",
                            "sinh",
                            "cosh",
                            "tanh",
                            "asinh",
                            "acosh",
                            "atanh",
                            "ln",
                            "log",
                            "lg",
                            "lb",
                            "exp",
                            "sqrt",
                            "cbrt",
                            "sq",
                            "cb",
                            "pow",
                            "floor",
                            "ceil",
                            "trunc",
                            "round",
                            "sign",
                            "abs",
                            "min",
                            "max",
                            "clamp",
                            "mod",
                            "gcd",
                            "lcm",
                            "hypot",
                            "factorial",
                            "item",
                            "stack",
                            "normpdf",
                            "normcdf",
                            "lnormpdf",
                            "lnormcdf",
                            "exppdf",
                            "expcdf",
                            "unifpdf",
                            "unifcdf",
                            "gammapdf",
                            "gammacdf",
                            "chi2pdf",
                            "chi2cdf",
                            "tpdf",
                            "tcdf",
                            "fpdf",
                            "fcdf",
                            "betapdf",
                            "betacdf",
                            "binompmf",
                            "binomcdf",
                            "poispmf",
                            "poiscdf",
                            "hyperpmf",
                            "hypercdf"));

    private static final Set<String> CONSTANTS =
            new HashSet<String>(Arrays.asList("pi", "pai", "π", "e", "tau", "phi", "ans"));

    private static final Set<String> PI_NAMES =
            new HashSet<String>(Arrays.asList("pi", "pai", "π"));

    private Builtins() {}

    // ------------------------------------------------------------ 符号

    public static boolean isFunction(String name) {
        return FUNCTIONS.contains(name);
    }

    public static boolean isConstant(String name) {
        return CONSTANTS.contains(name);
    }

    /** 全部函数名（排序后，补全与帮助用）。 */
    public static java.util.List<String> functionNames() {
        java.util.List<String> names = new java.util.ArrayList<String>(FUNCTIONS);
        Collections.sort(names);
        return names;
    }

    /** 全部常量名（排序后，补全与帮助用）。 */
    public static java.util.List<String> constantNames() {
        java.util.List<String> names = new java.util.ArrayList<String>(CONSTANTS);
        Collections.sort(names);
        return names;
    }

    /** 函数的正确写法，给「用错了」的提示用。 */
    public static String usage(String name) {
        if (name.equals("log")) {
            return tr("math.usage.log");
        }
        if (name.equals("round")) {
            return tr("math.usage.round");
        }
        if (name.equals("atan2")) {
            return "atan2(y,x)";
        }
        if (name.equals("mod")) return "mod(a,b)";
        if (name.equals("pow")) {
            return "pow(a,b)";
        }
        if (name.equals("clamp")) {
            return tr("math.usage.clamp");
        }
        if (name.equals("min")
                || name.equals("max")
                || name.equals("gcd")
                || name.equals("lcm")
                || name.equals("hypot")) {
            return name + "(a,b,…)";
        }
        if (name.equals("item") || name.equals("stack")) {
            return tr("math.usage.item", name, name);
        }
        if (Probability.isFunction(name)) {
            return Probability.usage(name);
        }
        return name + "(x)";
    }

    public static String help(String name) {
        if (!isFunction(name)) return usage(name);
        return tr("function.help", usage(name), tr("function." + name));
    }

    /** 名字含数字的自定义函数在 Tab 里用不了（隐式调用会把字母和数字拆开）。 */
    public static boolean hasDigit(String name) {
        for (int i = 0; i < name.length(); i++) {
            if (Character.isDigit(name.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 参数个数范围。变参函数登记成 {@code 2..MAX_ARGS}，
     * 解析器与求值器都从这张表取，不再各自硬编码。
     */
    public static int[] arityOf(String name) {
        int[] probability = Probability.arityOf(name);
        if (probability != null) {
            return probability;
        }
        if (name.equals("min")
                || name.equals("max")
                || name.equals("gcd")
                || name.equals("lcm")
                || name.equals("hypot")) {
            return new int[] {2, Limits.MAX_ARGS};
        }
        if (name.equals("clamp")) {
            return new int[] {3, 3};
        }
        if (name.equals("atan2") || name.equals("pow") || name.equals("mod")) {
            return new int[] {2, 2};
        }
        if (name.equals("log") || name.equals("round")) {
            return new int[] {1, 2};
        }
        if (name.equals("item") || name.equals("stack")) {
            return new int[] {1, 2};
        }
        return new int[] {1, 1};
    }

    public static boolean isPiName(String name) {
        return PI_NAMES.contains(name);
    }

    /** {@link Nodes} 里的 π 判定用的别名。 */
    public static boolean isPi(String name) {
        return PI_NAMES.contains(name);
    }

    public static Value constant(String name) {
        if (isPiName(name)) {
            return Value.ofDouble(Math.PI);
        }
        if (name.equals("e")) {
            return Value.ofDouble(Math.E);
        }
        if (name.equals("tau")) {
            return Value.ofDouble(Math.PI * 2.0);
        }
        if (name.equals("phi")) {
            return Value.ofDouble((1.0 + Math.sqrt(5.0)) / 2.0);
        }
        throw CalcException.unknown(name);
    }

    // ------------------------------------------------------------ 调用

    public static Value invoke(String name, List<Value> args, boolean radians) {
        if (args.isEmpty() && isFunction(name)) {
            // 只敲了函数名：给出「是什么 + 正确写法」，不当成错误
            throw CalcException.help(help(name));
        }
        if (Probability.isFunction(name)) {
            return Probability.invoke(name, args);
        }
        if (name.equals("item") || name.equals("stack")) {
            return inventory(name, args);
        }
        if (name.equals("sin") || name.equals("cos") || name.equals("tan")) {
            arity(name, args, 1);
            return trig(name, args.get(0), radians);
        }
        if (name.equals("asin") || name.equals("acos") || name.equals("atan")) {
            arity(name, args, 1);
            return arc(name, args.get(0), radians);
        }
        if (name.equals("atan2")) {
            arity(name, args, 2);
            return angleOut(Math.atan2(args.get(0).toDouble(), args.get(1).toDouble()), radians);
        }
        if (name.equals("sinh")
                || name.equals("cosh")
                || name.equals("tanh")
                || name.equals("asinh")
                || name.equals("acosh")
                || name.equals("atanh")) {
            arity(name, args, 1);
            return hyperbolic(name, args.get(0));
        }
        if (name.equals("ln") || name.equals("lb")) {
            arity(name, args, 1);
            return logarithm(name, args.get(0));
        }
        if (name.equals("lg")) {
            arity(name, args, 1);
            return logBase(args.get(0), Value.of(10));
        }
        if (name.equals("log")) {
            if (args.size() == 1) {
                // 单参数按常用对数（log1000 = 3），与文档里的无括号写法一致
                return logBase(args.get(0), Value.of(10));
            }
            arity(name, args, 2);
            return logBase(args.get(0), args.get(1));
        }
        if (name.equals("exp")) {
            arity(name, args, 1);
            Value x = args.get(0);
            if (x.isExact() && x.asExact().isZero()) {
                return Value.ONE;
            }
            return Value.ofDouble(Math.exp(x.toDouble()));
        }
        if (name.equals("sq") || name.equals("cb")) {
            arity(name, args, 1);
            Value base = args.get(0);
            Value square = base.multiply(base);
            return name.equals("sq") ? square : square.multiply(base);
        }
        if (name.equals("pow")) {
            arity(name, args, 2);
            return args.get(0).pow(args.get(1));
        }
        if (name.equals("sqrt")) {
            arity(name, args, 1);
            return root(args.get(0), 2);
        }
        if (name.equals("cbrt")) {
            arity(name, args, 1);
            return root(args.get(0), 3);
        }
        if (name.equals("floor") || name.equals("ceil") || name.equals("trunc")) {
            arity(name, args, 1);
            return rounding(name, args.get(0));
        }
        if (name.equals("round")) {
            if (args.size() == 1) {
                return roundTo(args.get(0), 0);
            }
            arity(name, args, 2);
            int n = intArg("round", args.get(1));
            if (n > 1000 || n < -1000) {
                throw CalcException.tooLarge();
            }
            return roundTo(args.get(0), n);
        }
        if (name.equals("sign")) {
            arity(name, args, 1);
            return Value.of(args.get(0).signum());
        }
        if (name.equals("abs")) {
            arity(name, args, 1);
            return args.get(0).abs();
        }
        if (name.equals("min") || name.equals("max")) {
            checkRange(name, args);
            Value best = args.get(0);
            for (int i = 1; i < args.size(); i++) {
                Value v = args.get(i);
                int cmp = v.compareTo(best);
                boolean take = name.equals("min") ? cmp < 0 : cmp > 0;
                if (take) {
                    best = v;
                }
            }
            return best;
        }
        if (name.equals("clamp")) {
            arity(name, args, 3);
            Value x = args.get(0);
            Value lo = args.get(1);
            Value hi = args.get(2);
            if (lo.compareTo(hi) > 0) {
                throw CalcException.badArgs(tr("math.clamp_range"));
            }
            if (x.compareTo(lo) < 0) {
                return lo;
            }
            return x.compareTo(hi) > 0 ? hi : x;
        }
        if (name.equals("mod")) {
            arity(name, args, 2);
            return args.get(0).mod(args.get(1));
        }
        if (name.equals("gcd") || name.equals("lcm")) {
            checkRange(name, args);
            return gcdLcm(name, args);
        }
        if (name.equals("hypot")) {
            checkRange(name, args);
            return hypotAll(args);
        }
        if (name.equals("factorial")) {
            arity(name, args, 1);
            return factorial(args.get(0));
        }
        throw CalcException.unknown(name);
    }

    // ------------------------------------------------------------ 三角函数

    private static Value trig(String name, Value x, boolean radians) {
        double v = x.toDouble();
        double degrees = radians ? Math.toDegrees(v) : v;
        double input = radians ? v : Math.toRadians(v);
        double raw;
        if (name.equals("sin")) {
            raw = Math.sin(input);
        } else if (name.equals("cos")) {
            raw = Math.cos(input);
        } else {
            raw = Math.tan(input);
            if (!Double.isFinite(raw) || Math.abs(raw) > 1e12) {
                throw CalcException.domain(tr("math.tan_undefined", Format.plain(degrees)));
            }
        }
        if (Exactness.isMultipleOf15(degrees)) {
            Rational snapped = Exactness.snapTrig(raw);
            if (snapped != null) {
                return Value.of(snapped);
            }
        }
        return Value.ofDouble(raw);
    }

    private static Value arc(String name, Value x, boolean radians) {
        double v = x.toDouble();
        double raw;
        if (name.equals("asin")) {
            if (v < -1.0 || v > 1.0) {
                throw CalcException.domain(tr("math.asin_domain"));
            }
            raw = Math.asin(v);
        } else if (name.equals("acos")) {
            if (v < -1.0 || v > 1.0) {
                throw CalcException.domain(tr("math.acos_domain"));
            }
            raw = Math.acos(v);
        } else {
            raw = Math.atan(v);
        }
        return angleOut(raw, radians);
    }

    private static Value angleOut(double radiansValue, boolean radians) {
        double v = radians ? radiansValue : Math.toDegrees(radiansValue);
        double r = Math.rint(v);
        double eps = radians ? 1e-12 : 1e-9;
        if (Math.abs(v - r) < eps) {
            return Value.of(Rational.of((long) r));
        }
        return Value.ofDouble(v);
    }

    private static Value hyperbolic(String name, Value x) {
        double v = x.toDouble();
        if (name.equals("sinh")) {
            return Value.ofDouble(Math.sinh(v));
        }
        if (name.equals("cosh")) {
            return Value.ofDouble(Math.cosh(v));
        }
        if (name.equals("tanh")) {
            return Value.ofDouble(Math.tanh(v));
        }
        if (name.equals("acosh")) {
            if (v < 1.0) {
                throw CalcException.domain(tr("math.acosh_domain"));
            }
            return Value.ofDouble(Math.log(v + Math.sqrt(v * v - 1.0)));
        }
        if (name.equals("atanh")) {
            if (v <= -1.0 || v >= 1.0) {
                throw CalcException.domain(tr("math.atanh_domain"));
            }
            return Value.ofDouble(0.5 * Math.log((1.0 + v) / (1.0 - v)));
        }
        // asinh
        return Value.ofDouble(Math.log(v + Math.sqrt(v * v + 1.0)));
    }

    // ------------------------------------------------------------ 对数

    private static Value logarithm(String name, Value x) {
        double v = x.toDouble();
        if (v <= 0.0) {
            throw CalcException.domain(tr("math.positive", name));
        }
        if (x.isExact()
                && x.asExact().isInteger()
                && x.asExact().numerator().equals(BigInteger.ONE)) {
            return Value.ZERO;
        }
        return Value.ofDouble(name.equals("ln") ? Math.log(v) : Math.log(v) / Math.log(2.0));
    }

    private static Value logBase(Value x, Value base) {
        if (x.signum() <= 0) {
            throw CalcException.domain(tr("math.log_positive"));
        }
        if (base.signum() <= 0 || base.compareTo(Value.ONE) == 0) {
            throw CalcException.domain(tr("math.log_base"));
        }
        if (x.isExact()
                && base.isExact()
                && base.asExact().isInteger()
                && base.asExact().numerator().compareTo(BigInteger.ONE) > 0) {
            Integer k = Exactness.logExact(x.asExact(), base.asExact().numerator());
            if (k != null) {
                return Value.of(k.longValue());
            }
        }
        return Value.ofDouble(Math.log(x.toDouble()) / Math.log(base.toDouble()));
    }

    // ------------------------------------------------------------ 开方

    private static Value root(Value x, int degree) {
        if (x.signum() < 0 && degree % 2 == 0) {
            throw CalcException.domain(tr("math.even_root"));
        }
        if (x.isExact()) {
            Rational r = Exactness.rootExact(x.asExact(), degree);
            if (r != null) {
                return Value.of(r);
            }
        }
        double v = x.toDouble();
        return Value.ofDouble(degree == 2 ? Math.sqrt(v) : Math.cbrt(v));
    }

    // ------------------------------------------------------------ 取整

    private static Value rounding(String name, Value x) {
        if (x.isExact()) {
            Rational r = x.asExact();
            if (name.equals("floor")) {
                return Value.of(r.floor());
            }
            if (name.equals("ceil")) {
                return Value.of(r.ceil());
            }
            return Value.of(r.trunc());
        }
        double v = x.toDouble();
        if (name.equals("floor")) {
            return Value.ofDouble(Math.floor(v));
        }
        if (name.equals("ceil")) {
            return Value.ofDouble(Math.ceil(v));
        }
        return Value.ofDouble(v < 0 ? Math.ceil(v) : Math.floor(v));
    }

    private static Value roundTo(Value x, int digits) {
        if (x.isExact()) {
            return Value.of(x.asExact().roundTo(digits));
        }
        BigDecimal bd = BigDecimal.valueOf(x.toDouble()).setScale(digits, RoundingMode.HALF_UP);
        return Value.ofDouble(bd.doubleValue());
    }

    // ------------------------------------------------------------ 整数类

    private static Value gcdLcm(String name, List<Value> args) {
        BigInteger acc = null;
        for (int i = 0; i < args.size(); i++) {
            BigInteger x = integerArg(name, args.get(i)).abs();
            if (acc == null) {
                acc = x;
            } else if (name.equals("gcd")) {
                Limits.guardGcd(acc, x);
                acc = acc.gcd(x);
            } else if (acc.signum() == 0 || x.signum() == 0) {
                acc = BigInteger.ZERO;
            } else {
                Limits.guardGcd(acc, x);
                acc = acc.divide(acc.gcd(x)).multiply(x);
            }
        }
        return Value.of(acc == null ? BigInteger.ZERO : acc);
    }

    /** 变参勾股：全精确时先试精确开方，否则用 {@link Math#hypot} 依次合并。 */
    private static Value hypotAll(List<Value> args) {
        boolean allExact = true;
        for (int i = 0; i < args.size(); i++) {
            if (!args.get(i).isExact()) {
                allExact = false;
                break;
            }
        }
        if (allExact) {
            Rational sum = Rational.ZERO;
            for (int i = 0; i < args.size(); i++) {
                Rational r = args.get(i).asExact();
                sum = sum.add(r.multiply(r));
            }
            Rational root = Exactness.rootExact(sum, 2);
            if (root != null) {
                return Value.of(root);
            }
        }
        double acc = 0.0;
        for (int i = 0; i < args.size(); i++) {
            acc = Math.hypot(acc, args.get(i).toDouble());
        }
        return Value.ofDouble(acc);
    }

    private static void checkRange(String name, List<Value> args) {
        int[] range = arityOf(name);
        if (args.size() >= range[0] && args.size() <= range[1]) {
            return;
        }

        throw CalcException.badArgs(tr("math.arity", help(name), args.size()));
    }

    private static Value factorial(Value x) {
        BigInteger n = integerArg("factorial", x);
        if (n.signum() < 0) {
            throw CalcException.domain(tr("math.factorial"));
        }
        if (n.bitLength() > 20) {
            throw CalcException.tooLarge();
        }
        int v = n.intValue();
        if (v > Limits.MAX_FACTORIAL) {
            throw CalcException.tooLarge();
        }
        if (v <= 1) {
            return Value.ONE;
        }
        return Value.of(productTree(1, v));
    }

    /** 分治相乘，10 万级阶乘也只要几毫秒。 */
    private static BigInteger productTree(int lo, int hi) {
        if (lo > hi) {
            return BigInteger.ONE;
        }
        if (lo == hi) {
            return BigInteger.valueOf(lo);
        }
        int mid = (lo + hi) >>> 1;
        return productTree(lo, mid).multiply(productTree(mid + 1, hi));
    }

    // ------------------------------------------------------------ 参数检查

    /** item/stack：数量整数、堆叠 1–99（默认 64）。 */
    private static Value inventory(String name, List<Value> args) {
        if (args.isEmpty() || args.size() > 2) {
            throw CalcException.badArgs(tr("math.item_arity", usage(name), args.size()));
        }
        Value count = args.get(0);
        if (count.isText() || !count.isExact() || !count.asExact().isInteger()) {
            throw CalcException.badArgs(tr("math.item_integer", name));
        }
        BigInteger n = count.asExact().numerator();
        if (n.signum() < 0) {
            throw CalcException.badArgs(tr("math.item_negative", name));
        }
        int stack = InventoryText.DEFAULT_STACK;
        if (args.size() == 2) {
            Value v = args.get(1);
            if (v.isText() || !v.isExact() || !v.asExact().isInteger()) {
                throw CalcException.badArgs(tr("math.stack_integer", name));
            }
            BigInteger s = v.asExact().numerator();
            if (s.compareTo(BigInteger.ONE) < 0
                    || s.compareTo(BigInteger.valueOf(InventoryText.MAX_STACK)) > 0) {
                throw CalcException.badArgs(tr("math.stack_range", name, InventoryText.MAX_STACK));
            }
            stack = s.intValue();
        }
        String text =
                name.equals("item") ? InventoryText.item(n, stack) : InventoryText.stack(n, stack);
        return Value.text(text);
    }

    private static void arity(String name, List<Value> args, int expected) {
        if (args.size() != expected) {
            throw CalcException.badArgs(tr("math.arity", help(name), args.size()));
        }
    }

    private static int intArg(String fn, Value v) {
        if (!v.isExact() || !v.asExact().isInteger()) {
            throw CalcException.badArgs(tr("math.integer", fn));
        }
        BigInteger n = v.asExact().numerator();
        if (n.bitLength() > 31) {
            throw CalcException.tooLarge();
        }
        return n.intValue();
    }

    private static BigInteger integerArg(String fn, Value v) {
        if (!v.isExact()) {
            throw CalcException.badArgs(tr("math.exact", fn));
        }
        return v.asExact().toIntegerOrFail(fn).numerator();
    }

    /** 供报错信息用的极简数值显示。 */
    private static final class Format {
        static String plain(double v) {
            if (v == Math.rint(v) && Math.abs(v) < 1e15) {
                return Long.toString((long) v);
            }
            return new BigDecimal(Double.toString(v)).stripTrailingZeros().toPlainString();
        }
    }
}
