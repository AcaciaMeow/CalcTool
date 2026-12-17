// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import static ca.calctool.Lang.tr;

import java.math.BigInteger;

/**
 * 物品数量的"整理"显示：大箱盒 / 盒 / 组 / 个、行、叠。
 *
 * <ul>
 *   <li>大箱盒 = 54 盒 = 54×27 组</li>
 *   <li>盒 = 27 组；组 = {@code max_stack_size} 个</li>
 *   <li>行 = 9 组（箱子的一行 9 格）</li>
 *   <li>叠 = 64 组（旧版本过量堆叠，用于 /c signal 超过 15 的情况）</li>
 * </ul>
 *
 * <p>统一规则：不显示为 0 的项；全 0 时回退到最小单位。
 */
public final class InventoryText {

    /** 常见堆叠 64。 */
    public static final int DEFAULT_STACK = 64;

    /** 原版 max_stack_size 的取值范围：大于 0、小于 100。 */
    public static final int MAX_STACK = 99;

    private InventoryText() {}

    /** {@code item(i,m)}：xx大箱盒xx盒xx组xx个。 */
    public static String item(BigInteger n, int m) {
        return join(n, m, new String[] {"chest", "box", "stack", "item"}, "item");
    }

    /** {@code stack(i,m)}：xx大箱盒xx盒xx组（丢掉不满一组的）。 */
    public static String stack(BigInteger n, int m) {
        return join(n, m, new String[] {"chest", "box", "stack"}, "stack");
    }

    /** {@code signalchest(i,m)}：xx行xx组xx个（箱子布局）。 */
    public static String signalChest(BigInteger n, int m) {
        return joinUnits(
                n, new long[] {9L * m, m, 1L}, new String[] {"row", "stack", "item"}, "item");
    }

    /** {@code signaloverflow(i,m)}：xx叠xx组xx个（旧版本过量堆叠）。 */
    public static String signalOverflow(BigInteger n, int m) {
        return joinUnits(
                n, new long[] {64L * m, m, 1L}, new String[] {"bundle", "stack", "item"}, "item");
    }

    // ------------------------------------------------------------ 内部

    private static String join(BigInteger n, int m, String[] units, String fallback) {
        long chestBox = 1458L * m;
        long box = 27L * m;
        long[] sizes =
                units.length == 4
                        ? new long[] {chestBox, box, m, 1L}
                        : new long[] {chestBox, box, m};
        return joinUnits(n, sizes, units, fallback);
    }

    private static String joinUnits(BigInteger n, long[] sizes, String[] units, String fallback) {
        BigInteger rest = n;
        String out = "";
        for (int i = 0; i < sizes.length; i++) {
            BigInteger size = BigInteger.valueOf(sizes[i]);
            BigInteger q = rest.divide(size);
            rest = rest.mod(size);
            if (q.signum() == 0) {
                continue;
            }
            String part = unit(units[i], q);
            out = out.isEmpty() ? part : tr("unit.join", out, part);
        }
        if (out.length() == 0) {
            return unit(fallback, BigInteger.ZERO);
        }
        return out;
    }

    static String unit(String name, BigInteger value) {
        return tr("unit." + name + (BigInteger.ONE.equals(value) ? ".one" : ".many"), value);
    }
}
