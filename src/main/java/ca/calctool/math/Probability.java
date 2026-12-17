// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import static ca.calctool.Lang.tr;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 概率分布的 pdf / pmf / cdf。
 *
 * <p>只做「密度 / 分布函数」，不做分位数、不做拟合、不做假设检验。
 * 连续分布与泊松一律走 double；二项与超几何在参数精确、规模不大时保持有理数
 * （{@code binompmf(2,5,0.5)} 能显示 {@code 5/16}），超出预算或规模过大时退回 double。
 *
 * <p>四个数值内核（{@link #lgamma}, {@link #gammaP}, {@link #gammaQ}, {@link #betaI}）
 * 都是标准算法：Lanczos 近似 + 级数/连分式，误差量级 1e-14，足够 12 位显示。
 */
public final class Probability {

    /** 精确离散分布最多支持的试验次数（再大就走 double，避免求和爆炸）。 */
    static final int MAX_EXACT_TRIALS = 2000;

    private static final Set<String> NAMES =
            new HashSet<String>(
                    Arrays.asList(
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

    private Probability() {}

    // ------------------------------------------------------------ 注册信息

    public static boolean isFunction(String name) {
        return NAMES.contains(name);
    }

    public static int[] arityOf(String name) {
        if (!NAMES.contains(name)) {
            return null;
        }
        if (name.startsWith("norm") || name.startsWith("lnorm")) {
            return new int[] {1, 3}; // x[, μ, σ]
        }
        if (name.startsWith("exp")) {
            return new int[] {1, 2}; // x[, λ]
        }
        if (name.equals("unifpdf")
                || name.equals("unifcdf")
                || name.equals("gammapdf")
                || name.equals("gammacdf")
                || name.equals("fpdf")
                || name.equals("fcdf")
                || name.equals("betapdf")
                || name.equals("betacdf")
                || name.equals("binompmf")
                || name.equals("binomcdf")) {
            return new int[] {3, 3};
        }
        if (name.equals("hyperpmf") || name.equals("hypercdf")) {
            return new int[] {4, 4};
        }
        return new int[] {2, 2}; // chi2, t, pois
    }

    public static java.util.List<String> names() {
        java.util.List<String> list = new java.util.ArrayList<String>(NAMES);
        java.util.Collections.sort(list);
        return list;
    }

    /** 签名（帮助里显示成「normcdf(x[,μ,σ])：…」）。 */
    public static String usage(String name) {
        if (name.startsWith("norm") || name.startsWith("lnorm")) {
            return name + "(x[,μ,σ])";
        }
        if (name.startsWith("exp")) {
            return name + "(x[,λ])";
        }
        if (name.startsWith("unif")) {
            return name + "(x,a,b)";
        }
        if (name.startsWith("gamma")) {
            return name + "(x,k,θ)";
        }
        if (name.startsWith("chi2")) {
            return name + "(x,k)";
        }
        if (name.startsWith("tpdf") || name.startsWith("tcdf")) {
            return name + "(x,ν)";
        }
        if (name.startsWith("fpdf") || name.startsWith("fcdf")) {
            return name + "(x,d1,d2)";
        }
        if (name.startsWith("beta")) {
            return name + "(x,a,b)";
        }
        if (name.startsWith("binom")) {
            return name + "(k,n,p)";
        }
        if (name.startsWith("pois")) {
            return name + "(k,λ)";
        }
        if (name.startsWith("hyper")) {
            return name + "(k,N,K,n)";
        }
        return name + "(x,…)";
    }

    // ------------------------------------------------------------ 调用入口

    public static Value invoke(String name, List<Value> args) {
        int[] range = arityOf(name);
        if (args.size() < range[0] || args.size() > range[1]) {
            String expected =
                    range[0] == range[1] ? String.valueOf(range[0]) : range[0] + "~" + range[1];
            throw CalcException.badArgs(tr("probability.arity", name, expected, args.size()));
        }
        if (name.startsWith("binom") || name.startsWith("pois") || name.startsWith("hyper")) {
            return discrete(name, args);
        }
        boolean cdf = name.endsWith("cdf");
        if (name.startsWith("norm")) {
            double x = args.get(0).toDouble();
            double mu = args.size() >= 2 ? args.get(1).toDouble() : 0.0;
            double sigma = args.size() >= 3 ? args.get(2).toDouble() : 1.0;
            positive(sigma, tr("probability.sigma"));
            if (cdf) {
                return Value.ofDouble(0.5 * erfc(-(x - mu) / (sigma * Math.sqrt(2.0))));
            }
            double z = (x - mu) / sigma;
            return Value.ofDouble(Math.exp(-0.5 * z * z) / (sigma * Math.sqrt(2.0 * Math.PI)));
        }
        if (name.startsWith("lnorm")) {
            double x = args.get(0).toDouble();
            double mu = args.size() >= 2 ? args.get(1).toDouble() : 0.0;
            double sigma = args.size() >= 3 ? args.get(2).toDouble() : 1.0;
            positive(sigma, tr("probability.sigma"));
            if (x <= 0) {
                if (cdf) {
                    return Value.ZERO;
                }
                throw CalcException.domain(tr("probability.lognormal"));
            }
            double z = (Math.log(x) - mu) / sigma;
            if (cdf) {
                return Value.ofDouble(0.5 * erfc(-z / Math.sqrt(2.0)));
            }
            return Value.ofDouble(Math.exp(-0.5 * z * z) / (x * sigma * Math.sqrt(2.0 * Math.PI)));
        }
        if (name.startsWith("exp")) {
            double x = args.get(0).toDouble();
            double lambda = args.size() >= 2 ? args.get(1).toDouble() : 1.0;
            positive(lambda, "λ");
            if (x < 0) {
                if (cdf) {
                    return Value.ZERO;
                }
                throw CalcException.domain(tr("probability.exponential"));
            }
            return Value.ofDouble(cdf ? -Math.expm1(-lambda * x) : lambda * Math.exp(-lambda * x));
        }
        if (name.startsWith("unif")) {
            double x = args.get(0).toDouble();
            double a = args.get(1).toDouble();
            double b = args.get(2).toDouble();
            if (!(a < b)) {
                throw CalcException.domain(tr("probability.uniform"));
            }
            if (cdf) {
                if (x <= a) {
                    return Value.ZERO;
                }
                if (x >= b) {
                    return Value.ONE;
                }
                return Value.ofDouble((x - a) / (b - a));
            }
            return Value.ofDouble(x >= a && x <= b ? 1.0 / (b - a) : 0.0);
        }
        if (name.startsWith("gamma")) {
            double x = args.get(0).toDouble();
            double k = args.get(1).toDouble();
            double theta = args.get(2).toDouble();
            positive(k, tr("probability.shape"));
            positive(theta, tr("probability.scale"));
            if (x < 0) {
                if (cdf) {
                    return Value.ZERO;
                }
                throw CalcException.domain(tr("probability.gamma"));
            }
            if (cdf) {
                return Value.ofDouble(gammaP(k, x / theta));
            }
            return Value.ofDouble(
                    Math.exp((k - 1) * Math.log(x) - x / theta - lgamma(k) - k * Math.log(theta)));
        }
        if (name.startsWith("chi2")) {
            double x = args.get(0).toDouble();
            double k = args.get(1).toDouble();
            positive(k, tr("probability.chi_df"));
            if (x < 0) {
                if (cdf) {
                    return Value.ZERO;
                }
                throw CalcException.domain(tr("probability.chi"));
            }
            if (cdf) {
                return Value.ofDouble(gammaP(k / 2.0, x / 2.0));
            }
            return Value.ofDouble(
                    Math.exp(
                            (k / 2.0 - 1) * Math.log(x)
                                    - x / 2.0
                                    - lgamma(k / 2.0)
                                    - (k / 2.0) * Math.log(2.0)));
        }
        if (name.startsWith("tpdf") || name.startsWith("tcdf")) {
            double x = args.get(0).toDouble();
            double nu = args.get(1).toDouble();
            positive(nu, tr("probability.t_df"));
            if (cdf) {
                double tail = 0.5 * betaI(nu / (nu + x * x), nu / 2.0, 0.5);
                return Value.ofDouble(x >= 0 ? 1.0 - tail : tail);
            }
            return Value.ofDouble(
                    Math.exp(lgamma((nu + 1) / 2.0) - lgamma(nu / 2.0))
                            / Math.sqrt(nu * Math.PI)
                            * Math.pow(1 + x * x / nu, -(nu + 1) / 2.0));
        }
        if (name.startsWith("fpdf") || name.startsWith("fcdf")) {
            double x = args.get(0).toDouble();
            double d1 = args.get(1).toDouble();
            double d2 = args.get(2).toDouble();
            positive(d1, tr("probability.f_df1"));
            positive(d2, tr("probability.f_df2"));
            if (x < 0) {
                if (cdf) {
                    return Value.ZERO;
                }
                throw CalcException.domain(tr("probability.f"));
            }
            if (cdf) {
                return Value.ofDouble(betaI(d1 * x / (d1 * x + d2), d1 / 2.0, d2 / 2.0));
            }
            return Value.ofDouble(
                    Math.exp(
                            lgamma((d1 + d2) / 2.0)
                                    - lgamma(d1 / 2.0)
                                    - lgamma(d2 / 2.0)
                                    + (d1 / 2.0) * Math.log(d1 / d2)
                                    + (d1 / 2.0 - 1) * Math.log(x)
                                    - ((d1 + d2) / 2.0) * Math.log(1 + d1 * x / d2)));
        }
        if (name.startsWith("beta")) {
            double x = args.get(0).toDouble();
            double a = args.get(1).toDouble();
            double b = args.get(2).toDouble();
            positive(a, tr("probability.a"));
            positive(b, tr("probability.b"));
            if (x < 0 || x > 1) {
                if (cdf) {
                    return x < 0 ? Value.ZERO : Value.ONE;
                }
                throw CalcException.domain(tr("probability.beta"));
            }
            if (cdf) {
                return Value.ofDouble(betaI(x, a, b));
            }
            if (x == 0) {
                if (a < 1) {
                    throw CalcException.domain(tr("probability.left"));
                }
                return a == 1 ? Value.ofDouble(b) : Value.ZERO;
            }
            if (x == 1) {
                if (b < 1) {
                    throw CalcException.domain(tr("probability.right"));
                }
                return b == 1 ? Value.ofDouble(a) : Value.ZERO;
            }
            return Value.ofDouble(
                    Math.exp(
                            (a - 1) * Math.log(x)
                                    + (b - 1) * Math.log(1 - x)
                                    - (lgamma(a) + lgamma(b) - lgamma(a + b))));
        }
        throw CalcException.unknown(name);
    }

    // ------------------------------------------------------------ 离散分布

    private static Value discrete(String name, List<Value> args) {
        boolean cdf = name.endsWith("cdf");
        int expected = name.startsWith("hyper") ? 4 : (name.startsWith("binom") ? 3 : 2);
        if (args.size() != expected) {
            throw CalcException.badArgs(tr("probability.expected", name, expected));
        }
        if (name.startsWith("binom")) {
            long k = integer(args.get(0), "k");
            long n = integer(args.get(1), "n");
            nonNegative(k, "k");
            positive(n, "n");
            if (k > n) {
                return cdf ? Value.ONE : Value.ZERO;
            }
            double p = probability(args.get(2));
            if (args.get(2).isExact() && n <= MAX_EXACT_TRIALS) {
                try {
                    return binomialExact(k, n, args.get(2).asExact(), cdf);
                } catch (CalcException tooLarge) {
                    // 分子分母太大：退回 double
                }
            }
            return Value.ofDouble(binomialDouble(k, n, p, cdf));
        }
        if (name.startsWith("pois")) {
            long k = integer(args.get(0), "k");
            nonNegative(k, "k");
            double lambda = args.get(1).toDouble();
            positive(lambda, "λ");
            if (cdf) {
                return Value.ofDouble(gammaQ(k + 1.0, lambda));
            }
            return Value.ofDouble(Math.exp(-lambda + k * Math.log(lambda) - lgamma(k + 1.0)));
        }
        if (name.startsWith("hyper")) {
            long k = integer(args.get(0), "k");
            long total = integer(args.get(1), "N");
            long successes = integer(args.get(2), "K");
            long draws = integer(args.get(3), "n");
            positive(total, tr("probability.population"));
            nonNegative(successes, tr("probability.successes"));
            nonNegative(draws, tr("probability.draws"));
            if (successes > total || draws > total) {
                throw CalcException.domain(tr("probability.hyper"));
            }
            if (k < 0 || k > Math.min(successes, draws) || draws - k > total - successes) {
                return cdf ? (k < 0 ? Value.ZERO : Value.ONE) : Value.ZERO;
            }
            if (total <= MAX_EXACT_TRIALS) {
                try {
                    return hyperExact(k, total, successes, draws, cdf);
                } catch (CalcException tooLarge) {
                    // 退回 double
                }
            }
            return Value.ofDouble(hyperDouble(k, total, successes, draws, cdf));
        }
        throw CalcException.unknown(name);
    }

    private static Value binomialExact(long k, long n, Rational p, boolean cdf) {
        Rational q = Rational.ONE.subtract(p);
        if (!cdf) {
            return Value.of(
                    Rational.of(comb(n, k))
                            .multiply(p.pow((int) k))
                            .multiply(q.pow((int) (n - k))));
        }
        Rational sum = Rational.ZERO;
        for (long i = 0; i <= k; i++) {
            sum =
                    sum.add(
                            Rational.of(comb(n, i))
                                    .multiply(p.pow((int) i))
                                    .multiply(q.pow((int) (n - i))));
        }
        return Value.of(sum);
    }

    private static Value hyperExact(long k, long total, long successes, long draws, boolean cdf) {
        BigInteger denominator = comb(total, draws);
        Rational sum = Rational.ZERO;
        long lower = Math.max(0, draws - (total - successes));
        long upper = Math.min(draws, successes);
        if (!cdf) {
            BigInteger num = comb(successes, k).multiply(comb(total - successes, draws - k));
            return Value.of(Rational.of(num, denominator));
        }
        for (long i = lower; i <= k && i <= upper; i++) {
            BigInteger num = comb(successes, i).multiply(comb(total - successes, draws - i));
            sum = sum.add(Rational.of(num, denominator));
        }
        return Value.of(sum);
    }

    private static double binomialDouble(long k, long n, double p, boolean cdf) {
        if (p <= 0.0) {
            return cdf ? (k >= 0 ? 1.0 : 0.0) : (k == 0 ? 1.0 : 0.0);
        }
        if (p >= 1.0) {
            return cdf ? (k >= n ? 1.0 : 0.0) : (k == n ? 1.0 : 0.0);
        }
        double logPmf =
                lgamma(n + 1.0)
                        - lgamma(k + 1.0)
                        - lgamma(n - k + 1.0)
                        + k * Math.log(p)
                        + (n - k) * Math.log1p(-p);
        if (!cdf) {
            return Math.exp(logPmf);
        }
        // 小侧求和，避免 1 - 大和 的抵消
        if (k < n / 2) {
            double sum = 0.0;
            for (long i = 0; i <= k; i++) {
                sum +=
                        Math.exp(
                                lgamma(n + 1.0)
                                        - lgamma(i + 1.0)
                                        - lgamma(n - i + 1.0)
                                        + i * Math.log(p)
                                        + (n - i) * Math.log1p(-p));
            }
            return Math.min(1.0, sum);
        }
        double sum = 0.0;
        for (long i = k + 1; i <= n; i++) {
            sum +=
                    Math.exp(
                            lgamma(n + 1.0)
                                    - lgamma(i + 1.0)
                                    - lgamma(n - i + 1.0)
                                    + i * Math.log(p)
                                    + (n - i) * Math.log1p(-p));
        }
        return Math.max(0.0, 1.0 - sum);
    }

    private static double hyperDouble(long k, long total, long successes, long draws, boolean cdf) {
        long lower = Math.max(0, draws - (total - successes));
        long upper = Math.min(draws, successes);
        double logDenominator = logComb(total, draws);
        if (!cdf) {
            return Math.exp(
                    logComb(successes, k) + logComb(total - successes, draws - k) - logDenominator);
        }
        double sum = 0.0;
        for (long i = lower; i <= k && i <= upper; i++) {
            sum +=
                    Math.exp(
                            logComb(successes, i)
                                    + logComb(total - successes, draws - i)
                                    - logDenominator);
        }
        return Math.min(1.0, sum);
    }

    // ------------------------------------------------------------ 数值内核

    private static final double[] LANCZOS = {
        0.99999999999980993, 676.5203681218851, -1259.1392167224028,
        771.32342877765313, -176.61502916214059, 12.507343278686905,
        -0.13857109526572012, 9.9843695780195716e-6, 1.5056327351493116e-7
    };

    public static double lgamma(double x) {
        if (x < 0.5) {
            return Math.log(Math.PI / Math.abs(Math.sin(Math.PI * x))) - lgamma(1.0 - x);
        }
        x -= 1.0;
        double a = LANCZOS[0];
        double t = x + 7.5;
        for (int i = 1; i < LANCZOS.length; i++) {
            a += LANCZOS[i] / (x + i);
        }
        return 0.5 * Math.log(2.0 * Math.PI) + (x + 0.5) * Math.log(t) - t + Math.log(a);
    }

    private static final double EPS = 1e-15;
    private static final int MAX_ITERATIONS = 10000;
    private static final double FPMIN = 1e-300;

    /** 正则化不完全伽马：下侧 P(a,x)。 */
    public static double gammaP(double a, double x) {
        if (x <= 0.0) {
            return 0.0;
        }
        return x < a + 1.0 ? gammaSeries(a, x) : 1.0 - gammaContinued(a, x);
    }

    /** 正则化不完全伽马：上侧 Q(a,x)。 */
    public static double gammaQ(double a, double x) {
        if (x <= 0.0) {
            return 1.0;
        }
        return x < a + 1.0 ? 1.0 - gammaSeries(a, x) : gammaContinued(a, x);
    }

    private static double gammaSeries(double a, double x) {
        double sum = 1.0 / a;
        double term = sum;
        double ap = a;
        for (int n = 0; n < MAX_ITERATIONS; n++) {
            ap += 1.0;
            term *= x / ap;
            sum += term;
            if (Math.abs(term) < Math.abs(sum) * EPS) {
                break;
            }
        }
        return Math.exp(-x + a * Math.log(x) - lgamma(a)) * sum;
    }

    private static double gammaContinued(double a, double x) {
        double b = x + 1.0 - a;
        double c = 1.0 / FPMIN;
        double d = 1.0 / b;
        double h = d;
        for (int i = 1; i <= MAX_ITERATIONS; i++) {
            double an = -i * (i - a);
            b += 2.0;
            d = an * d + b;
            if (Math.abs(d) < FPMIN) {
                d = FPMIN;
            }
            c = b + an / c;
            if (Math.abs(c) < FPMIN) {
                c = FPMIN;
            }
            d = 1.0 / d;
            double delta = d * c;
            h *= delta;
            if (Math.abs(delta - 1.0) < EPS) {
                break;
            }
        }
        return Math.exp(-x + a * Math.log(x) - lgamma(a)) * h;
    }

    /** 正则化不完全 Beta：I_x(a,b)。 */
    public static double betaI(double x, double a, double b) {
        if (x <= 0.0) {
            return 0.0;
        }
        if (x >= 1.0) {
            return 1.0;
        }
        double front =
                Math.exp(
                        lgamma(a + b)
                                - lgamma(a)
                                - lgamma(b)
                                + a * Math.log(x)
                                + b * Math.log1p(-x));
        if (x < (a + 1.0) / (a + b + 2.0)) {
            return front * betaContinued(x, a, b) / a;
        }
        return 1.0 - front * betaContinued(1.0 - x, b, a) / b;
    }

    private static double betaContinued(double x, double a, double b) {
        double qab = a + b;
        double qap = a + 1.0;
        double qam = a - 1.0;
        double c = 1.0;
        double d = 1.0 - qab * x / qap;
        if (Math.abs(d) < FPMIN) {
            d = FPMIN;
        }
        d = 1.0 / d;
        double h = d;
        for (int m = 1; m <= MAX_ITERATIONS; m++) {
            int m2 = 2 * m;
            double aa = m * (b - m) * x / ((qam + m2) * (a + m2));
            d = 1.0 + aa * d;
            if (Math.abs(d) < FPMIN) {
                d = FPMIN;
            }
            c = 1.0 + aa / c;
            if (Math.abs(c) < FPMIN) {
                c = FPMIN;
            }
            d = 1.0 / d;
            h *= d * c;
            aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2));
            d = 1.0 + aa * d;
            if (Math.abs(d) < FPMIN) {
                d = FPMIN;
            }
            c = 1.0 + aa / c;
            if (Math.abs(c) < FPMIN) {
                c = FPMIN;
            }
            d = 1.0 / d;
            double delta = d * c;
            h *= delta;
            if (Math.abs(delta - 1.0) < EPS) {
                break;
            }
        }
        return h;
    }

    /** 互补误差函数；正态分布靠它，比再写一套 A&S 逼近更稳。 */
    public static double erfc(double x) {
        double ax = Math.abs(x);
        double q = gammaQ(0.5, ax * ax);
        return x >= 0 ? q : 2.0 - q;
    }

    // ------------------------------------------------------------ 小工具

    private static long integer(Value value, String what) {
        if (!value.isExact() || !value.asExact().isInteger()) {
            throw CalcException.badArgs(tr("probability.integer", what));
        }
        Rational r = value.asExact();
        if (r.numerator().bitLength() > 62) {
            throw CalcException.domain(tr("probability.large", what));
        }
        return r.numerator().longValue();
    }

    private static void positive(double value, String what) {
        if (!(value > 0.0) || Double.isInfinite(value)) {
            throw CalcException.domain(tr("probability.positive", what));
        }
    }

    private static void positive(long value, String what) {
        if (value <= 0) {
            throw CalcException.domain(tr("probability.positive", what));
        }
    }

    private static void nonNegative(long value, String what) {
        if (value < 0) {
            throw CalcException.domain(tr("probability.nonnegative", what));
        }
    }

    private static double probability(Value value) {
        double p = value.toDouble();
        if (!(p >= 0.0 && p <= 1.0)) {
            throw CalcException.domain(tr("probability.range"));
        }
        return p;
    }

    static BigInteger comb(long n, long k) {
        if (k < 0 || k > n) {
            return BigInteger.ZERO;
        }
        k = Math.min(k, n - k);
        BigInteger result = BigInteger.ONE;
        for (long i = 1; i <= k; i++) {
            result = result.multiply(BigInteger.valueOf(n - k + i)).divide(BigInteger.valueOf(i));
        }
        return result;
    }

    private static double logComb(long n, long k) {
        return lgamma(n + 1.0) - lgamma(k + 1.0) - lgamma(n - k + 1.0);
    }
}
