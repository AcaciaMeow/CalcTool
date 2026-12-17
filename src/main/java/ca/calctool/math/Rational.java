// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import static ca.calctool.Lang.tr;

import java.math.BigInteger;

/**
 * 精确有理数：分子带符号，分母恒为正，已约分。
 *
 * <p>所有构造都走 {@link #of(BigInteger, BigInteger)}，因此不变式在整个模块内保持。
 */
public final class Rational implements Comparable<Rational> {

    public static final Rational ZERO = new Rational(BigInteger.ZERO, BigInteger.ONE);
    public static final Rational ONE = new Rational(BigInteger.ONE, BigInteger.ONE);
    public static final Rational MINUS_ONE = new Rational(BigInteger.valueOf(-1), BigInteger.ONE);
    public static final Rational HALF = new Rational(BigInteger.ONE, BigInteger.valueOf(2));

    private final BigInteger num;
    private final BigInteger den;

    private Rational(BigInteger num, BigInteger den) {
        this.num = num;
        this.den = den;
    }

    // ---------------------------------------------------------------- 构造

    public static Rational of(BigInteger value) {
        return new Rational(value, BigInteger.ONE);
    }

    public static Rational of(long value) {
        return new Rational(BigInteger.valueOf(value), BigInteger.ONE);
    }

    public static Rational of(long numerator, long denominator) {
        return of(BigInteger.valueOf(numerator), BigInteger.valueOf(denominator));
    }

    public static Rational of(BigInteger numerator, BigInteger denominator) {
        if (denominator.signum() == 0) {
            throw CalcException.divZero();
        }
        Limits.checkTime();
        if (numerator.signum() == 0) {
            return ZERO;
        }
        BigInteger n = numerator;
        BigInteger d = denominator;
        if (d.signum() < 0) {
            n = n.negate();
            d = d.negate();
        }
        if (n.bitLength() > Limits.MAX_BITS || d.bitLength() > Limits.MAX_BITS) {
            throw CalcException.tooLarge();
        }
        if (d.equals(BigInteger.ONE)) {
            return new Rational(n, BigInteger.ONE);
        }
        if (Limits.tooLargeToGcd(n, d)) {
            throw CalcException.tooLarge();
        }
        BigInteger g = n.gcd(d);
        if (!g.equals(BigInteger.ONE)) {
            n = n.divide(g);
            d = d.divide(g);
        }
        return new Rational(n, d);
    }

    /**
     * 解析十进制字面量：{@code 12}、{@code 1.5}、{@code .5}、{@code 2e3}、{@code 1.5e-3}。
     * 词法层保证不会传入符号。
     */
    public static Rational parse(String text) {
        String s = text;
        int expAt = -1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == 'e' || c == 'E') {
                expAt = i;
                break;
            }
        }
        String mantissa = expAt < 0 ? s : s.substring(0, expAt);
        int exponent = 0;
        if (expAt >= 0) {
            exponent = Integer.parseInt(s.substring(expAt + 1));
        }
        int dot = mantissa.indexOf('.');
        String digits;
        int scale;
        if (dot < 0) {
            digits = mantissa;
            scale = 0;
        } else {
            digits = mantissa.substring(0, dot) + mantissa.substring(dot + 1);
            scale = mantissa.length() - dot - 1;
        }
        if (digits.isEmpty()) {
            digits = "0";
        }
        int e = exponent - scale;
        if (e > Limits.MAX_DIGITS || e < -Limits.MAX_DIGITS) {
            throw CalcException.tooLarge();
        }
        BigInteger n = new BigInteger(digits);
        if (e >= 0) {
            return of(n.multiply(BigInteger.TEN.pow(e)), BigInteger.ONE);
        }
        return of(n, BigInteger.TEN.pow(-e));
    }

    // ---------------------------------------------------------------- 访问

    public BigInteger numerator() {
        return num;
    }

    public BigInteger denominator() {
        return den;
    }

    public boolean isInteger() {
        return den.equals(BigInteger.ONE);
    }

    /** Signed two's complement bit length excludes the sign bit, including Long.MIN_VALUE. */
    public boolean exceeds(int digits) {
        if (isInteger()) return false;
        if (digits < 0) return num.bitLength() > 63 || den.bitLength() > 63;
        BigInteger cap = BigInteger.TEN.pow(digits);
        return num.abs().compareTo(cap) > 0 || den.compareTo(cap) > 0;
    }

    public boolean isZero() {
        return num.signum() == 0;
    }

    public int signum() {
        return num.signum();
    }

    public double toDouble() {
        double n = num.doubleValue();
        double d = den.doubleValue();
        if (Double.isFinite(n) && Double.isFinite(d)) return n / d;
        return new java.math.BigDecimal(num)
                .divide(new java.math.BigDecimal(den), java.math.MathContext.DECIMAL128)
                .doubleValue();
    }

    // ---------------------------------------------------------------- 运算

    public Rational add(Rational o) {
        if (isZero()) {
            return o;
        }
        if (o.isZero()) {
            return this;
        }
        BigInteger a = num.multiply(o.den);
        BigInteger b = o.num.multiply(den);
        if (a.bitLength() > Limits.MAX_BITS || b.bitLength() > Limits.MAX_BITS) {
            throw CalcException.tooLarge();
        }
        return of(a.add(b), den.multiply(o.den));
    }

    public Rational subtract(Rational o) {
        return add(o.negate());
    }

    public Rational multiply(Rational o) {
        if (isZero() || o.isZero()) {
            return ZERO;
        }
        return of(num.multiply(o.num), den.multiply(o.den));
    }

    public Rational divide(Rational o) {
        if (o.isZero()) {
            throw CalcException.divZero();
        }
        return of(num.multiply(o.den), den.multiply(o.num));
    }

    public Rational negate() {
        return new Rational(num.negate(), den);
    }

    public Rational abs() {
        return num.signum() < 0 ? negate() : this;
    }

    public Rational invert() {
        if (isZero()) {
            throw CalcException.divZero();
        }
        return of(den, num);
    }

    /** 整数次幂；负指数会取倒数。 */
    public Rational pow(int exponent) {
        if (exponent < -Limits.MAX_EXPONENT) throw CalcException.tooLarge();
        if (exponent == 0) {
            return ONE;
        }
        if (exponent < 0) {
            return invert().pow(-exponent);
        }
        if (exponent > Limits.MAX_EXPONENT) {
            throw CalcException.tooLarge();
        }
        if (isZero()) {
            return ZERO;
        }
        long estBits = (long) Math.max(num.bitLength(), den.bitLength()) * exponent;
        if (estBits > Limits.MAX_BITS) {
            throw CalcException.tooLarge();
        }
        return of(num.pow(exponent), den.pow(exponent));
    }

    /** 幂等于 10 的多少次方；不是整次幂时返回 null。 */
    public Integer intLogOf(BigInteger base) {
        if (base.compareTo(BigInteger.ONE) <= 0 || signum() <= 0) {
            return null;
        }
        BigInteger b = base;
        BigInteger n = num;
        BigInteger d = den;
        int k = 0;
        if (n.compareTo(d) >= 0) {
            while (true) {
                BigInteger[] qr = n.divideAndRemainder(b);
                if (qr[1].signum() != 0) {
                    break;
                }
                n = qr[0];
                k++;
                if (k > Limits.MAX_DIGITS) {
                    return null;
                }
            }
        } else {
            while (true) {
                BigInteger[] qr = d.divideAndRemainder(b);
                if (qr[1].signum() != 0) {
                    break;
                }
                d = qr[0];
                k--;
                if (k < -Limits.MAX_DIGITS) {
                    return null;
                }
            }
        }
        if (n.equals(BigInteger.ONE) && d.equals(BigInteger.ONE)) {
            return Integer.valueOf(k);
        }
        return null;
    }

    // ---------------------------------------------------------------- 取整

    public Rational trunc() {
        return of(num.divide(den));
    }

    public Rational floor() {
        BigInteger[] qr = num.divideAndRemainder(den);
        BigInteger q = qr[0];
        if (qr[1].signum() != 0 && num.signum() < 0) {
            q = q.subtract(BigInteger.ONE);
        }
        return of(q);
    }

    public Rational ceil() {
        BigInteger[] qr = num.divideAndRemainder(den);
        BigInteger q = qr[0];
        if (qr[1].signum() != 0 && num.signum() > 0) {
            q = q.add(BigInteger.ONE);
        }
        return of(q);
    }

    /** 四舍五入，.5 远离零。 */
    public Rational round() {
        BigInteger[] qr = num.divideAndRemainder(den);
        BigInteger q = qr[0];
        BigInteger rem = qr[1].abs();
        if (rem.multiply(BigInteger.valueOf(2)).compareTo(den) >= 0) {
            q = num.signum() > 0 ? q.add(BigInteger.ONE) : q.subtract(BigInteger.ONE);
        }
        return of(q);
    }

    /** 保留 n 位小数后四舍五入（n 可为负）。 */
    public Rational roundTo(int digits) {
        Rational scale = of(BigInteger.TEN.pow(Math.abs(digits)));
        Rational scaled = digits >= 0 ? multiply(scale) : divide(scale);
        Rational r = scaled.round();
        return digits >= 0 ? r.divide(scale) : r.multiply(scale);
    }

    public Rational toIntegerOrFail(String what) {
        if (!isInteger()) {
            throw CalcException.badArgs(tr("error.integer_required", what, this));
        }
        return this;
    }

    // ---------------------------------------------------------------- 比较

    @Override
    public int compareTo(Rational o) {
        return num.multiply(o.den).compareTo(o.num.multiply(den));
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Rational)) {
            return false;
        }
        Rational o = (Rational) obj;
        return num.equals(o.num) && den.equals(o.den);
    }

    @Override
    public int hashCode() {
        return num.hashCode() * 31 + den.hashCode();
    }

    @Override
    public String toString() {
        return isInteger() ? num.toString() : num + "/" + den;
    }
}
