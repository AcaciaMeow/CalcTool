// SPDX-License-Identifier: MPL-2.0

package ca.calctool.math;

import ca.calctool.Lang;

/** Exercise the same diagnostic that players can run, including repeated calls. */
public final class MathTests {
    public static void main(String[] args) {
        Lang.useBundled("zh_cn");
        String expected = Lang.tr("test.passed", 101, 101);
        for (int i = 0; i < 2; i++) {
            String report = Testcases.runAll();
            if (!expected.equals(report)) throw new AssertionError(report);
        }
        System.out.println(expected);
    }
}
