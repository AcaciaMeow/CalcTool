// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import static ca.calctool.Lang.tr;

/**
 * 保存当前会话的上一次计算结果 {@code ans}。
 *
 * <p>用户函数由 {@link UserFunctions} 单独管理。
 */
public final class Env {

    private Value ans;

    public boolean hasAns() {
        return ans != null;
    }

    public Value ans() {
        if (ans == null) {
            throw CalcException.badArgs(tr("error.no_answer"));
        }
        return ans;
    }

    public void setAns(Value value) {
        this.ans = value;
    }

    public void clearAns() {
        this.ans = null;
    }
}
