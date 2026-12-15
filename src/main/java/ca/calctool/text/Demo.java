package ca.calctool.text;

import ca.calctool.math.Engine;
import ca.calctool.math.Env;

/** 把方案里的 Tab 例子实际跑一遍，贴给人看。 */
public final class Demo {

    public static void main(String[] args) {
        Shortcuts.World world = new Shortcuts.World() {
            public double x() {
                return 100.567;
            }

            public double y() {
                return 64.2;
            }

            public double z() {
                return -100.567;
            }

            public double yaw() {
                return 90.5;
            }

            public double pitch() {
                return 30.7;
            }

            public Shortcuts.Hit raycast() {
                return null;
            }
        };

        cycle("1+2", world);
        cycle("1/3", world);
        cycle("1/3=", world);
        cycle("sin30=", world);
        cycle("~~", world);
        cycle("~~~2", world);
        cycle("~~~~~", world);
    }

    private static void cycle(String start, Shortcuts.World world) {
        Env env = new Env();
        Engine engine = new Engine(env, Engine.AngleMode.DEG);
        TabController tab = new TabController(engine);
        StringBuilder line = new StringBuilder();
        String text = start;
        line.append(pad(start, 10)).append(" → ");
        for (int i = 0; i < 4; i++) {
            TabController.Outcome out = tab.press(text, text.length(), world);
            if (out == null) {
                line.append("(不处理)");
                break;
            }
            line.append(pad(out.text, 24));
            text = out.text;
        }
        System.out.println(line.toString().trim());
    }

    private static String pad(String s, int width) {
        StringBuilder sb = new StringBuilder(s);
        while (sb.length() < width) {
            sb.append(' ');
        }
        return sb.toString();
    }
}
