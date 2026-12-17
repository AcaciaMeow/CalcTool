// SPDX-License-Identifier: MPL-2.0

package ca.calctool.text;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/**
 * MC 快捷：
 *
 * <ul>
 *   <li>{@code ~~} 玩家 x/z，{@code ~~~} 玩家 x/y/z，{@code ~~~~~} 玩家 x/y/z + 水平角/俯仰角</li>
 *   <li>{@code @@} 准星目标的 x/z，{@@@} 准星目标的 x/y/z</li>
 *   <li>末尾可跟小数位数（floor 到该位）与 {@code *}（xz ×8）/ {@code /}（xz ÷8），模拟主世界↔地狱换算</li>
 * </ul>
 *
 * <p>纯逻辑：坐标与命中数据通过 {@link World} 注入，Minecraft 侧只负责实现这个接口。
 */
public final class Shortcuts {

    /** 快捷能拿到的世界数据。 */
    public interface World {
        default Object sessionIdentity() {
            return this;
        }

        default String dimensionId() {
            return null;
        }

        default boolean legacyEndScale() {
            return false;
        }

        default boolean crossDimensionTp() {
            return true;
        }

        double x();

        double y();

        double z();

        /** 水平朝向，−180–180，单位度。 */
        double yaw();

        /** 俯仰角，−90–90，单位度。 */
        double pitch();

        /** 准星命中；{@code null} 表示没打到任何东西。 */
        Hit raycast();
    }

    /** 一次准星命中。 */
    public static final class Hit {
        /** true = 命中实体，false = 命中方块。 */
        public final boolean entity;

        /** 方块命中时是方块坐标；实体命中时是实体位置（最后统一 floor）。 */
        public final double x;

        public final double y;
        public final double z;

        public Hit(boolean entity, double x, double y, double z) {
            this.entity = entity;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    /** Apply the block-centre offset before converting dimensions. */
    public static BigDecimal[] position(Hit hit, int digits) {
        BigDecimal offset = hit.entity || digits == 0 ? BigDecimal.ZERO : BigDecimal.valueOf(0.5);
        return new BigDecimal[] {
            BigDecimal.valueOf(hit.x).add(offset),
            BigDecimal.valueOf(hit.y),
            BigDecimal.valueOf(hit.z).add(offset)
        };
    }

    public static String coordinates(
            BigDecimal[] xyz, int digits, int power, boolean omitY, boolean fixed) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            if (omitY && i == 1) continue;
            BigDecimal n = xyz[i];
            if (i != 1 && power != 0)
                n = power > 0 ? n.multiply(BigDecimal.valueOf(8)) : n.divide(BigDecimal.valueOf(8));
            n = n.setScale(digits, RoundingMode.FLOOR);
            if (text.length() > 0) text.append(' ');
            text.append((fixed ? n : n.stripTrailingZeros()).toPlainString());
        }
        return text.toString();
    }

    /** 解析出来的快捷。 */
    public static final class Token {
        /** '~' 或 '@'。 */
        public final char kind;

        /** 波浪线/at 个数。 */
        public final int bars;

        /** 小数位数，0–12。 */
        public final int digits;

        /** 末尾换算：{@code 0} 无、{@code '*'} ×8、{@code '/'} ÷8。 */
        public final char scale;

        Token(char kind, int bars, int digits, char scale) {
            this.kind = kind;
            this.bars = bars;
            this.digits = digits;
            this.scale = scale;
        }

        public boolean hasScale() {
            return scale != 0;
        }
    }

    private Shortcuts() {}

    /**
     * 片段是否是合法快捷。
     *
     * <p>语法：{@code 波浪线/at 若干 + 数字位数? + (* 或 /)?}，别的一律返回空
     * （例如 {@code 快捷=} 已废弃，任何多余字符都不认）。
     */
    public static Optional<Token> parse(String raw) {
        String s = normalize(raw);
        if (s.isEmpty()) {
            return Optional.empty();
        }
        char first = s.charAt(0);
        if (first != '~' && first != '@') {
            return Optional.empty();
        }
        int bars = 0;
        while (bars < s.length() && s.charAt(bars) == first) {
            bars++;
        }
        String rest = s.substring(bars);
        int digits = 0;
        char scale = 0;
        int i = 0;
        int digitStart = i;
        while (i < rest.length() && rest.charAt(i) >= '0' && rest.charAt(i) <= '9') {
            i++;
        }
        if (i > digitStart) {
            if (i - digitStart > 2) {
                return Optional.empty();
            }
            digits = Integer.parseInt(rest.substring(digitStart, i));
            if (digits > 12) {
                return Optional.empty();
            }
        }
        if (i < rest.length()) {
            char c = rest.charAt(i);
            if (c != '*' && c != '/') {
                return Optional.empty();
            }
            scale = c;
            i++;
        }
        if (i != rest.length()) {
            return Optional.empty();
        }
        if (first == '~') {
            if (bars != 2 && bars != 3 && bars != 5) {
                return Optional.empty();
            }
        } else if (bars != 2 && bars != 3) {
            return Optional.empty();
        }
        return Optional.of(new Token(first, bars, digits, scale));
    }

    /**
     * 把快捷渲染成要插入的文本；未命中准星时返回空（Tab 不反应）。
     */
    public static Optional<String> render(Token token, World world) {
        if (token.kind == '~') {
            return Optional.of(renderPlayer(token, world));
        }
        Hit hit = world.raycast();
        if (hit == null) {
            return Optional.empty();
        }
        if (!Double.isFinite(hit.x) || !Double.isFinite(hit.y) || !Double.isFinite(hit.z))
            return Optional.empty();
        int power = token.scale == '*' ? 1 : token.scale == '/' ? -1 : 0;
        return Optional.of(
                coordinates(
                        position(hit, token.digits),
                        token.digits,
                        power,
                        token.bars == 2,
                        !hit.entity));
    }

    private static String renderPlayer(Token token, World world) {
        double[] values;
        if (token.bars == 2) {
            values = new double[] {world.x(), world.z()};
        } else if (token.bars == 3) {
            values = new double[] {world.x(), world.y(), world.z()};
        } else {
            values = new double[] {world.x(), world.y(), world.z(), world.yaw(), world.pitch()};
        }
        return numbers(applyScale(token, values), token.digits);
    }

    /** {@code *} / {@code /} 只作用在 x、z；z 在 [x,z] 里是第 2 个，在 [x,y,z,…] 里是第 3 个。 */
    private static double[] applyScale(Token token, double[] values) {
        if (!token.hasScale() || values.length < 2) {
            return values;
        }
        int zIndex = values.length == 2 ? 1 : 2;
        double[] copy = values.clone();
        if (token.scale == '*') {
            copy[0] *= 8;
            copy[zIndex] *= 8;
        } else {
            copy[0] /= 8;
            copy[zIndex] /= 8;
        }
        return copy;
    }

    /** floor 到 {@code digits} 位小数后用空格连接。 */
    public static String numbers(double[] values, int digits) {
        StringBuilder sb = new StringBuilder(values.length * 8);
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(format(values[i], digits));
        }
        return sb.toString();
    }

    /** 单个数字 floor 到 {@code digits} 位小数；0 位时输出整数。 */
    public static String format(double value, int digits) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return "0";
        }
        BigDecimal v = new BigDecimal(Double.toString(value)).setScale(digits, RoundingMode.FLOOR);
        if (digits == 0) {
            return v.toBigInteger().toString();
        }
        return v.stripTrailingZeros().toPlainString();
    }

    /** 全角符号归一化。 */
    public static String normalize(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\uff10' && c <= '\uff19') {
                sb.append((char) ('0' + (c - '\uff10')));
            } else if (c == '\uff5e') {
                sb.append('~');
            } else if (c == '\uff20') {
                sb.append('@');
            } else if (c == '\uff1d') {
                sb.append('=');
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
