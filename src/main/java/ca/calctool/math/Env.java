package ca.calctool.math;

import static ca.calctool.Lang.tr;

/**
 * 求值环境：{@code ans} 与（将来）用户变量。
 *
 * <p>P0 只有 {@code ans}。{@code /c def} 落地后这里会多出变量表和用户函数表。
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
