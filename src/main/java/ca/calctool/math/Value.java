// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import static ca.calctool.Lang.tr;

import java.math.BigInteger;

/**
 * 求值用的统一值：要么是精确有理数，要么是已降级的 double，要么是文本（物品整理这类）。
 *
 * <p>降级不可逆：任何一步引入 double，之后的所有运算都按 double 走。
 * 文本值不能参与运算，只能在最外层显示。
 */
public final class Value {

    public static final Value ZERO = new Value(Rational.ZERO, true);
    public static final Value ONE = new Value(Rational.ONE, true);
    public static final Value TWO = new Value(Rational.of(2), true);

    private final Rational exact;
    private final double approx;
    private final boolean exactFlag;
    private final String text;

    private Value(Rational exact, boolean exactFlag) {
        this.exact = exact;
        this.approx = 0.0;
        this.exactFlag = exactFlag;
        this.text = null;
    }

    private Value(double approx) {
        this.exact = null;
        this.approx = approx;
        this.exactFlag = false;
        this.text = null;
    }

    private Value(String text) {
        this.exact = null;
        this.approx = 0.0;
        this.exactFlag = false;
        this.text = text;
    }

    // ---------------------------------------------------------------- 构造

    public static Value of(Rational r) {
        if (r.exceeds(Limits.exactDigits())) {
            double d = r.toDouble();
            if (!Double.isFinite(d) || d == 0.0)
                throw CalcException.domain(tr("error.fraction_range"));
            return new Value(d);
        }
        return r.isZero() ? ZERO : new Value(r, true);
    }

    public static Value of(long v) {
        return of(Rational.of(v));
    }

    public static Value of(BigInteger v) {
        return of(Rational.of(v));
    }

    public static Value ofDouble(double d) {
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            throw CalcException.domain(tr("error.numeric_range"));
        }
        return new Value(d);
    }

    /** 文本结果（{@code item}/{@code stack}/{@code signalchest}/{@code signaloverflow}）。 */
    public static Value text(String s) {
        if (s == null) {
            throw new IllegalArgumentException(tr("error.null_text"));
        }
        return new Value(s);
    }

    // ---------------------------------------------------------------- 访问

    public boolean isText() {
        return text != null;
    }

    public String asText() {
        return text;
    }

    public boolean isExact() {
        return exactFlag;
    }

    /** 仅当 {@link #isExact()} 时有意义。 */
    public Rational asExact() {
        if (!exactFlag) {
            throw new IllegalStateException(
                    text != null ? tr("error.no_exact_text") : tr("error.no_exact_double"));
        }
        return exact;
    }

    public double toDouble() {
        requireNumber();
        return exactFlag ? exact.toDouble() : approx;
    }

    public boolean isZero() {
        requireNumber();
        return exactFlag ? exact.isZero() : approx == 0.0;
    }

    public int signum() {
        requireNumber();
        return exactFlag ? exact.signum() : (int) Math.signum(approx);
    }

    private void requireNumber() {
        if (text != null) {
            throw CalcException.syntax(tr("error.text"));
        }
    }

    // ---------------------------------------------------------------- 四则

    public Value add(Value o) {
        requireNumber();
        o.requireNumber();
        if (exactFlag && o.exactFlag) {
            return of(exact.add(o.exact));
        }
        return ofDouble(toDouble() + o.toDouble());
    }

    public Value subtract(Value o) {
        requireNumber();
        o.requireNumber();
        if (exactFlag && o.exactFlag) {
            return of(exact.subtract(o.exact));
        }
        return ofDouble(toDouble() - o.toDouble());
    }

    public Value multiply(Value o) {
        requireNumber();
        o.requireNumber();
        if (exactFlag && o.exactFlag) {
            return of(exact.multiply(o.exact));
        }
        return ofDouble(toDouble() * o.toDouble());
    }

    public Value divide(Value o) {
        requireNumber();
        o.requireNumber();
        if (o.isZero()) {
            throw CalcException.divZero();
        }
        if (exactFlag && o.exactFlag) {
            return of(exact.divide(o.exact));
        }
        return ofDouble(toDouble() / o.toDouble());
    }

    /** 整除：Java 的 {@code /}（向零截断）。 */
    public Value intDiv(Value o) {
        requireNumber();
        o.requireNumber();
        if (o.isZero()) {
            throw CalcException.divZero();
        }
        if (exactFlag && o.exactFlag) {
            return of(exact.divide(o.exact).trunc());
        }
        double q = toDouble() / o.toDouble();
        return ofDouble(q < 0 ? Math.ceil(q) : Math.floor(q));
    }

    /** 求余：Java 的 {@code %}（符号随被除数）。 */
    public Value mod(Value o) {
        requireNumber();
        o.requireNumber();
        if (o.isZero()) {
            throw CalcException.divZero();
        }
        if (exactFlag && o.exactFlag) {
            Rational q = exact.divide(o.exact).trunc();
            return of(exact.subtract(o.exact.multiply(q)));
        }
        return ofDouble(toDouble() % o.toDouble());
    }

    public Value negate() {
        requireNumber();
        return exactFlag ? of(exact.negate()) : ofDouble(-approx);
    }

    public Value abs() {
        requireNumber();
        return exactFlag ? of(exact.abs()) : ofDouble(Math.abs(approx));
    }

    public Value pow(Value exponent) {
        requireNumber();
        exponent.requireNumber();
        if (exponent.exactFlag && exponent.exact.isInteger()) {
            if (exponent.exact.numerator().bitLength() > 31) {
                throw CalcException.tooLarge();
            }
            int e = exponent.exact.numerator().intValue();
            if (exactFlag) {
                if (e < 0 && exact.isZero()) {
                    throw CalcException.divZero();
                }
                return of(exact.pow(e));
            }
            return ofDouble(Math.pow(approx, e));
        }
        if (exactFlag && exponent.exactFlag) {
            Rational r = Exactness.powExact(exact, exponent.exact);
            if (r != null) {
                return of(r);
            }
            if (exact.signum() < 0) {
                throw CalcException.domain(tr("error.negative_power"));
            }
            return ofDouble(Math.pow(exact.toDouble(), exponent.exact.toDouble()));
        }
        double base = toDouble();
        if (base < 0.0) {
            throw CalcException.domain(tr("error.negative_power"));
        }
        return ofDouble(Math.pow(base, exponent.toDouble()));
    }

    // ---------------------------------------------------------------- 比较

    public int compareTo(Value o) {
        requireNumber();
        o.requireNumber();
        if (exactFlag && o.exactFlag) {
            return exact.compareTo(o.exact);
        }
        return Double.compare(toDouble(), o.toDouble());
    }

    @Override
    public String toString() {
        if (text != null) {
            return text;
        }
        return exactFlag ? exact.toString() : Double.toString(approx);
    }
}
