package ca.calctool.math;

import static ca.calctool.Lang.tr;

/**
 * 对外入口（方案 §9.3 的 {@code CalcToolMath.evaluate()}）。
 *
 * <p>UI 层只跟这个类打交道：给一段文本，拿回"原式 + 三种显示形态"；
 * 解析或求值失败抛 {@link CalcException}，由 UI 决定静默还是提示。
 */
public final class Engine {

    public enum AngleMode {
        /** 全部按度（默认）。 */
        DEG,
        /** 全部按弧度。 */
        RAD,
        /** 实参子树里出现 π 按弧度，否则按度。 */
        AUTO
    }

    public static final int DEFAULT_DIGITS = 12;

    public static final class Result {
        public final String source;
        public final Value value;
        public final String fraction;
        public final String decimal;
        public final String scientific;
        public final String binary;
        public final boolean exact;

        Result(String source, Value value, int digits) {
            this.source = source;
            this.value = value;
            this.exact = value.isExact();
            this.fraction = Formatter.fraction(value);
            this.decimal = Formatter.decimal(value, digits);
            this.scientific = Formatter.scientific(value, digits);
            this.binary = Formatter.binary(value);
        }

        /** 主显示（小数形态）。 */
        public String primary() {
            return decimal;
        }

        public boolean hasFraction() {
            // 整数（或恰好奇偶相同）时分数形态与小数形态一致，没有单独的一态
            return fraction != null && !fraction.equals(decimal);
        }

        /** Tab 循环：小数 → 分数（可能没有）→ 原式；相邻重复态会合并。 */
        public String[] cycle() {
            java.util.List<String> out = new java.util.ArrayList<String>(3);
            out.add(decimal);
            if (hasFraction()) {
                out.add(fraction);
            }
            if (!out.get(out.size() - 1).equals(source)) {
                out.add(source);
            }
            return out.toArray(new String[0]);
        }
    }

    private final Env env;
    private final AngleMode mode;
    private final int digits;
    private final UserFunctions functions;

    public Engine(Env env, AngleMode mode) {
        this(env, mode, DEFAULT_DIGITS, new UserFunctions());
    }

    public Engine(Env env, AngleMode mode, int digits) {
        this(env, mode, digits, new UserFunctions());
    }

    public Engine(Env env, AngleMode mode, int digits, UserFunctions functions) {
        this.env = env;
        this.mode = mode;
        this.digits = digits;
        this.functions = functions;
    }

    public Env env() {
        return env;
    }

    public UserFunctions functions() {
        return functions;
    }

    public Result evaluate(String input) {
        return Limits.timed(1000, () -> evaluateBody(input));
    }

    private Result evaluateBody(String input) {
        String source = stripEquals(input == null ? "" : input);
        if (source.isEmpty()) {
            throw CalcException.syntax(tr("error.empty"));
        }
        String normalized = Lexer.normalize(source);
        String bare = normalized.trim();
        if (Builtins.isFunction(bare)) {
            functions.invoked(bare);
            // 只敲了函数名：告诉用户它是干什么的、怎么写
            throw CalcException.help(Builtins.help(bare));
        }
        Evaluator evaluator = new Evaluator(env, mode, functions);
        Nodes.Node ast = Parser.parse(normalized, evaluator);
        Value value = evaluator.eval(ast);
        return new Result(source, value, digits);
    }

    /** {@code /c} 入口：求值成功并写入 ans。 */
    public Result evaluateAndRemember(String input) {
        Result r = evaluate(input);
        env.setAns(r.value);
        return r;
    }

    /** 把一次已算出的结果写进 {@code ans}（Tab 循环停在小数/分数时用，方案 §1.2）。 */
    public void remember(Value value) {
        env.setAns(value);
    }

    /**
     * 调用用户函数（{@code /c sq 3}），参数由命令层各自解析好后传进来。
     *
     * <p>走的是同一套求值器，所以函数体里的名字解析、单位、上限全一致。
     */
    public Result evaluateUserFunction(UserFunctions.Function f, java.util.List<Value> args) {
        if (args.size() != f.params.length) {
            throw CalcException.badArgs(tr("error.function_args", f.name, f.params.length, args.size()));

        }
        java.util.Map<String, Value> locals = new java.util.LinkedHashMap<String, Value>();
        for (int i = 0; i < f.params.length; i++) {
            locals.put(f.params[i], args.get(i));
        }
        Evaluator evaluator = new Evaluator(env, mode, functions, locals);
        Value value = Limits.timed(1000, () -> evaluator.eval(f.ast));
        return new Result(f.body, value, digits);
    }

    /** 去掉末尾的单个 {@code =}（追加模式的信号）。 */
    public static String stripEquals(String text) {
        String s = text == null ? "" : text.trim();
        if (s.endsWith("=")) {
            s = s.substring(0, s.length() - 1).trim();
        }
        return s;
    }
}
