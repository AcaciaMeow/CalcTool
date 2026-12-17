// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import static ca.calctool.Lang.tr;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * {@code /c factor} 的整数内核。
 *
 * <p>与数值体系完全独立：输入是一个精确整数，不算 Tab、不进 {@code ans}、不参与预览。
 * 自己的时间预算是 1 秒，超过就报"算不动"。
 */
public final class NumberTheory {

    /** 支持范围上限 Long.MAX（2^63−1）。 */
    public static final BigInteger MAX = BigInteger.valueOf(Long.MAX_VALUE);

    private static final long BUDGET_NANOS = 1000L * 1000L * 1000L;

    /** 前 12 个质数；对 {@code n < 3.3e24} 的 Miller–Rabin 是确定性的。 */
    private static final int[] BASES = {2, 3, 5, 7, 11, 13, 17, 19, 23, 29, 31, 37};

    private static final BigInteger TWO = BigInteger.valueOf(2);

    private NumberTheory() {}

    public static long deadline() {
        return System.nanoTime() + BUDGET_NANOS;
    }

    // ------------------------------------------------------------ 对外

    /**
     * {@code {"§e360 = §f2^3 * 3^2 * 5", "2^3 * 3^2 * 5"}}；质数时第二项就是数字本身。
     * 第二项是给"点击复制"用的纯表达式（不含颜色码）。
     */
    public static String[] factorLine(BigInteger n, long deadline) {
        if (n.compareTo(TWO) < 0) {
            return new String[] {tr("factor.small", n), n.toString()};
        }
        List<BigInteger> factors = factor(n, deadline);
        if (factors.size() == 1) {
            return new String[] {tr("factor.prime", n), n.toString()};
        }
        String expr = join(factors);
        return new String[] {"§e" + n + " = §f" + expr, expr};
    }

    // ------------------------------------------------------------ 分解

    public static List<BigInteger> factor(BigInteger n, long deadline) {
        List<BigInteger> out = new ArrayList<BigInteger>();
        factorInto(n, out, deadline);
        Collections.sort(out);
        return out;
    }

    private static void factorInto(BigInteger n, List<BigInteger> out, long deadline) {
        if (n.equals(BigInteger.ONE)) {
            return;
        }
        check(deadline);
        if (isPrime(n)) {
            out.add(n);
            return;
        }
        // 先试小因子，绝大多数数字在这里就分解完了
        for (int p : new int[] {2, 3, 5, 7, 11, 13, 17, 19, 23, 29, 31, 37}) {
            BigInteger bp = BigInteger.valueOf(p);
            while (n.mod(bp).signum() == 0) {
                out.add(bp);
                n = n.divide(bp);
            }
        }
        if (n.equals(BigInteger.ONE)) {
            return;
        }
        if (isPrime(n)) {
            out.add(n);
            return;
        }
        BigInteger d = pollard(n, deadline);
        factorInto(d, out, deadline);
        factorInto(n.divide(d), out, deadline);
    }

    /** 12 个基的 Miller–Rabin，对 64 位整数确定正确（确定界约 3.3×10^24）。 */
    public static boolean isPrime(BigInteger n) {
        if (n.compareTo(TWO) < 0) {
            return false;
        }
        for (int p : BASES) {
            if (n.equals(BigInteger.valueOf(p))) {
                return true;
            }
            if (n.mod(BigInteger.valueOf(p)).signum() == 0) {
                return false;
            }
        }
        BigInteger d = n.subtract(BigInteger.ONE);
        int s = 0;
        while (!d.testBit(0)) {
            d = d.shiftRight(1);
            s++;
        }
        for (int base : BASES) {
            BigInteger a = BigInteger.valueOf(base).mod(n);
            if (a.signum() == 0) {
                continue;
            }
            BigInteger x = a.modPow(d, n);
            if (x.equals(BigInteger.ONE) || x.equals(n.subtract(BigInteger.ONE))) {
                continue;
            }
            boolean composite = true;
            for (int i = 1; i < s; i++) {
                x = x.multiply(x).mod(n);
                if (x.equals(n.subtract(BigInteger.ONE))) {
                    composite = false;
                    break;
                }
            }
            if (composite) {
                return false;
            }
        }
        return true;
    }

    /** Pollard–Brent，固定种子保证同样的数得到同样的输出。 */
    private static BigInteger pollard(BigInteger n, long deadline) {
        if (n.mod(TWO).signum() == 0) {
            return TWO;
        }
        Random random = new Random(0x5EEDL);
        while (true) {
            check(deadline);
            BigInteger c = new BigInteger(n.bitLength(), random).mod(n);
            check(deadline);
            BigInteger y = new BigInteger(n.bitLength(), random).mod(n);
            int r = 1;
            BigInteger g = BigInteger.ONE;
            while (g.equals(BigInteger.ONE)) {
                BigInteger x = y;
                for (int i = 0; i < r; i++) {
                    y = f(y, c, n);
                }
                int k = 0;
                BigInteger q = BigInteger.ONE;
                while (k < r && g.equals(BigInteger.ONE)) {
                    int lim = Math.min(128, r - k);
                    for (int i = 0; i < lim; i++) {
                        y = f(y, c, n);
                        q = q.multiply(x.subtract(y).abs()).mod(n);
                    }
                    g = q.gcd(n);
                    k += lim;
                }
                r <<= 1;
                if (r > (1 << 22)) {
                    break;
                }
            }
            if (!g.equals(BigInteger.ONE) && !g.equals(n)) {
                return g;
            }
        }
    }

    private static BigInteger f(BigInteger y, BigInteger c, BigInteger n) {
        return y.multiply(y).add(c).mod(n);
    }

    private static void check(long deadline) {
        if (System.nanoTime() > deadline) {
            throw CalcException.badArgs(tr("factor.timeout"));
        }
    }

    // ------------------------------------------------------------ 输出

    private static String join(List<BigInteger> sorted) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < sorted.size()) {
            BigInteger p = sorted.get(i);
            int count = 0;
            while (i < sorted.size() && sorted.get(i).equals(p)) {
                i++;
                count++;
            }
            if (sb.length() > 0) {
                sb.append(" * ");
            }
            sb.append(p);
            if (count > 1) {
                sb.append('^').append(count);
            }
        }
        return sb.toString();
    }
}
