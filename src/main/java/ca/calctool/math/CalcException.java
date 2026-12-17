// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import static ca.calctool.Lang.tr;

/**
 * 求值过程中所有"可预期失败"的统一异常。
 *
 * <p>约定：UI 层拿到后一律静默（Tab 无反应）；只有 TOO_LARGE / TOO_LONG 会在预览里显示原因。
 */
public class CalcException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public enum Kind {
        /** 词法/语法错误 */
        SYNTAX,
        /** 未知的名字 */
        UNKNOWN_NAME,
        /** 名字是函数但用法不是调用 */
        NOT_A_CALL,
        /** 函数需要参数 */
        NEEDS_ARGS,
        /** 参数个数/类型不对 */
        BAD_ARGS,
        /** 除以零 */
        DIV_ZERO,
        /** 定义域外（负数开方、log 非正、tan90 等） */
        DOMAIN,
        /** 位数或时间超限 */
        TOO_LARGE,
        /** 结果太长无法插入 */
        TOO_LONG,
        /** ans 尚未赋值 */
        UNSET,
        /** 不是错误：用户只敲了函数名/配置名，返回用法说明 */
        HELP
    }

    private final Kind kind;

    public CalcException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    public static CalcException syntax(String msg) {
        return new CalcException(Kind.SYNTAX, msg);
    }

    public static CalcException unknown(String name) {
        return new CalcException(Kind.UNKNOWN_NAME, tr("error.unknown", name));
    }

    public static CalcException notACall(String name) {
        return new CalcException(Kind.NOT_A_CALL, tr("error.args", name));
    }

    public static CalcException needsArgs(String name) {
        return new CalcException(Kind.NEEDS_ARGS, tr("error.args", name));
    }

    public static CalcException badArgs(String msg) {
        return new CalcException(Kind.BAD_ARGS, msg);
    }

    public static CalcException divZero() {
        return new CalcException(Kind.DIV_ZERO, tr("error.division_zero"));
    }

    public static CalcException domain(String msg) {
        return new CalcException(Kind.DOMAIN, msg);
    }

    public static CalcException tooLarge() {
        return new CalcException(Kind.TOO_LARGE, tr("error.too_large"));
    }

    public static CalcException unset() {
        return new CalcException(Kind.UNSET, tr("error.unset"));
    }

    /** 用法说明（不是失败）：UI 层用普通颜色显示，不当作错误。 */
    public static CalcException help(String msg) {
        return new CalcException(Kind.HELP, msg);
    }
}
