// SPDX-License-Identifier: MPL-2.0

import ca.calctool.command.HelpBook;
import ca.calctool.config.Config;
import ca.calctool.math.*;
import ca.calctool.platform.ChatBridge;
import ca.calctool.text.ChatHelper;
import ca.calctool.text.Shortcuts;

import java.nio.file.*;
import java.util.*;

public class Regression implements ChatBridge.Client, ChatBridge.Canvas {
    static int count;

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        count++;
    }

    String drawn = "", sent = "";
    List<String> replies = new ArrayList<>();

    public void line(String value, List<String> copies) {
        replies.add(value);
    }

    public void sendCommand(String command) {
        throw new AssertionError("Unexpected command " + command);
    }

    public void send(String value) {
        sent += value;
    }

    public void hint(String value) {}

    public double x() {
        return 1;
    }

    public double y() {
        return 2;
    }

    public double z() {
        return 3;
    }

    public double pitch() {
        return 0;
    }

    public double yaw() {
        return 0;
    }

    public Shortcuts.Hit raycast() {
        return null;
    }

    public int width(String line) {
        return line.length() * 6;
    }

    public void draw(String line, int x, int y) {
        drawn += line;
    }

    public void fill(int x, int y, int r, int b, int color) {
        check(color >>> 24 != 0, "background alpha");
    }

    private void testSpaces(ChatBridge bridge) {
        for (String s :
                new String[] {
                    "/a ",
                    "/c ",
                    "/abcdef ",
                    "/give @p  ",
                    "/calctool ",
                    "hello ",
                    "中文  ",
                    "1+2 ",
                    "   "
                }) {
            for (int i = 0; i <= s.length(); i++) {
                int start = ChatHelper.getSmartStartOfSection(s, i);
                int end = ChatHelper.getEndOfSection(s, i);
                if (start < 0 || start > i || i > end || end > s.length())
                    throw new AssertionError(s + " @" + i);
            }
            check(ChatHelper.getSection(s, s.length()).isEmpty(), "trailing whitespace: " + s);
        }
        for (char c = 'a'; c <= 'z'; c++) {
            String command = "/" + c + " ";
            if (bridge.local(command)) continue;
            for (boolean busy : new boolean[] {false, true})
                bridge.paint(
                        this,
                        command,
                        command.length(),
                        i -> {
                            throw new AssertionError("foreign anchor");
                        },
                        80,
                        320,
                        busy);
        }
        check(drawn.isEmpty(), "nonlocal commands");
        bridge.paint(this, "/c ", 3, i -> 12, 80, 320, false);
        check(drawn.contains("def"), "local command list");
        drawn = "";
        bridge.close();
    }

    private void testRows(ChatBridge b) throws InterruptedException {
        String expr = "1/3+1/6";
        for (int i = 0; i < 100 && drawn.isEmpty(); i++) {
            b.paint(this, expr, expr.length(), ix -> 12, 80, 320, false);
            Thread.sleep(10);
        }
        check(drawn.equals("§7  小数 §f0.5§7  分数 §f1/2§e▶ 原式 §f" + expr), "before Tab " + drawn);
        String text = expr;
        for (String label : new String[] {"小数", "分数", "原式"}) {
            text = b.tab(text, text.length(), false, false);
            drawn = "";
            b.paint(this, text, b.cursor(), ix -> 12, 80, 320, false);
            check(
                    drawn.contains("▶ " + label)
                            && drawn.contains("小数 §f0.5")
                            && drawn.contains("分数 §f1/2")
                            && drawn.endsWith("原式 §f" + expr),
                    "after Tab " + drawn);
        }
        text = b.tab("hi 1/3=", 7, false, false);
        drawn = "";
        b.paint(
                this,
                text,
                b.cursor(),
                ix -> {
                    if (ix != 3) throw new AssertionError("anchor " + ix);
                    return 12;
                },
                80,
                320,
                false);
        check(drawn.endsWith("原式 §f1/3=") && drawn.contains("分数 §f1/3"), "append " + drawn);
        drawn = "";
        b.close();
    }

    private void key(ChatBridge b, String input, String expected) {
        int pos = input.indexOf('|');
        String s = input.replace("|", "");
        b.close();
        String actual = b.tab(s, pos < 0 ? s.length() : pos, true, true);
        check(Objects.equals(expected, actual), input + " -> " + actual + " expected " + expected);
    }

    private void commandTests(ChatBridge b) throws Exception {
        String first = "/c  1 / 3 + 1 / 6  @a";
        String s = first;
        int cursor = first.indexOf("3");
        for (String expected : new String[] {"/c  0.5  @a", "/c  1/2  @a", first}) {
            s = b.tab(s, cursor, true, true);
            check(expected.equals(s), "cycle " + s);
            cursor = b.cursor();
            check(s.substring(cursor).equals("  @a"), "suffix " + cursor);
        }
        check(b.tab(s, cursor, false, true) == null, "no command math on Tab");
        for (String arg :
                new String[] {
                    "-100",
                    "64",
                    "-200",
                    "~",
                    "~1",
                    "^2",
                    "^1+2",
                    "@a",
                    "@p",
                    "@e[distance=1..5,limit=1+2]",
                    "minecraft:stone",
                    "minecraft:1+2",
                    "Steve",
                    "pi",
                    "--",
                    "1+2=",
                    "'1+2'",
                    "\"1+2\"",
                    "{a: 1+2, b: 3+4}",
                    "[1+2]",
                    "1..5",
                    "1e-6",
                    "((1+2)",
                    "1/0",
                    "~~~1234567890123456789",
                    "@@99999999999999",
                    "-0.25"
                }) {
            String full = "/example " + arg + " tail";
            for (int i = 0; i <= full.length(); i++) {
                if (b.tab(full, i, true, true) != null)
                    throw new AssertionError("took over " + full + " at " + i);
            }
            check(true, "pass " + arg);
        }
        key(b, "/tp @s -100 64 -200", null);
        key(b, "/tp @s -100| 64 -200", null);
        key(b, "/tp @s (128 + |64)*8 64 -200", "/tp @s 1536 64 -200");
        key(b, "/tp @s ~~~", "/tp @s 1 2 3");
        key(b, "/give @s minecraft:stone 64*27", "/give @s minecraft:stone 1728");
        key(b, "//expand 6|4*3 up", "//expand 192 up");
        key(b, "/say @e[name=\"foo bar\"] 3+4", "/say @e[name=\"foo bar\"] 7");
        key(b, "/say \"a \\\" b\" 2*5", "/say \"a \\\" b\" 10");
        key(b, "/say 1/3", "/say 0.333333333333");
        key(b, "/say 1/10000000", "/say 0.0000001");
        key(b, "/say 10^500", null);
        key(b, "/calctool sqrt ( 9 ) + 1", "/calctool 4");
        key(b, "/c max 2 3", "/c 3");
        key(b, "/c 1 2", null);
        key(b, "/c config decimal_digits 1+2", null);
        key(b, "/c def named(x) 1+2", null);
        key(b, "/c 1+2 @a", null);
        key(b, "/c 1+2|@a", "/c 3@a");
        check("/c ".equals(b.tab("/c", 2, false, true)) && b.cursor() == 3, "root space");
        check("/c def".equals(b.tab("/c ", 3, false, true)), "root candidates");
        check(
                "/calctool ".equals(b.tab("/calctool", 9, false, true)) && b.cursor() == 10,
                "long root space");
        check(b.tab("/c", 1, false, true) == null, "cursor inside command");
        check(b.tab("/clear", 6, false, false) == null, "no takeover of vanilla prefix");
        check(b.tab("/c sqr", 6, false, true).equals("/c sqrt"), "local Tab");
        check(b.tab("/c sqrt", 6, false, true).equals("/c sqrt"), "middle of name");
        b.close();
        for (String expr : new String[] {"1 + 2", "sqrt ( 9 )", "( 4 + 2 ) / 2"}) {
            String full = "hi " + expr + " end";
            for (int i = 3; i <= 3 + expr.length(); i++)
                check("hi 3 end".equals(b.tab(full, i, false, false)), full + " at " + i);
        }
        replies.clear();
        b.submit("/c sqrt ( 9 ) + 1");
        check(replies.contains("§e= §f4"), "spaced Enter " + replies);
        b.submit("/c def amount ( 1 + 2 )");
        key(b, "/c amount + 7", "/c 10");
        b.submit("/c def hypotest(a, b) sqrt ( a^2 + b^2 )");
        key(b, "/c hypotest 3 4", "/c 5");
        key(b, "/c hypotest ( 3 , 4 )", "/c 5");
        key(b, "/c hypotest(3, 4) + 1", "/c 6");
        b.submit("/calctool config short_command false");
        check(!b.hideSuggestions("/c 1+2", 6), "alias color");
        check(b.tab("/c", 2, false, true) == null, "disabled alias remains vanilla");
        key(b, "/c 1 + 2", null);
        key(b, "/calctool 1 + 2", "/calctool 3");
        b.submit("/calctool config short_command true");
        String cmd = "/tp @s 4*8 70 -1";
        int pos = cmd.indexOf('*');
        drawn = "";
        for (int i = 0; i < 100 && drawn.isEmpty(); i++) {
            b.paint(
                    this,
                    cmd,
                    pos,
                    ix -> {
                        if (ix != 7) throw new AssertionError("anchor " + ix);
                        return 10;
                    },
                    80,
                    320,
                    false);
            Thread.sleep(10);
        }
        check(drawn.contains("小数 §f32") && drawn.endsWith("原式 §f4*8"), "foreign preview " + drawn);
        drawn = "";
        b.paint(this, cmd, pos, i -> 10, 80, 320, true);
        check(drawn.isEmpty(), "vanilla first");
        String after = b.tab(cmd, pos, true, true);
        b.paint(this, after, b.cursor(), i -> 10, 80, 320, true);
        check(drawn.contains("▶ 小数"), "active math with vanilla");
        drawn = "";
        b.close();
    }

    private void massLoad() throws Exception {
        Path dir = Files.createTempDirectory("bulk");
        Path file = dir.resolve(Config.FUNCTIONS_FILE);
        StringBuilder data =
                new StringBuilder("\uFEFF/calctool def starter ( 5 + 1 )\n# keep me\nbad(\n");
        for (int i = 0; i < 10000; i++)
            data.append("bulk").append(i).append("(x) x + ").append(i).append('\n');
        data.append("bulk9999(x, y) x + y\n");
        byte[] bytes = data.toString().getBytes("UTF-8");
        Files.write(file, bytes);
        ChatBridge b = new ChatBridge(this, dir);
        key(b, "/c starter + 4", "/c 10");
        key(b, "/c bulk9999(1)", "/c 10000");
        key(b, "/c bulk9999 2 3", "/c 5");
        b.submit("/c config angle_mode rad");
        check(Arrays.equals(bytes, Files.readAllBytes(file)), "preserve edited file");
        replies.clear();
        b.submit("/c listcustom 501");
        check(
                replies.size() == 3
                        && replies.get(0).contains("10002")
                        && replies.get(2).contains("bulk9999"),
                "last page " + replies);
        check(
                "/c bulk9990".equals(b.tab("/c bulk999", 10, false, true)),
                "numbered name completion");
        b.submit("/c def bulk9999(x) x * 2");
        b.submit("/c reload");
        key(b, "/c bulk9999 6", "/c 12");
        b.submit("/c del bulk9999");
        b.submit("/c reload");
        key(b, "/c bulk9999(1)", null);
        key(b, "/c bulk9998(2)", "/c 10000");
        String saved = new String(Files.readAllBytes(file), "UTF-8");
        check(
                saved.startsWith("\uFEFF/calctool def starter ( 5 + 1 )\n# keep me\nbad(\n")
                        && saved.contains("bulk9998(x) x + 9998")
                        && !saved.contains("bulk9999"),
                "hand edits after def/del");
        UserFunctions f = new UserFunctions();
        f.define("unit", new String[0], "1");
        UserFunctions old = f.snapshot();
        f.define("unit", new String[0], "2");
        check(
                f.size() == 1 && old != f.snapshot() && old.get("unit", 0).body.equals("1"),
                "immutable preview");
        check(f.snapshot() == f.snapshot(), "reuse");
        f.delete("unit");
        check(f.snapshot().size() == 0, "invalidate");
    }

    private void randomEdits(ChatBridge b) {
        Random rng = new Random(20261213L);
        String alphabet = " xyz_0123456789.π+*-/%^!(),=~@[]{}\'\"\\\t　中文";
        String[] prefixes = {
            "/", "/c ", "/test ", "//expand ", "/calctool ", "/give @s ", "", "hi "
        };
        for (int iteration = 0; iteration < 20000; iteration++) {
            StringBuilder sb = new StringBuilder(prefixes[iteration % prefixes.length]);
            for (int j = rng.nextInt(48); j > 0; j--)
                sb.append(alphabet.charAt(rng.nextInt(alphabet.length())));
            String line = sb.toString();
            int at = rng.nextInt(line.length() + 1);
            String changed = b.tab(line, at, rng.nextBoolean(), rng.nextBoolean());
            if (changed != null
                    && (b.cursor() < 0 || b.cursor() > changed.length() || changed.length() > 256))
                throw new AssertionError("cursor " + line + " -> " + changed);
        }
        check(true, "20000 edits");
        b.close();
    }

    private static final class Location extends Regression {
        String dimension = "minecraft:the_nether";
        Object connection = new Object();
        boolean modern = true, oldEnd = false;
        List<String> cmds = new ArrayList<>();

        public boolean legacyEndScale() {
            return oldEnd;
        }

        public void sendCommand(String command) {
            cmds.add(command);
        }

        public Collection<String> playerNames() {
            return Arrays.asList("2", "Alex", "5abc", "@s");
        }

        Shortcuts.Hit target = new Shortcuts.Hit(false, -13, 64, 19);

        public Object sessionIdentity() {
            return connection;
        }

        public boolean crossDimensionTp() {
            return modern;
        }

        public String dimensionId() {
            return dimension;
        }

        public Shortcuts.Hit raycast() {
            return target;
        }

        public double x() {
            return -1.21;
        }

        public double y() {
            return 64.78;
        }

        public double z() {
            return 2.53;
        }

        List<List<HelpBook.Part>> rows = new ArrayList<>();

        public void helpLine(String s, List<HelpBook.Part> parts) {
            replies.add(s);
            rows.add(parts);
        }

        public void hint(String value) {
            throw new AssertionError(value);
        }

        void run(ChatBridge b, String msg) {
            sent = "";
            cmds.clear();
            replies.clear();
            rows.clear();
            check(b.submit("/c " + msg), "handled " + msg);
        }

        boolean warned() {
            return String.join("\n", replies).contains(Config.FUNCTIONS_FILE);
        }

        void exercise() throws Exception {
            Path folder = Files.createTempDirectory("location");
            Path defs = folder.resolve(Config.FUNCTIONS_FILE);
            List<String> data =
                    Arrays.asList(
                            "/c def here(x) x+99",
                            "look 65",
                            "sqrt(x) x+2",
                            "log(x) x+5",
                            "factor 32",
                            "signallist(x) x",
                            "pi 2",
                            "wrapper(x) sqrt(x)",
                            "pos 17",
                            "sin(x) x");
            Files.write(defs, data);
            ChatBridge b = new ChatBridge(this, folder);
            for (String key :
                    Arrays.asList(
                            "here",
                            "look",
                            "factor",
                            "signallist",
                            "sqrt",
                            "log",
                            "pi",
                            "listbase",
                            "HERE")) {
                run(b, "def " + key + " 42");
                check(!warned() && replies.get(0).startsWith("§c"), "reject " + key + replies);
            }
            run(b, "pos");
            check(replies.toString().contains("17"), "pos stays user-defined");
            run(b, "help sqrt");
            check(!warned(), "no lookup alert");
            run(b, "wrapper(16) @a");
            check(
                    warned() && sent.contains("4") && !sent.contains(Config.FUNCTIONS_FILE),
                    "nested call " + sent + replies);
            run(b, "sqrt(81)");
            check(!warned() && replies.toString().contains("9"), "once for each name");
            run(b, "here @a");
            check(
                    warned()
                            && rows.size() == 2
                            && sent.contains("-10 64 20")
                            && !sent.contains("[TP]")
                            && !sent.contains("§")
                            && !sent.contains(Config.FUNCTIONS_FILE),
                    "here " + replies);
            check("-2 64 2".equals(rows.get(0).get(1).copy), "floor");
            check(
                    "/execute in minecraft:overworld run tp @s -10 64 20"
                            .equals(rows.get(1).get(2).suggestion),
                    "nether to overworld");
            dimension = "minecraft:overworld";
            run(b, "here 2");
            check(
                    !warned() && rows.get(1).get(1).copy.equals("-0.16 64.78 0.31"),
                    "same connection");
            run(b, "look 2 @a");
            check(
                    warned() && rows.get(0).get(1).copy.equals("-12.50 64.00 19.50"),
                    "centred " + replies);
            check(
                    rows.get(1)
                            .get(2)
                            .suggestion
                            .equals("/execute in minecraft:the_nether run tp @s -1.57 64.00 2.43"),
                    "scaled centre");
            run(b, "look");
            check(rows.get(0).get(1).copy.equals("-13 64 19"), "integer block");
            check(b.tab("@@@2/", 5, false, false).equals("-1.57 64.00 2.43"), "scaled shortcut");
            check(b.tab("@@1", 3, false, false).equals("-12.5 19.5"), "negative centre");
            target = new Shortcuts.Hit(true, 1.234, 7.8, -1.02);
            run(b, "look 1");
            check(rows.get(0).get(1).copy.equals("1.2 7.8 -1.1"), "entity");
            target = null;
            run(b, "look @a");
            check(sent.isEmpty() && rows.isEmpty(), "miss");
            for (String s :
                    Arrays.asList(
                            "here -1 @a",
                            "look 13 @a",
                            "here 1.5 @a",
                            "here 123456789123 @a",
                            "here 1 2 @a")) {
                run(b, s);
                check(rows.isEmpty() && sent.isEmpty(), "invalid " + s);
            }
            dimension = "minecraft:the_end";
            run(b, "here 2");
            check(
                    rows.size() == 2
                            && rows.get(1).get(1).copy.equals("-0.16 64.78 0.31")
                            && replies.size() == 2,
                    "End defaults to Nether /8");
            oldEnd = true;
            run(b, "here 2 @a");
            check(
                    replies.size() == 3
                            && replies.get(2).contains("×1")
                            && !sent.contains("×1")
                            && sent.contains("-0.16 64.78 0.31"),
                    "End warning local only");
            run(b, "here Alex");
            check(
                    sent.isEmpty() && cmds.size() == 2 && !cmds.toString().contains("×1"),
                    "private warning local");
            oldEnd = false;
            for (String id : Arrays.asList("mod:overworld", "custom:moon", "sandbox:home", null)) {
                dimension = id;
                run(b, "here 2");
                check(
                        rows.size() == 3
                                && rows.get(0).get(0).text.contains(id == null ? "未知维度" : id)
                                && rows.get(1).get(0).text.contains("推算")
                                && rows.get(1).get(1).copy.equals("-9.68 64.78 20.24")
                                && rows.get(2).get(0).text.contains("÷8")
                                && rows.get(2).get(1).copy.equals("-0.16 64.78 0.31"),
                        "unpaired " + id);
            }
            dimension = "minecraft:overworld";
            run(b, "here 12");
            check(rows.get(0).get(1).copy.startsWith("-1.210000000000"), "precision");
            run(b, "config dimension_mode both");
            run(b, "reload");
            run(b, "here 2");
            check(
                    rows.size() == 3
                            && rows.get(1).get(1).copy.startsWith("-9.68")
                            && rows.get(2).get(1).copy.startsWith("-0.16"),
                    "both persisted");
            run(b, "config dimension_mode invalid");
            run(b, "here");
            check(rows.size() == 3, "invalid keeps previous");
            run(b, "config dimension_mode off");
            run(b, "reload");
            run(b, "here @a");
            check(rows.size() == 1 && !sent.contains("下界") && !sent.contains("推算"), "off");
            run(b, "config dimension_mode auto");
            run(b, "here 2");
            check(rows.size() == 2 && cmds.isEmpty() && sent.isEmpty(), "digits alone");
            run(b, "here 0 2");
            check(
                    sent.isEmpty()
                            && cmds.size() == 2
                            && cmds.get(0).startsWith("msg 2 ")
                            && cmds.get(1).startsWith("msg 2 ")
                            && !cmds.toString().contains("[TP]"),
                    "numeric username " + cmds);
            run(b, "here Alex");
            check(
                    sent.isEmpty()
                            && cmds.size() == 2
                            && cmds.get(0).startsWith("msg Alex ")
                            && cmds.get(0).endsWith("-2 64 2"),
                    "private default");
            run(b, "look 2 Alex");
            check(sent.isEmpty() && cmds.isEmpty(), "miss private");
            target = new Shortcuts.Hit(false, -13, 64, 19);
            run(b, "look 2 Alex");
            check(
                    sent.isEmpty() && cmds.size() == 2 && cmds.get(1).endsWith("-1.57 64.00 2.43"),
                    "private look");
            for (String bad :
                    Arrays.asList(
                            "look 2 Alex @a",
                            "here 2 2 @a",
                            "here @p",
                            "look 2 @s",
                            "look /say",
                            "here 2 Alex extra",
                            "here Alex 2",
                            "here Alex@a",
                            "here 13",
                            "here -1",
                            "here 2 @a @a",
                            "here 2 @e[type=zombie]")) {
                run(b, bad);
                check(cmds.isEmpty() && sent.isEmpty() && rows.isEmpty(), "reject " + bad);
            }
            for (String head : Arrays.asList("/c here ", "/c look ", "/calctool look ")) {
                for (String part : Arrays.asList("", "@", "2 ", "2 @")) {
                    String input = head + part;
                    check(
                            (head + (part.startsWith("2") ? "2 " : "") + "@a")
                                    .equals(b.tab(input, input.length(), false, true)),
                            input);
                }
                for (String part : Arrays.asList("Al", "2 Al")) {
                    String input = head + part;
                    check((input + "ex").equals(b.tab(input, input.length(), false, false)), input);
                }
                String input = head + "0 ";
                String first = b.tab(input, input.length(), false, false);
                String second = b.tab(first, b.cursor(), false, false);
                check((input + "2").equals(second), "cycle numeric recipient " + second);
            }
            for (String input :
                    Arrays.asList(
                            "/c look 13 ",
                            "/c here Alex ",
                            "/c look 2 2 ",
                            "/c signal 12 @",
                            "/c factor 23 @"))
                check(
                        b.tab(input, input.length(), false, false) == null,
                        "unrelated completion " + input);
            String opt = "/c config dimension_mode b";
            check((opt + "oth").equals(b.tab(opt, opt.length(), false, false)), "mode completion");
            modern = false;
            dimension = "minecraft:overworld";
            run(b, "here");
            check(
                    rows.get(1).size() == 2 && rows.get(0).get(2).suggestion.equals("/tp -2 64 2"),
                    "legacy tp");
            run(b, "reload");
            run(b, "here");
            check(!warned(), "reload does not repeat");
            connection = new Object();
            run(b, "here");
            check(warned(), "reconnect");
            run(b, "log(100)+1");
            check(warned(), "log");
            run(b, "pi*2");
            check(warned(), "pi");
            run(b, "def unrelated 7");
            check(Files.readAllLines(defs).containsAll(data), "preserve original definitions");
            replies.clear();
            b.paint(this, "sin(0)", 6, x -> 8, 50, 320, false);
            Thread.sleep(120);
            check(!warned(), "preview silent");
            check("0".equals(b.tab("sin(0)", 6, false, false)) && warned(), "tab invokes");
            run(b, "sin(0)");
            check(!warned(), "tab then enter");
            Files.write(defs, Arrays.asList("oldHere 7"));
            run(b, "reload");
            connection = new Object();
            run(b, "here");
            check(!warned(), "renamed");
            run(b, "oldHere");
            check(replies.toString().contains("7"), "renamed callable");
        }
    }

    public static void main(String[] args) throws Exception {
        ca.calctool.Lang.useBundled("zh_cn");
        Engine e = new Engine(new Env(), Engine.AngleMode.AUTO);
        for (String s :
                new String[] {
                    "1/1000000000001",
                    "1/9223372036854775807",
                    "9223372036854775807/3",
                    "-9223372036854775808/3",
                    "2/18446744073709551614",
                    "100!",
                    "2^256",
                    "10^500"
                }) check(e.evaluate(s).exact, s);
        for (String s :
                new String[] {
                    "1/9223372036854775808",
                    "9223372036854775808/3",
                    "-9223372036854775809/5",
                    "(1/9223372036854775808)*2",
                    "(1/9223372036854775808)*0"
                }) check(!e.evaluate(s).exact, s);
        check(
                e.evaluate("2/18446744073709551614").fraction.equals("1/9223372036854775807"),
                "reduce");
        try {
            Limits.timed(-1, () -> e.evaluate("1/2"));
            throw new AssertionError("timeout");
        } catch (CalcException expected) {
        }
        check(e.evaluate("1/3+1/6").fraction.equals("1/2"), "budget restored");
        Path dir = Files.createTempDirectory("regression");
        Files.write(
                dir.resolve(Config.BASE_FILE),
                "{\"exact_digits\":12,\"extra\":7}".getBytes("UTF-8"));
        Regression r = new Regression();
        ChatBridge b = new ChatBridge(r, dir);
        check(Limits.exactDigits() == -1, "migrate");
        r.testSpaces(b);
        r.testRows(b);
        r.commandTests(b);
        r.massLoad();
        r.randomEdits(b);
        check(b.tab("1+2", 3, false, true) == null, "vanilla priority");
        check(b.tab("/give 1+2", 9, false, false) == null, "pass commands");
        check(b.tab("1/2", 3, false, false).equals("0.5"), "first tab");
        String prev = b.tab("0.5", 3, true, false);
        check(prev.equals("1/2"), "reverse");
        b.close();
        check(b.submit("/c config decimal_digits 4"), "config");
        String result = b.tab("1/3", 3, false, false);
        check(result.equals("0.3333…"), "refresh " + result);
        check(b.submit("/calctool config short_command false") && !b.local("/c help"), "alias off");
        check(!b.submit("/clear") && !b.submit("/calctoolx"), "not ours");
        check(b.submit("/calctool config short_command true"), "alias on");
        check(
                b.tab("/c config fra", 13, false, false).equals("/c config fraction_limit"),
                "complete");
        check(b.submit("/c config fraction_limit int64"), "int64 command");
        b.paint(r, "1+2", 3, i0 -> 12, 80, 320, false);
        for (int i = 0; i < 100 && r.drawn.isEmpty(); i++) {
            Thread.sleep(10);
            b.paint(r, "1+4", 3, i0 -> 12, 80, 320, false);
        }
        check(r.drawn.contains("5") && !r.drawn.contains("3"), "preview " + r.drawn);
        r.drawn = "";
        b.submit("/c config display_above false");
        b.tab("1+2", 3, false, false);
        b.paint(r, "3", 1, i0 -> 12, 80, 320, false);
        check(r.drawn.isEmpty(), "preview off");
        check(r.sent.isEmpty(), "unexpected broadcast");
        String config = new String(Files.readAllBytes(dir.resolve(Config.BASE_FILE)), "UTF-8");
        check(config.contains("extra") && config.contains("int64"), "preserve settings");
        new Location().exercise();
        System.out.println("Regression PASS " + count);
    }
}
