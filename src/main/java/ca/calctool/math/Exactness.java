// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import java.math.BigInteger;

/**
 * 精确化工具。
 *
 * <p>只做"能证明它精确"的运算：开方、整数幂、对数。证不了就返回 {@code null}，
 * 由调用方降级到 double。
 */
final class Exactness {

    private Exactness() {}

    // ------------------------------------------------------------ 开方

    /** 完全平方则返回根，否则 {@code null}。 */
    static BigInteger sqrtExact(BigInteger n) {
        if (n.signum() < 0) {
            return null;
        }
        if (n.signum() == 0) {
            return BigInteger.ZERO;
        }
        BigInteger x = BigInteger.ONE.shiftLeft((n.bitLength() + 1) / 2);
        while (true) {
            BigInteger y = x.add(n.divide(x)).shiftRight(1);
            if (y.compareTo(x) >= 0) {
                break;
            }
            x = y;
        }
        return x.multiply(x).equals(n) ? x : null;
    }

    /** 完全 {@code q} 次方则返回根（{@code q>=2}，负数允许当且仅当 q 为奇数）。 */
    static BigInteger rootExact(BigInteger n, int q) {
        if (q <= 0) {
            return null;
        }
        if (q == 1) {
            return n;
        }
        if (q == 2) {
            return sqrtExact(n);
        }
        if (n.signum() < 0) {
            if (q % 2 == 0) {
                return null;
            }
            BigInteger r = rootExact(n.negate(), q);
            return r == null ? null : r.negate();
        }
        if (n.signum() == 0) {
            return BigInteger.ZERO;
        }
        BigInteger x = BigInteger.ONE.shiftLeft(n.bitLength() / q + 1);
        BigInteger qBig = BigInteger.valueOf(q);
        while (true) {
            BigInteger y =
                    x.multiply(BigInteger.valueOf(q - 1L)).add(n.divide(x.pow(q - 1))).divide(qBig);
            if (y.compareTo(x) >= 0) {
                break;
            }
            x = y;
        }
        return x.pow(q).equals(n) ? x : null;
    }

    /**
     * 有理数的精确 {@code q} 次根；不是完全幂时返回 {@code null}。
     */
    static Rational rootExact(Rational r, int q) {
        if (q == 1) {
            return r;
        }
        BigInteger num = rootExact(r.numerator(), q);
        if (num == null) {
            return null;
        }
        BigInteger den = rootExact(r.denominator(), q);
        if (den == null) {
            return null;
        }
        return Rational.of(num, den);
    }

    // ------------------------------------------------------------ 幂

    /**
     * 有理数的有理数次幂，能精确才算。
     *
     * <p>指数必须已化成最简分数 {@code p/q}：q=1 走整数幂；q>1 先做整数幂再开 q 次根。
     */
    static Rational powExact(Rational base, Rational exponent) {
        BigInteger p = exponent.numerator();
        BigInteger q = exponent.denominator();
        if (p.bitLength() > 24) {
            return null;
        }
        int ip = p.intValue();
        if (base.isZero()) {
            if (ip > 0) {
                return Rational.ZERO;
            }
            if (ip == 0) {
                return Rational.ONE;
            }
            return null;
        }
        if (q.equals(BigInteger.ONE)) {
            return base.pow(ip);
        }
        int iq = q.intValue();
        if (iq > 64) {
            return null;
        }
        Rational positive = ip >= 0 ? base.pow(ip) : base.invert().pow(-ip);
        if (positive == null) {
            return null;
        }
        Rational root = rootExact(positive, iq);
        if (root == null) {
            return null;
        }
        // 负底数 + 偶次根无实解
        if (base.signum() < 0 && iq % 2 == 0) {
            return null;
        }
        return root;
    }

    /**
     * {@code log_base(arg)} 的精确整数值；不是整次幂返回 {@code null}。
     */
    static Integer logExact(Rational arg, BigInteger base) {
        if (arg.signum() <= 0 || base.compareTo(BigInteger.valueOf(2)) < 0) {
            return null;
        }
        return arg.intLogOf(base);
    }

    // ------------------------------------------------------------ 小数 → 简单分数

    /**
     * 把近似值贴到分母不超过 {@code maxDen} 的简单分数上；差超过 {@code eps} 返回 {@code null}。
     *
     * <p>用于分数态：double 结果 {@code 0.3333333333333333} → {@code 1/3}。
     */
    static Rational nearFraction(double v, int maxDen, double eps) {
        if (Double.isNaN(v) || Double.isInfinite(v) || maxDen < 1) {
            return null;
        }
        Rational best = null;
        double bestErr = eps;
        for (int d = 1; d <= maxDen; d++) {
            long n = Math.round(v * d);
            double err = Math.abs(v - (double) n / d);
            if (err < bestErr) {
                bestErr = err;
                best = Rational.of(BigInteger.valueOf(n), BigInteger.valueOf(d));
            }
        }
        return best;
    }

    /** 把近似值贴到 {@code 0, ±1/2, ±1}（三角函数用）。 */
    static Rational snapTrig(double v) {
        double[] targets = {0.0, 0.5, -0.5, 1.0, -1.0};
        Rational[] exact = {
            Rational.ZERO, Rational.HALF, Rational.HALF.negate(), Rational.ONE, Rational.MINUS_ONE
        };
        for (int i = 0; i < targets.length; i++) {
            if (Math.abs(v - targets[i]) < 1e-12) {
                return exact[i];
            }
        }
        return null;
    }

    /** 角度是否是 15° 的整数倍（三角函数精确化的前提）。 */
    static boolean isMultipleOf15(double degrees) {
        if (Double.isNaN(degrees) || Double.isInfinite(degrees)) {
            return false;
        }
        double k = degrees / 15.0;
        return Math.abs(k - Math.rint(k)) < 1e-9;
    }
}
