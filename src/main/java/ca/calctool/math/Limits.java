// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import java.math.BigInteger;

/**
 * 位数上限与 1 秒熔断。
 *
 * <p>只保护"重运算"：乘、除、幂、阶乘、gcd。加减与比较不检查。
 */
public final class Limits {

    /** 单个 BigInteger（分子或分母）允许的最大十进制位数。 */
    public static final int MAX_DIGITS = 30000;

    /** 参与 gcd 约分时允许的最大十进制位数。 */
    public static final int MAX_GCD_DIGITS = 10000;

    /** 阶乘实参上限。 */
    public static final int MAX_FACTORIAL = 8000;

    /** 幂的整数指数绝对值上限（防止 2^(-10^9) 这种先爆炸再判负）。 */
    public static final int MAX_EXPONENT = 1000000;

    /** 单次调用允许的最大实参个数（变参函数的上限）。 */
    public static final int MAX_ARGS = 127;

    // -1 selects the signed int64 boundary. Nonnegative values support legacy settings.
    private static volatile int exactDigits = -1;

    public static int exactDigits() {
        return exactDigits;
    }

    public static void setExactDigits(int digits) {
        exactDigits = Math.max(-1, Math.min(digits, 19));
    }

    /** 30000 位约等于 99658 个二进制位。 */
    static final int MAX_BITS = bitsForDigits(MAX_DIGITS);

    static final int MAX_GCD_BITS = bitsForDigits(MAX_GCD_DIGITS);

    static final long BUDGET_NANOS = 1000L * 1000L * 1000L;

    private static final ThreadLocal<Long> deadline = new ThreadLocal<>();

    private Limits() {}

    static int bitsForDigits(int digits) {
        return (int) Math.ceil(digits / Math.log10(2.0));
    }

    public static <T> T timed(long millis, java.util.function.Supplier<T> operation) {
        Long old = deadline.get();
        long end = System.nanoTime() + millis * 1_000_000L;
        deadline.set(old == null ? end : Math.min(old, end));
        try {
            T result = operation.get();
            checkTime();
            return result;
        } finally {
            if (old == null) deadline.remove();
            else deadline.set(old);
        }
    }

    public static void checkTime() {
        Long end = deadline.get();
        if (Thread.currentThread().isInterrupted() || (end != null && System.nanoTime() - end >= 0))
            throw CalcException.tooLarge();
    }

    /** 检查结果规模。 */
    public static void guard(BigInteger v) {
        if (v.bitLength() > MAX_BITS) {
            throw CalcException.tooLarge();
        }
    }

    /** 检查约分前的操作数规模。 */
    public static void guardGcd(BigInteger a, BigInteger b) {
        if (a.bitLength() > MAX_GCD_BITS || b.bitLength() > MAX_GCD_BITS) {
            throw CalcException.tooLarge();
        }
    }

    public static boolean tooLargeToGcd(BigInteger a, BigInteger b) {
        return a.bitLength() > MAX_GCD_BITS || b.bitLength() > MAX_GCD_BITS;
    }
}
