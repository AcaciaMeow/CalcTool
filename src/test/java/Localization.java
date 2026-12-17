// SPDX-License-Identifier: MPL-2.0

import ca.calctool.Lang;
import ca.calctool.command.Commands;
import ca.calctool.command.HelpBook;
import ca.calctool.config.Config;
import ca.calctool.config.Json;
import ca.calctool.math.*;
import ca.calctool.text.ChatSession;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

public final class Localization {
    static int checks;

    static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
        checks++;
    }

    static Map<String, Object> json(String code) throws Exception {
        Path path = Paths.get("src/main/resources/assets/calctool/lang", code + ".json");
        return Json.asObject(
                Json.parse(new String(Files.readAllBytes(path), StandardCharsets.UTF_8)), code);
    }

    static Set<String> slots(String pattern) {
        Matcher m = Pattern.compile("%([0-9]+)\\$s").matcher(pattern.replace("%%", ""));
        Set<String> args = new TreeSet<>();
        while (m.find()) args.add(m.group(1));
        return args;
    }

    static boolean word(String help, String token) {
        return Pattern.compile("(?<![a-zA-Z0-9_])" + Pattern.quote(token) + "(?![a-zA-Z0-9_])")
                .matcher(help)
                .find();
    }

    static String run(Commands.Context ctx, String s) {
        String reply = String.join("\n", Commands.handle("/c " + s, ctx).lines);
        if (reply.contains("Format error:")
                || reply.contains("calctool.help.")
                || reply.contains("calctool.function.")) throw new AssertionError(s + " " + reply);
        return reply.replaceAll("§.", "");
    }

    public static void main(String[] args) throws Exception {
        Map<String, Object> en = json("en_us"), zh = json("zh_cn");
        check(en.keySet().equals(zh.keySet()), "translation keys");
        for (String key : en.keySet()) {
            String a = en.get(key).toString(), b = zh.get(key).toString();
            check(!a.isEmpty() && !b.isEmpty() && slots(a).equals(slots(b)), key);
            check(!Pattern.compile("[\\u4e00-\\u9fff]").matcher(a).find(), key);
            for (String value : new String[] {a, b}) {
                String.format(Locale.ROOT, value, "A", "B", "C", "D");
                if (value.contains("\n") || value.contains("\r"))
                    throw new AssertionError("multiline " + key);
            }
        }
        Path dir = Files.createTempDirectory("languages");
        UserFunctions f = new UserFunctions();
        Path file = dir.resolve(Config.BASE_FILE);
        Config conf =
                Config.load(
                        file,
                        f,
                        s -> {
                            throw new AssertionError(s);
                        });
        Commands.Context ctx = new Commands.Context(new Env(), conf, f, file, s -> {});
        ChatSession chat = new ChatSession(ctx.engine(), ctx);
        Config.Preset old = new Config.Preset("陶罐", 1);
        Config.Preset custom = new Config.Preset("My hopper", 5);
        for (String code : new String[] {"zh_cn", "en_us", "zz_zz"}) {
            Lang.useBundled(code);
            boolean chinese = code.equals("zh_cn");
            String full = run(ctx, "help all");
            if (chinese)
                check(
                        full.contains("t 分布") && full.contains("F 分布") && !full.contains("学生 t"),
                        "distribution names");
            check(full.contains("log10+log(100)+log(1000,10)=6"), "log example");
            for (int page = 1; page <= 7; page++)
                check(run(ctx, "help " + page).contains("(" + page + "/7)"), "help " + page);
            check(run(ctx, "?").equals(run(ctx, "")), "help aliases");
            check(
                    run(ctx, "help 0").contains("1–7") && run(ctx, "help 8").contains("1–7"),
                    "page bounds");
            String list = run(ctx, "listnative");
            String world = run(ctx, "help 2");
            check(
                    world.contains("~~~") && word(world, "item") && word(world, "signal"),
                    "merged page");
            check(
                    run(ctx, "help 3").contains("sqrt") && run(ctx, "help 4").contains("log10"),
                    "math order");
            run(ctx, "3+4");
            Value before = ctx.env.ans();
            Set<String> visited = new HashSet<>();
            for (int i = 0; i <= 7; i++) {
                Commands.Reply r = Commands.handle(i == 0 ? "/c" : "/c help " + i, ctx);
                check(r.parts.size() == r.lines.size(), "components " + i);
                for (List<HelpBook.Part> row : r.parts.values())
                    for (HelpBook.Part part : row) {
                        if (part.suggestion == null) continue;
                        check(
                                part.hover != null && !part.hover.contains("calctool."),
                                "hover " + part.text);
                        Commands.Reply result = HelpBook.navigate(part.suggestion, ctx);
                        if (part.suggestion.startsWith("/calctool help")) {
                            check(
                                    result != null
                                            && result.broadcast == null
                                            && !result.lines.isEmpty(),
                                    part.suggestion);
                            visited.add(part.suggestion);
                        } else check(result == null, "unexpected navigation " + part.suggestion);
                    }
            }
            for (int i = 1; i <= 7; i++)
                check(visited.contains("/calctool help " + i), "link " + i);
            for (String bad :
                    new String[] {
                        "/calctool help all",
                        "/calctool help 9",
                        "/calctool del f",
                        "/calctool help log @a",
                        "/calctool help 1\\n/say test"
                    }) check(HelpBook.navigate(bad, ctx) == null, bad);
            check(ctx.env.ans() == before, "navigation changed ans");
            for (String name : Builtins.functionNames()) {
                check(visited.contains("/calctool help " + name), "missing link " + name);
                check(word(full, name), "missing in help: " + name);
                check(word(list, name), "missing in listnative: " + name);
                check(
                        run(ctx, "help " + name).contains(Builtins.usage(name))
                                && run(ctx, "help " + name).contains("→"),
                        "lookup " + name);
            }
            for (String name : Commands.KEYWORDS) check(word(full, name), "command " + name);
            for (String name : Builtins.constantNames())
                check(word(full, name), "constant " + name);
            check(run(ctx, "help log").contains(chinese ? "对数" : "Base 10"), "help language");
            check(
                    run(ctx, "1/0").contains(chinese ? "除以零" : "Division by zero"),
                    "translated exception");
            check(run(ctx, "testcases").contains("101 / 101"), "self-test");
            check(
                    run(ctx, "item(100,16)").contains(chinese ? "6组4个" : "6 stacks, 4 items"),
                    "items");
            check(old.displayLabel().equals(chinese ? "陶罐" : "Decorated pot"), "old preset");
            check(custom.displayLabel().equals("My hopper"), "custom preset");
            check(run(ctx, "signal 14").contains(old.displayLabel()), "preset language");
            List<String> preview = chat.preview("1/3+1/6", 7, null);
            String[] labels =
                    chinese
                            ? new String[] {"小数", "分数", "原式"}
                            : new String[] {"decimal", "fraction", "source"};
            for (int j = 0; j < 3; j++) check(preview.get(j).contains(labels[j]), "preview " + j);
            for (String s :
                    new String[] {
                        "",
                        "help all",
                        "config",
                        "listnative",
                        "config short_command",
                        "config fraction_limit",
                        "factor 97",
                        "signallist 9",
                        "signal 16",
                        "sqrt(-1)",
                        "hypot(1)",
                        "unknown",
                        "item(0)",
                        "ln(-1)"
                    }) {
                // Paths are supplied by the user and may include non-English characters.
                String output = run(ctx, s).replace(dir.toString(), "<config>");
                if (!chinese)
                    check(!Pattern.compile("[\\u4e00-\\u9fff]").matcher(output).find(), output);
            }
        }
        Lang.bind((key, values) -> key.equals("calctool.preview.source") ? "Expression" : key);
        check(chat.preview("1+2", 3, null).get(2).contains("Expression"), "pack overrides source");
        check(Lang.tr("preview.fraction").equals("fraction"), "one missing translation");
        Lang.bind((key, values) -> "Format error: %s");
        check(Lang.tr("error.unknown", "abc").equals("Unknown name: abc"), "malformed translation");
        Lang.bind(null);
        run(ctx, "def area(x,y) x*y");
        check(run(ctx, "help area").contains("area(x,y)"), "custom help");
        conf.shortCommand = false;
        check(run(ctx, "help all").contains("/calctool help all"), "disabled alias");
        Engine engine = ctx.engine();
        String[] examples = {
            "log10+log(100)+log(1000,10)=6",
            "2(3+4)=14",
            "7\\2=3",
            "7%3=1",
            "25%=0.25",
            "1e3=1000",
            "ln(e)=1",
            "lg(100)=2",
            "lb(8)=3",
            "sq(3)=9",
            "cb(2)=8",
            "pow(2,5)=32",
            "sqrt(9)+cbrt(8)=5",
            "sin(30deg)+cos(0rad)=1.5",
            "round(1.234,2)=1.23",
            "sign(-5)=-1",
            "abs(-5)=5",
            "clamp(9,0,5)=5",
            "mod(7,3)=1",
            "factorial(5)=120",
            "5!=120",
            "binompmf(1,2,0.5)=0.5",
            "area(3,4)=12"
        };
        for (String sample : examples) {
            String[] fields = sample.split("=");
            check(engine.evaluate(fields[0]).primary().equals(fields[1]), sample);
        }
        check(Math.abs(engine.evaluate("normcdf(0)").value.toDouble() - .5) < 1e-10, "normcdf");
        System.out.println(
                "Localization PASS "
                        + checks
                        + " ("
                        + en.size()
                        + " keys, "
                        + Builtins.functionNames().size()
                        + " functions)");
    }
}
