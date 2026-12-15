package ca.calctool.math;

import static ca.calctool.Lang.tr;

import java.util.ArrayList;
import java.util.List;

/**
 * P0 自测：跑方案 §10 里能脱离 Minecraft 验证的用例。
 *
 * <pre>
 * javac -d out src/main/java/ca/calctool/math/*.java
 * java -cp out ca.calctool.math.Testcases
 * </pre>
 */
public final class Testcases {

    private static int passed;
    private static int failed;
    private static boolean verbose;
    private static final List<String> failures = new ArrayList<String>();

    private Testcases() {
    }

    private static final class Case {
        final String expr;
        final String expected;
        final boolean fraction;

        Case(String expr, String expected, boolean fraction) {
            this.expr = expr;
            this.expected = expected;
            this.fraction = fraction;
        }
    }

    public static void main(String[] args) {
        System.out.println(runAll(true));
        if (failed > 0) {
            System.exit(1);
        }
    }

    /**
     * 跑一遍 §10 用例表，返回多行结果（第一行是"通过 X / Y"，之后是失败项）。
     *
     * <p>游戏内 {@code /c testcases} 用这个；开发环境用 {@link #main} 看逐条明细。
     */
    public static String runAll() {
        return runAll(false);
    }

    private static String runAll(boolean verboseOutput) {
        passed = 0;
        failed = 0;
        failures.clear();
        verbose = verboseOutput;
        execute();
        StringBuilder sb = new StringBuilder();
        sb.append(tr("test.passed", passed, passed + failed));
        for (String f : failures) {
            sb.append('\n').append(f);
        }
        return sb.toString();
    }

    private static void execute() {
        Engine engine = new Engine(new Env(), Engine.AngleMode.AUTO);

        List<Case> decimals = new ArrayList<Case>();
        // §10.1 四则与优先级
        decimals.add(new Case("1+2", "3", false));
        decimals.add(new Case("2*3+4", "10", false));
        decimals.add(new Case("2+3*4", "14", false));
        decimals.add(new Case("(2+3)*4", "20", false));
        decimals.add(new Case("-2^2", "-4", false));
        decimals.add(new Case("(-2)^2", "4", false));
        decimals.add(new Case("2^3^2", "512", false));
        decimals.add(new Case("2^-2", "0.25", false));
        decimals.add(new Case("2^10", "1024", false));
        decimals.add(new Case("1/3", "0.333333333333…", false));
        decimals.add(new Case("0.1+0.2", "0.3", false));
        decimals.add(new Case("1.5e-3", "0.0015", false));
        decimals.add(new Case("10/4", "2.5", false));
        decimals.add(new Case("-5/2", "-2.5", false));
        decimals.add(new Case("1/3*3", "1", false));
        decimals.add(new Case("0.5+0.5", "1", false));
        decimals.add(new Case("2^100", "1267650600228229401496703205376", false));
        // 隐式乘法
        decimals.add(new Case("2 pi", "6.283185307180…", false));
        decimals.add(new Case("2pi", "6.283185307180…", false));
        decimals.add(new Case("2(3+4)", "14", false));
        // §10.1 函数
        decimals.add(new Case("sin(30)", "0.5", false));
        decimals.add(new Case("cos(90)", "0", false));
        decimals.add(new Case("tan(45)", "1", false));
        decimals.add(new Case("sin(pi/6)", "0.5", false));
        decimals.add(new Case("sin30", "0.5", false));
        decimals.add(new Case("asin0.5", "30", false));
        decimals.add(new Case(".5+1", "1.5", false));
        decimals.add(new Case("sin0.5", "0.008726535498…", false));
        decimals.add(new Case("sqrt(16)", "4", false));
        decimals.add(new Case("sqrt(2)", "1.414213562373…", false));
        decimals.add(new Case("cbrt(-27)", "-3", false));
        decimals.add(new Case("log(100,10)", "2", false));
        decimals.add(new Case("log(1000)", "3", false));
        decimals.add(new Case("ln(1)", "0", false));
        decimals.add(new Case("gcd(12,18)", "6", false));
        decimals.add(new Case("lcm(4,6)", "12", false));
        decimals.add(new Case("clamp(150,0,100)", "100", false));
        decimals.add(new Case("round(2.5)", "3", false));
        decimals.add(new Case("round(-2.5)", "-3", false));
        decimals.add(new Case("5!", "120", false));
        decimals.add(new Case("hypot(3,4)", "5", false));
        // §10.2 整除与求余
        decimals.add(new Case("7\\2", "3", false));
        decimals.add(new Case("-7\\2", "-3", false));
        decimals.add(new Case("7%3", "1", false));
        decimals.add(new Case("-7%3", "-1", false));
        decimals.add(new Case("7%-3", "1", false));
        decimals.add(new Case("15%", "0.15", false));
        decimals.add(new Case("15%+1", "1.15", false));
        decimals.add(new Case("5%-3", "2", false));
        decimals.add(new Case("100%", "1", false));
        decimals.add(new Case("mod(-100,16)", "-4", false));
        decimals.add(new Case("mod(100,16)", "4", false));
        // §10.2 隐式乘法的优先级与函数实参
        decimals.add(new Case("6/2(1+2)", "1", false));
        decimals.add(new Case("sin-90", "-1", false));
        decimals.add(new Case("2sin30", "1", false));
        decimals.add(new Case("sin30^2", "0", false));
        decimals.add(new Case("(sin30)^2", "0.25", false));
        decimals.add(new Case("min(1/2,1/3)", "0.333333333333…", false));
        // 变参
        decimals.add(new Case("min(3,1,2)", "1", false));
        decimals.add(new Case("max(3,1,2)", "3", false));
        decimals.add(new Case("gcd(12,18,24)", "6", false));
        decimals.add(new Case("lcm(3,4,5)", "60", false));
        decimals.add(new Case("hypot(3,4,12)", "13", false));

        // §10.4 概率分布（与已知值比对，1e-9 容差）
        List<Object[]> close = new ArrayList<Object[]>();
        close.add(new Object[] {"normcdf(0)", 0.5});
        close.add(new Object[] {"normcdf(1.96)", 0.9750021048517795});
        close.add(new Object[] {"normpdf(0)", 0.3989422804014327});
        close.add(new Object[] {"expcdf(1)", 0.6321205588285577});
        close.add(new Object[] {"gammacdf(1,2,1)", 0.2642411176571153});
        close.add(new Object[] {"chi2cdf(3.84,1)", 0.9499564787515136});
        close.add(new Object[] {"tcdf(2,10)", 0.9633059826156081});
        close.add(new Object[] {"fcdf(2,3,7)", 0.7973063575128228});
        close.add(new Object[] {"betacdf(0.5,2,3)", 0.6875});
        close.add(new Object[] {"poispmf(0,1)", 0.36787944117144233});
        close.add(new Object[] {"poiscdf(2,1)", 0.9196986029286058});
        close.add(new Object[] {"binomcdf(2,5,0.5)", 0.5});
        close.add(new Object[] {"hypercdf(1,10,3,4)", 2.0 / 3.0});

        List<Case> fractions = new ArrayList<Case>();
        fractions.add(new Case("1.5+2", "7/2", true));
        fractions.add(new Case("0.5", "1/2", true));
        fractions.add(new Case("1/3", "1/3", true));
        fractions.add(new Case("0.1+0.2", "3/10", true));
        fractions.add(new Case("100000/3", "100000/3", true));
        fractions.add(new Case("binompmf(2,5,0.5)", "5/16", true));
        fractions.add(new Case("hyperpmf(1,10,3,4)", "1/2", true));

        List<Case> errors = new ArrayList<Case>();
        errors.add(new Case("sin 30", "NEEDS_ARGS", false));
        errors.add(new Case("1/0", "DIV_ZERO", false));
        errors.add(new Case("sqrt(-1)", "DOMAIN", false));
        errors.add(new Case("2^^3", "SYNTAX", false));
        errors.add(new Case("abc", "UNKNOWN_NAME", false));
        errors.add(new Case("gcd(12)", "BAD_ARGS", false));
        errors.add(new Case("min()", "HELP", false));
        errors.add(new Case("normcdf(0,0,0)", "DOMAIN", false));
        errors.add(new Case("binompmf(1.5,5,0.5)", "BAD_ARGS", false));
        errors.add(new Case("poispmf(-1,1)", "DOMAIN", false));
        errors.add(new Case("betapdf(0,0.5,2)", "DOMAIN", false));

        for (Case c : decimals) {
            expectValue(engine, c.expr, c.expected, false);
        }
        for (Case c : fractions) {
            expectValue(engine, c.expr, c.expected, true);
        }
        for (Case c : errors) {
            expectError(engine, c.expr, c.expected);
        }
        for (Object[] c : close) {
            expectClose(engine, (String) c[0], (Double) c[1]);
        }

        // 物品数量整理：文本结果
        expectValue(engine, "item(3456)", unit("box", 2), false);
        expectValue(engine, "item(93312)", unit("chest", 1), false);
        expectValue(engine, "item(0)", unit("item", 0), false);
        expectValue(engine, "item(100,16)", tr("unit.join", unit("stack", 6), unit("item", 4)), false);
        expectValue(engine, "stack(100)", unit("stack", 1), false);
        expectError(engine, "item(-1)", "BAD_ARGS");
        expectError(engine, "item(1,100)", "BAD_ARGS");

    }
    private static String unit(String key, int n) {
        return InventoryText.unit(key, java.math.BigInteger.valueOf(n));
    }

    private static void expectValue(Engine engine, String expr, String expected, boolean fraction) {
        try {
            Engine.Result r = engine.evaluate(expr);
            String actual = fraction ? r.fraction : r.primary();
            check(expr, expected, actual);
        } catch (RuntimeException e) {
            check(expr, expected, tr("test.threw", describe(e)));
        }
    }

    private static void expectClose(Engine engine, String expr, double expected) {
        try {
            double actual = engine.evaluate(expr).value.toDouble();
            double tolerance = 1e-9 * Math.max(1.0, Math.abs(expected));
            if (Math.abs(actual - expected) <= tolerance) {
                passed++;
                if (verbose) {
                    System.out.println("  ok   " + expr + "  ≈  " + actual);
                }
            } else {
                failed++;
                String line = tr("test.approximate", expr, expected, actual);
                failures.add(line);
                if (verbose) {
                    System.out.println("  " + line);
                }
            }
        } catch (RuntimeException e) {
            check(expr, "≈" + expected, tr("test.threw", describe(e)));
        }
    }

    private static void expectError(Engine engine, String expr, String expectedKind) {
        try {
            Engine.Result r = engine.evaluate(expr);
            check(expr, tr("test.error", expectedKind), tr("test.returned", r.primary()));
        } catch (CalcException e) {
            check(expr, expectedKind, e.kind().name());
        } catch (RuntimeException e) {
            check(expr, expectedKind, tr("test.exception", describe(e)));
        }
    }

    private static void check(String expr, String expected, String actual) {
        if (expected.equals(actual)) {
            passed++;
            if (verbose) {
                System.out.println("  ok   " + expr + "  =  " + actual);
            }
        } else {
            failed++;
            String line = tr("test.failed", expr, expected, actual);
            failures.add(line);
            if (verbose) {
                System.out.println("  " + line);
            }
        }
    }

    private static String describe(RuntimeException e) {
        return e.getClass().getSimpleName() + ": " + e.getMessage();
    }
}
