// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * 将数值格式化为小数、分数、科学计数法或二进制文本。
 *
 * <p>所有方法都只负责"把一个 {@link Value} 变成字符串"，不判断该显示哪种。
 */
public final class Formatter {

    private static final BigInteger TWO = BigInteger.valueOf(2);
    private static final BigInteger FIVE = BigInteger.valueOf(5);
    private static final double SCI_HIGH = 1e12;
    private static final double SCI_LOW = 1e-6;

    private Formatter() {}

    // ------------------------------------------------------------ 小数

    public static String decimal(Value v, int digits) {
        if (v.isText()) {
            return v.asText();
        }
        if (v.isExact()) {
            return exactDecimal(v.asExact(), digits);
        }
        return doubleDecimal(v.toDouble(), digits);
    }

    private static String exactDecimal(Rational r, int digits) {
        if (r.isZero()) {
            return "0";
        }
        // 整数原样输出：精确值没有浮点误差，没有理由截成科学计数（2^100 要显示 31 位）
        if (r.isInteger()) {
            return r.numerator().toString();
        }
        double approx = r.toDouble();
        if (Double.isInfinite(approx)
                || approx >= SCI_HIGH
                || approx <= -SCI_HIGH
                || Math.abs(approx) < SCI_LOW) {
            return scientificExact(r, digits);
        }
        String terminating = terminatingDecimal(r);
        if (terminating != null) {
            return terminating;
        }
        Rational rounded = r.roundTo(digits);
        return fixed(rounded, digits) + "…";
    }

    private static String doubleDecimal(double d, int digits) {
        if (d == 0.0) {
            return "0";
        }
        if (Math.abs(d) >= SCI_HIGH || Math.abs(d) < SCI_LOW) {
            return scientificDouble(d, digits);
        }
        if (d == Math.rint(d) && Math.abs(d) < 1e15) {
            return Long.toString((long) d);
        }
        return String.format(Locale.ROOT, "%." + digits + "f", d) + "…";
    }

    /** 分母只含 2 和 5 时给出精确小数；否则 {@code null}。 */
    private static String terminatingDecimal(Rational r) {
        BigInteger den = r.denominator();
        int twos = 0;
        int fives = 0;
        while (den.mod(TWO).signum() == 0) {
            den = den.divide(TWO);
            twos++;
        }
        while (den.mod(FIVE).signum() == 0) {
            den = den.divide(FIVE);
            fives++;
        }
        if (!den.equals(BigInteger.ONE)) {
            return null;
        }
        int scale = Math.max(twos, fives);
        BigDecimal bd =
                new BigDecimal(r.numerator())
                        .divide(new BigDecimal(r.denominator()), scale, RoundingMode.HALF_UP);
        return trimZeros(bd.toPlainString());
    }

    private static String fixed(Rational r, int digits) {
        return new BigDecimal(r.numerator())
                .divide(new BigDecimal(r.denominator()), digits, RoundingMode.HALF_UP)
                .toPlainString();
    }

    // ------------------------------------------------------------ 分数

    /**
     * 分数形态；**没有**分数形态时返回 {@code null}。
     *
     * <p>整数没有分数形式，降级成 double 的值也没有
     * ——{@code sqrt(2)} 不会硬凑一个 {@code 1393/985}。
     */
    public static String fraction(Value v) {
        if (v.isText() || !v.isExact()) {
            return null;
        }
        Rational r = v.asExact();
        if (r.isInteger()) {
            return null;
        }
        return r.numerator() + "/" + r.denominator();
    }

    // ------------------------------------------------------------ 科学计数

    public static String scientific(Value v, int digits) {
        if (v.isText()) {
            return v.asText();
        }
        return v.isExact()
                ? scientificExact(v.asExact(), digits)
                : scientificDouble(v.toDouble(), digits);
    }

    private static String scientificDouble(double d, int digits) {
        String s = String.format(Locale.ROOT, "%." + Math.max(0, digits - 1) + "e", d);
        return normalizeSci(s);
    }

    private static String scientificExact(Rational r, int digits) {
        BigDecimal q =
                new BigDecimal(r.numerator())
                        .divide(
                                new BigDecimal(r.denominator()),
                                new MathContext(Math.max(20, digits + 8), RoundingMode.HALF_UP));
        q = q.round(new MathContext(digits, RoundingMode.HALF_UP)).stripTrailingZeros();
        String unscaled = q.unscaledValue().abs().toString();
        int exponent = unscaled.length() - q.scale() - 1;
        StringBuilder mantissa = new StringBuilder();
        if (q.signum() < 0) {
            mantissa.append('-');
        }
        mantissa.append(unscaled.charAt(0));
        if (unscaled.length() > 1) {
            mantissa.append('.').append(unscaled.substring(1));
        }
        return mantissa + "e" + exponent;
    }

    private static String normalizeSci(String raw) {
        int e = raw.indexOf('e');
        if (e < 0) {
            return trimZeros(raw);
        }
        String mantissa = trimZeros(raw.substring(0, e));
        int exponent = Integer.parseInt(raw.substring(e + 1));
        return mantissa + "e" + exponent;
    }

    // ------------------------------------------------------------ 二进制

    public static String binary(Value v) {
        if (v.isText()) {
            return v.asText();
        }
        BigInteger n =
                v.isExact()
                        ? v.asExact().trunc().numerator()
                        : BigInteger.valueOf(
                                (long)
                                        (v.toDouble() < 0
                                                ? Math.ceil(v.toDouble())
                                                : Math.floor(v.toDouble())));
        if (n.bitLength() <= 63) {
            return Long.toBinaryString(n.longValue());
        }
        return n.toString(2);
    }

    // ------------------------------------------------------------ 工具

    private static String trimZeros(String s) {
        int dot = s.indexOf('.');
        if (dot < 0) {
            return s;
        }
        int end = s.length();
        while (end > dot + 1 && s.charAt(end - 1) == '0') {
            end--;
        }
        if (end == dot + 1) {
            end = dot;
        }
        return s.substring(0, end);
    }
}
