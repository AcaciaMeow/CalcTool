// SPDX-License-Identifier: MPL-2.0

package ca.calctool.text;

import ca.calctool.command.Commands;
import ca.calctool.config.Config;
import ca.calctool.math.Engine;
import ca.calctool.math.Env;
import ca.calctool.math.UserFunctions;

import java.util.ArrayList;
import java.util.List;

/** {@link ChatHelper} / {@link Shortcuts} / {@link TabController} 的单测（不依赖 Minecraft）。 */
public final class TextTests {

    private static int passed;
    private static final List<String> failures = new ArrayList<String>();

    public static void main(String[] args) {
        ca.calctool.Lang.useBundled("zh_cn");
        sections();
        shortcutTokens();
        tabCycle();
        appendMode();
        shortcutRender();
        shortcutOutputNotIntercepted();
        ansRule();
        session();
        tabMessages();
        report();
    }

    private static void sections() {
        check("section 1+2*3", "1+2*3", ChatHelper.getSection("1+2*3", 5));
        check("section hello 1+2 world", "1+2", ChatHelper.getSection("hello 1+2 world", 9));
        check("section a + b", "a + b", ChatHelper.getSection("a + b", 5));
        check("section parens keep spaces", "(1 +  2)", ChatHelper.getSection("(1 +  2)", 6));
        check("section empty", "", ChatHelper.getSection("", 0));
        check("replace ok", "1+5", ChatHelper.replaceRange("1+2", 2, 3, "5"));
        check(
                "replace too long",
                null,
                ChatHelper.replaceRange(repeat('a', 250), 0, 5, repeat('b', 20)));
    }

    private static void shortcutTokens() {
        check("~~ valid", "2/0", token("~~"));
        check("~~~ valid", "3/0", token("~~~"));
        check("~~~~ invalid", "none", token("~~~~"));
        check("~~~~~ valid", "5/0", token("~~~~~"));
        check("~~~~~~ invalid", "none", token("~~~~~~"));
        check("~~2 valid", "2/2", token("~~2"));
        check("~~12 valid", "2/12", token("~~12"));
        check("~~13 invalid", "none", token("~~13"));
        check("~~x invalid", "none", token("~~x"));
        check("~~= invalid", "none", token("~~="));
        check("~~~~= invalid", "none", token("~~~~="));
        check("~~~= invalid", "none", token("~~~="));
        check("@@ valid", "@2/0", token("@@"));
        check("@@3 valid", "@2/3", token("@@3"));
        check("@@@ valid", "@3/0", token("@@@"));
        check("@@@@ invalid", "none", token("@@@@"));
        check("~~* valid", "2/0*", token("~~*"));
        check("~~8/ valid", "2/8/", token("~~8/"));
        check("~~~* valid", "3/0*", token("~~~*"));
        check("@2* valid", "@2/2*", token("@@2*"));
        check("fullwidth ～～", "2/0", token("\uff5e\uff5e"));
    }

    private static void tabCycle() {
        Fixture f = new Fixture();
        expectTab(f, "1+2", 3, "3", "decimal");
        expectTab(f, "3", 1, "1+2", "source");
        expectTab(f, "1+2", 3, "3", "decimal");

        Fixture g = new Fixture();
        expectTab(g, "1/3", 3, "0.333333333333…", "decimal");
        expectTab(g, "0.333333333333…", 15, "1/3", "fraction");
        expectTab(g, "1/3", 3, "0.333333333333…", "decimal");

        Fixture h = new Fixture();
        expectNull("plain number ignored", h, "123", 3);
        expectNull("unknown name ignored", h, "abc", 3);
        expectNull("invalid tildes ignored", h, "~~~~", 4);
        expectNull("shortcut= ignored", h, "~~=", 3);
    }

    private static void appendMode() {
        Fixture f = new Fixture();
        expectTab(f, "1+2=", 4, "1+2=3", "decimal");
        expectTab(f, "1+2=3", 5, "1+2=", "source");
        expectTab(f, "1+2=", 4, "1+2=3", "decimal");

        Fixture g = new Fixture();
        expectTab(g, "1/3=", 4, "1/3=0.333333333333…", "decimal");
        expectTab(g, "1/3=0.333333333333…", 19, "1/3=1/3", "fraction");
        expectTab(g, "1/3=1/3", 7, "1/3=", "source");
    }

    private static void shortcutRender() {
        Fixture f = new Fixture();
        f.world = new FakeWorld(100.567, 64.2, -100.567, 90.5, 30.7, null);
        expectTab(f, "~~", 2, "100 -101", "shortcut");
        expectTab(f, "~~~2", 4, "100.56 64.2 -100.57", "shortcut");
        expectTab(f, "~~~~~", 5, "100 64 -101 90 30", "shortcut");
        expectNull("shortcut miss", f, "@@", 2);

        FakeWorld block = new FakeWorld(0, 0, 0, 0, 0, new Shortcuts.Hit(false, 10, 64, -5));
        Fixture g = new Fixture();
        g.world = block;
        expectTab(g, "@@", 2, "10 -5", "shortcut");
        expectTab(g, "@@2", 3, "10.50 -4.50", "shortcut");
        expectTab(g, "@@@", 3, "10 64 -5", "shortcut");

        FakeWorld entity = new FakeWorld(0, 0, 0, 0, 0, new Shortcuts.Hit(true, 10.5, 64.9, -5.5));
        Fixture h = new Fixture();
        h.world = entity;
        expectTab(h, "@@", 2, "10 -6", "shortcut");
        expectTab(h, "@@2", 3, "10.5 -5.5", "shortcut");
        expectTab(h, "@@@", 3, "10 64 -6", "shortcut");
        expectTab(h, "@@@2", 4, "10.5 64.9 -5.5", "shortcut");

        FakeWorld scaled = new FakeWorld(100.567, 64.2, -100.567, 90.5, 30.7, null);
        Fixture k = new Fixture();
        k.world = scaled;
        expectTab(k, "~~*", 3, "804 -805", "shortcut");
        expectTab(k, "~~/", 3, "12 -13", "shortcut");
        expectTab(k, "~~~2*", 5, "804.53 64.2 -804.54", "shortcut");
    }

    private static void shortcutOutputNotIntercepted() {
        Fixture f = new Fixture();
        f.world = new FakeWorld(100.567, 64.2, -100.567, 90.5, 30.7, null);
        TabController.Outcome out = f.tab.press("~~", 2, f.world);
        check("shortcut output", "100 -101", out == null ? "null" : out.inserted);

        // 替换出来的文本原样不动时，再按 Tab 一律不拦截
        expectNull("shortcut output untouched", f, "100 -101", 8);
        expectNull("shortcut output untouched mid", f, "100 -101", 3);

        // 用户动了文本，Tab 恢复
        expectTab(f, "1+2", 3, "3", "decimal");
    }

    private static void ansRule() {
        Fixture f = new Fixture();
        f.tab.press("1+2", 3, f.world);
        check("ans written", "3", f.engine.evaluate("ans").decimal);
        // 循环回原式，ans 保持不变
        f.tab.press("3", 1, f.world);
        check("ans kept on source", "3", f.engine.evaluate("ans").decimal);
    }

    private static void session() {
        java.nio.file.Path dir = null;
        try {
            dir = java.nio.file.Files.createTempDirectory("calctool-session");
            java.nio.file.Path cfg = dir.resolve(Config.BASE_FILE);
            Env env = new Env();
            UserFunctions functions = new UserFunctions();
            Config config = Config.load(cfg, functions, ignored -> {});
            Commands.Context context =
                    new Commands.Context(env, config, functions, cfg, ignored -> {});
            java.util.List<String> sent = new java.util.ArrayList<String>();
            ChatSession chat =
                    new ChatSession(new Engine(env, Engine.AngleMode.DEG), context, sent::add);

            check("chat passthrough", "null", String.valueOf(chat.send("hello")));
            check("chat /c2 passthrough", "null", String.valueOf(chat.send("/c2")));

            Commands.Reply defined = chat.send("/c def tri(x) x*x");
            check("def handled", "true", String.valueOf(defined != null && defined.handled));
            Commands.Reply called = chat.send("/c tri 3");
            boolean nine = false;
            if (called != null) {
                for (String line : called.lines) {
                    nine |= line.contains("9");
                }
            }
            check("call prints 9", "true", String.valueOf(nine));

            Commands.Reply broadcast = chat.send("/c 1+2 @a");
            check("broadcast sent", "1+2 = 3", sent.isEmpty() ? "" : sent.get(0));
            check(
                    "broadcast no notice",
                    "false",
                    String.valueOf(
                            broadcast != null
                                    && String.join("", broadcast.lines).contains("已发到聊天")));
            chat.send("/c def noa(x) x @a");
            check("broadcast reject", "1", String.valueOf(sent.size()));

            sent.clear();
            chat.send("/c signal 10 27 @a");
            check("broadcast multiline", "2", String.valueOf(sent.size()));
            check(
                    "broadcast multiline last",
                    "true",
                    String.valueOf(!sent.isEmpty() && sent.get(sent.size() - 1).contains("~")));

            FakeWorld world = new FakeWorld(0, 0, 0, 0, 0, null);
            TabController.Outcome tabbed = chat.tab("1+2", 3, world);
            check("session tab", "3", tabbed == null ? "null" : tabbed.text);
            List<String> cyclePreview = chat.preview("3", 1, world);
            boolean hasLabels = false;
            for (String line : cyclePreview) {
                hasLabels |= line.contains("小数") && line.contains("\u25b6");
            }
            check("cycle preview marks current", "true", String.valueOf(hasLabels));

            chat.edited();
            List<String> preview = chat.preview("1+2", 3, world);
            check(
                    "session preview",
                    "true",
                    String.valueOf(
                            preview.size() == 3
                                    && preview.get(0).contains("3")
                                    && preview.get(1).contains("—")
                                    && preview.get(2).contains("▶ 原式")));
        } catch (java.io.IOException error) {
            fail("session: " + error);
        } finally {
            if (dir != null) {
                try {
                    java.nio.file.Files.deleteIfExists(dir.resolve(Config.BASE_FILE));
                    java.nio.file.Files.deleteIfExists(
                            Config.functionsPath(dir.resolve(Config.BASE_FILE)));
                    java.nio.file.Files.deleteIfExists(dir);
                } catch (java.io.IOException ignored) {
                    // 临时目录删不掉不影响结果
                }
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private static final class Fixture {
        final Env env = new Env();
        final Engine engine = new Engine(env, Engine.AngleMode.DEG);
        final TabController tab = new TabController(engine);
        Shortcuts.World world = new FakeWorld(100.567, 64.2, -100.567, 90.5, 30.7, null);
    }

    private static final class FakeWorld implements Shortcuts.World {
        private final double x;
        private final double y;
        private final double z;
        private final double yaw;
        private final double pitch;
        private final Shortcuts.Hit hit;

        FakeWorld(double x, double y, double z, double yaw, double pitch, Shortcuts.Hit hit) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.hit = hit;
        }

        public double x() {
            return x;
        }

        public double y() {
            return y;
        }

        public double z() {
            return z;
        }

        public double yaw() {
            return yaw;
        }

        public double pitch() {
            return pitch;
        }

        public Shortcuts.Hit raycast() {
            return hit;
        }
    }

    private static void tabMessages() {
        Fixture f = new Fixture();
        f.world = new FakeWorld(100.5, 64, -101.5, 0, 0, null);

        f.tab.press("123", 3, f.world);
        check("plain number silent", null, f.tab.lastMessage());

        f.tab.press("abc", 3, f.world);
        check("unknown message", "未知的名字：abc", f.tab.lastMessage());

        f.tab.press("sin", 3, f.world);
        check("sin usage", "sin(x)：正弦（角度模式见 angle_mode，实参含 π 时自动按弧度）", f.tab.lastMessage());

        f.tab.press("sin(1,2)", 8, f.world);
        check(
                "sin bad arity",
                "sin(x)：正弦（角度模式见 angle_mode，实参含 π 时自动按弧度）；实际给了 2 个",
                f.tab.lastMessage());

        f.tab.press("~~+1", 4, f.world);
        String misuse = f.tab.lastMessage();
        check("shortcut misuse", "true", String.valueOf(misuse != null && misuse.contains("单独用")));

        f.tab.press("@@", 2, f.world);
        check("shortcut miss", "准星没有指向方块或实体", f.tab.lastMessage());

        f.tab.press("1+2", 3, f.world);
        check("ok no message", null, f.tab.lastMessage());
    }

    private static void expectTab(
            Fixture f, String text, int cursor, String expected, String state) {
        TabController.Outcome out = f.tab.press(text, cursor, f.world);
        if (out == null) {
            fail("tab " + text + " → null, expected " + expected);
            return;
        }
        check("tab " + text, expected, out.text);
        check("tab state " + text, state, out.state);
        check("tab cursor " + text, String.valueOf(out.text.length()), String.valueOf(out.cursor));
    }

    private static void expectNull(String name, Fixture f, String text, int cursor) {
        TabController.Outcome out = f.tab.press(text, cursor, f.world);
        if (out == null) {
            passed++;
        } else {
            fail(name + ": expected no handling, got " + out.text);
        }
    }

    private static String token(String s) {
        java.util.Optional<Shortcuts.Token> t = Shortcuts.parse(s);
        if (!t.isPresent()) {
            return "none";
        }
        Shortcuts.Token v = t.get();
        String scale = v.scale == 0 ? "" : String.valueOf(v.scale);
        return (v.kind == '~' ? v.bars + "/" + v.digits : "@" + v.bars + "/" + v.digits) + scale;
    }

    private static void check(String name, String expected, String actual) {
        if (java.util.Objects.equals(expected, actual)) {
            passed++;
        } else {
            fail(name + ": expected [" + expected + "] but got [" + actual + "]");
        }
    }

    private static void fail(String message) {
        failures.add(message);
    }

    private static String repeat(char c, int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            sb.append(c);
        }
        return sb.toString();
    }

    private static void report() {
        for (String f : failures) {
            System.out.println("  FAIL " + f);
        }
        if (failures.isEmpty()) {
            System.out.println("通过 " + passed + " / " + passed);
        } else {
            System.out.println("失败 " + failures.size() + " / " + (passed + failures.size()));
            System.exit(1);
        }
    }
}
