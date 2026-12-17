// SPDX-License-Identifier: MPL-2.0

package ca.calctool.command;

import static ca.calctool.Lang.tr;

import ca.calctool.math.*;

import java.util.*;

/** Client-side reference. Language files supply labels, never executable actions. */
public final class HelpBook {
    public static final class Part {
        public final String text, suggestion, hover;
        public final String copy;

        Part(String text, String suggestion, String hover) {
            this(text, suggestion, hover, null);
        }

        Part(String text, String suggestion, String hover, String copy) {
            this.copy = copy;
            this.text = text;
            this.suggestion = suggestion;
            this.hover = hover;
        }
    }

    public interface Metrics {
        default int textWidth(String plain) {
            return plain.length() * 6;
        }

        default int chatWidth() {
            return 300;
        }
    }

    private static final String[] CHAPTERS = {
        "basics", "world", "math", "advanced", "probability", "custom", "settings"
    };
    private static final String[] DISTRIBUTIONS = {
        "norm", "lnorm", "exp", "unif", "gamma", "chi2", "t", "f", "beta", "binom", "pois", "hyper"
    };
    private static final String NAV = "/calctool help";
    private final Commands.Context ctx;
    private final Commands.Reply reply = Commands.Reply.of(new ArrayList<String>());
    private final String cmd;
    private final int space, room;

    private HelpBook(Commands.Context ctx) {
        this.ctx = ctx;
        cmd = ctx.config.shortCommand ? "/c" : "/calctool";
        space = Math.max(1, ctx.metrics.textWidth(" "));
        room = Math.max(1, ctx.metrics.chatWidth() - 8);
    }

    public static int count() {
        return CHAPTERS.length;
    }

    /** A click may open a fixed chapter or built-in. Never forward arbitrary text to the dispatcher. */
    public static Commands.Reply navigate(String suggestion, Commands.Context ctx) {
        if (NAV.equals(suggestion)) return open("", ctx);
        if (suggestion == null || !suggestion.startsWith(NAV + " ")) return null;
        String query = suggestion.substring(NAV.length() + 1);
        if (!Builtins.isFunction(query) && !pageNumber(query)) return null;
        return open(query, ctx);
    }

    private static boolean pageNumber(String s) {
        return s.length() == 1 && s.charAt(0) >= '1' && s.charAt(0) - '0' <= count();
    }

    public static Commands.Reply open(String query, Commands.Context ctx) {
        HelpBook book = new HelpBook(ctx);
        if (query.isEmpty()) book.directory();
        else if (pageNumber(query)) book.page(Integer.parseInt(query), true);
        else if (query.equalsIgnoreCase("all")) {
            book.directory();
            for (int i = 1; i <= count(); i++) book.page(i, false);
            book.nav(0);
        } else if (Builtins.isFunction(query)) book.details(query);
        else if (ctx.functions.has(query)) {
            book.accent = color(6);
            book.header("06 " + title(6) + " > " + query, 0);
            for (UserFunctions.Function f : ctx.functions.overloads(query))
                book.line("  §b" + f.signature() + " §f= §f" + f.body);
            book.back(6);
        } else book.line(tr("help.usage", book.cmd, count()));
        return book.reply;
    }

    private static String label(String key) {
        return tr("help." + key);
    }

    private static String title(int i) {
        return label("title." + CHAPTERS[i - 1]);
    }

    private static Part link(String text, String target, String hover) {
        return new Part(text, NAV + (target.isEmpty() ? "" : " " + target), hover);
    }

    private Part chapter(int n, String text) {
        return link(
                text,
                n == 0 ? "" : String.valueOf(n),
                n == 0 ? cmd : cmd + " help " + n + " · " + title(n));
    }

    private static Part fn(String name) {
        return link("§b" + name, name, Builtins.help(name));
    }

    private Part fill(String text, String value) {
        return new Part(text, value, tr("help.insert", value));
    }

    private Part example(String expr, String answer) {
        return fill("§f" + expr + (answer.isEmpty() ? "" : "§f=§a" + answer), cmd + " " + expr);
    }

    private Part command(String args) {
        return fill("§b" + cmd + " " + args, cmd + " " + args);
    }

    private static final String[][] SECTIONS = {
        {"calculate", "chat", "commands"},
        {"coordinates", "positions", "inventory", "redstone"},
        {"operators_title", "constants_title", "powers", "rounding"},
        {"logs", "trig", "hyperbolic", "compare"},
        {"continuous", "discrete"},
        {"variable", "define", "overload", "manage"},
        {"config", "files"}
    };

    private static String color(int n) {
        return n == 0 ? "§e" : new String[] {"§6", "§d", "§b"}[(n - 1) % 3];
    }

    private int chapter, sub;
    private String accent = "§e", stem = "", path = "";
    private boolean nested;

    private void raw(Object... pieces) {
        List<Part> parts = new ArrayList<>();
        StringBuilder plain = new StringBuilder();
        for (Object piece : pieces) {
            Part part =
                    piece instanceof Part ? (Part) piece : new Part(piece.toString(), null, null);
            parts.add(part);
            plain.append(part.text);
        }
        reply.parts.put(reply.lines.size(), parts);
        reply.lines.add(plain.toString());
    }

    private int width(String s) {
        return ctx.metrics.textWidth(s.replaceAll("§.", ""));
    }

    private String gap(int pixels) {
        int n = Math.max(1, Math.min(64, (pixels + space / 2) / space));
        return new String(new char[n]).replace('\0', ' ');
    }

    private void line(Object... pieces) {
        List<Object> row = new ArrayList<>();
        String prefix = stem;
        int used = width(prefix);
        boolean hasText = false;
        for (Object piece : pieces) {
            String text = piece instanceof Part ? ((Part) piece).text : piece.toString();
            if (!hasText && text.trim().isEmpty()) continue;
            int size = width(text);
            if (hasText && used + size > room) {
                raw(row.toArray());
                row.clear();
                used = width(prefix);
                hasText = false;
                if (text.trim().isEmpty()) continue;
            }
            if (!hasText) row.add(prefix);
            row.add(piece);
            used += size;
            hasText = true;
        }
        if (hasText) raw(row.toArray());
    }

    private void header(String text, int page) {
        sub = 0;
        stem = "";
        raw(" ");
        String count = page == 0 ? "" : "  §r" + accent + "(" + page + "/" + count() + ")";
        String start = accent + "━━  §l" + text + "§r" + accent + "  ";
        int remaining = Math.min(300, room) - width(start + count) - 8 - text.length();
        StringBuilder rule = new StringBuilder();
        for (int i = 0;
                i < 40 && remaining >= Math.max(1, width("━"));
                i++, remaining -= Math.max(1, width("━"))) rule.append("━");
        raw(start + rule + count);
    }

    private void section(String key) {
        sub++;
        boolean last = sub == (nested ? 3 : SECTIONS[chapter - 1].length);
        String number = path + "." + sub;
        String heading = accent + (last ? "└─ " : "├─ ") + number + "  §f§l" + label(key) + "§r";
        raw(heading);
        int indent = Math.min(room / 3, width("├─ " + number + "  "));
        stem = last ? gap(indent) : accent + "│" + gap(indent - width("│")) + "§f";
    }

    private void back(int page) {
        stem = "";
        line(
                chapter(page, accent + "[‹ 0" + page + " " + title(page) + "]"),
                "   ",
                chapter(0, accent + "[" + label("contents") + "]"));
    }

    private void nav(int page) {
        stem = "";
        Part home = chapter(0, accent + "[" + label("contents") + "]");
        if (page == 0) {
            raw(home);
            return;
        }
        String prev = page > 1 ? accent + "[‹ 0" + (page - 1) + " " + title(page - 1) + "]" : "";
        String next =
                page < count() ? accent + "[0" + (page + 1) + " " + title(page + 1) + " ›]" : "";
        if (width(prev + next + home.text) + space * 6 > room) {
            if (page > 1) prev = accent + "[‹ 0" + (page - 1) + "]";
            if (page < count()) next = accent + "[0" + (page + 1) + " ›]";
        }
        line(
                prev.isEmpty() ? "" : chapter(page - 1, prev),
                "   ",
                home,
                "   ",
                next.isEmpty() ? "" : chapter(page + 1, next));
    }

    private void directory() {
        header("CalcTool  " + label("contents"), 0);
        int widest = 0;
        for (int n = 1; n <= count(); n++) widest = Math.max(widest, width(title(n)));
        for (int i = 1; i <= count(); i++) {
            String left =
                    "§f" + (i == count() ? "└─ " : "├─ ") + color(i) + "0" + i + "  " + title(i);
            String row =
                    left
                            + gap(widest - width(title(i)) + space * 3)
                            + "§f"
                            + label("intro." + CHAPTERS[i - 1]);
            if (width(row) > room) row = left;
            raw(chapter(i, row));
        }
        line(
                link("§b" + cmd + " help log", "log", Builtins.help("log")),
                "  §f" + label("lookup"),
                "    ",
                command("help all"),
                "  §f" + label("show_all"));
    }

    private void examples(Part... examples) {
        List<Object> row = new ArrayList<>();
        for (Part p : examples) {
            row.add("   ");
            row.add(p);
        }
        line(row.toArray());
    }

    private void names(String names) {
        List<Object> parts = new ArrayList<>();
        for (String name : names.split(" ")) {
            parts.add("  ");
            parts.add(fn(name));
        }
        line(parts.toArray());
    }

    private void page(int p, boolean navigation) {
        chapter = p;
        accent = color(p);
        path = Integer.toString(p);
        header("0" + p + "  " + title(p), p);
        switch (p) {
            case 1:
                section("calculate");
                examples(
                        fill("§f" + cmd + " 1+2*3 §f→ §a7", cmd + " 1+2*3"),
                        example("1/3+1/6", "0.5"),
                        example("ans*2", ""));
                line("§f" + label("answer"));
                section("chat");
                line("   §bTab §f" + label("cycle"));
                line("   §bShift+Tab §f" + label("reverse") + "   ", fill("§f1+2=§a3", "1+2="));
                section("commands");
                line("   §bTab §f" + label("complete") + "   §bShift+Tab §f" + label("compute"));
                line(
                        "   ",
                        fill("§f//expand 64*3 up", "//expand 64*3 up"),
                        " §f→ §a//expand 192 up");
                line(command("1+2 @a"), "  §f" + label("share"));
                break;
            case 2:
                section("coordinates");
                line(
                        "§f" + label("player") + "  ",
                        fill("§b~~ §fXZ", "~~"),
                        "    ",
                        fill("§b~~~ §fXYZ", "~~~"),
                        "    ",
                        fill("§b~~~~~ §f" + label("rotation"), "~~~~~"));
                line(
                        "§f" + label("target") + "  ",
                        fill("§b@@ §fXZ", "@@"),
                        "    ",
                        fill("§b@@@ §fXYZ", "@@@"));
                line("   ", fill("§b~~~2/", "~~~2/"), "  §f" + label("scale"));
                section("positions");
                line(command("here 2"), "   §f" + label("here"));
                line(command("look 1"), "   §f" + label("look"));
                line(command("here @a"), "   §f" + label("send_position"));
                line(command("look 2 Alex"), "   §f" + label("whisper"));
                line("§f" + label("position_tip"));
                section("inventory");
                line("   ", fn("item"), "   ", fn("stack"), "  §f" + label("boxes"));
                examples(
                        example(
                                "item(100,16)",
                                InventoryText.item(java.math.BigInteger.valueOf(100), 16)),
                        example(
                                "stack(100,16)",
                                InventoryText.stack(java.math.BigInteger.valueOf(100), 16)));
                section("redstone");
                line("   ", command("signal 14"), "  §f" + label("presets"));
                line("   ", command("signal 14 27 16"), "  §f" + label("range"));
                line("   ", command("signallist 27 64"), "  §f" + label("levels"));
                break;
            case 3:
                section("operators_title");
                line("§f+  -  *  /  \\  %  ^  !  ( )", "    §f" + label("operators"));
                section("constants_title");
                line("   §bpi  pai  π  e  tau  phi  ans", "   §f" + label("constants"));
                section("powers");
                names("sq cb pow sqrt cbrt exp");
                examples(
                        example("sq(3)", "9"),
                        example("pow(2,5)", "32"),
                        example("sqrt(9)+cbrt(8)", "5"));
                section("rounding");
                names("floor ceil trunc round abs sign");
                examples(example("round(1.234,2)", "1.23"), example("sign(-5)", "-1"));
                break;
            case 4:
                section("logs");
                names("ln lg lb log");
                examples(example("log10+log(100)+log(1000,10)", "6"), example("lb(8)", "3"));
                section("trig");
                names("sin cos tan asin acos atan atan2");
                examples(example("sin(30deg)+cos(0rad)", "1.5"));
                section("hyperbolic");
                names("sinh cosh tanh asinh acosh atanh");
                section("compare");
                names("min max clamp mod gcd lcm hypot factorial");
                examples(
                        example("gcd(12,18)", "6"),
                        example("hypot(3,4)", "5"),
                        command("factor 360"));
                break;
            case 5:
                distributions(0, 9, "continuous", "density");
                distributions(9, 12, "discrete", "mass");
                line(
                        "   ",
                        link("§b" + cmd + " help normcdf", "normcdf", Builtins.help("normcdf")),
                        "  §f" + label("details"));
                break;
            case 6:
                section("variable");
                line("   ", command("def k 0.75"), "    ", example("k*100", "75"));
                section("define");
                line("   ", command("def area(x,y) x*y"));
                line("   ", example("area(3,4)", "12"), "    ", command("area 3 4"));
                section("overload");
                examples(command("def f(x) x^2"), command("def f(x,y) x+y"));
                line("§f" + label("arity"));
                section("manage");
                line(command("listcustom 1"), "  §f" + label("list"));
                line(command("help area"), "  §f" + label("definition"));
                line(command("del f"), "  §f" + label("remove"));
                line(command("listnative"), "  §f" + label("native"));
                break;
            case 7:
                section("config");
                examples(command("config"), command("config decimal_digits 12"));
                settings();
                section("files");
                line("§fcalctool-base.json   §f" + label("base"));
                line("§fcalctool-functions.txt   §f" + label("import"));
                line(
                        "   ",
                        command("reload"),
                        "  §f" + label("reload"),
                        "    ",
                        command("testcases"),
                        "  §f" + label("test"));
                line("   §b/calctool  §f" + label("alias"));
                break;
            default:
                throw new IllegalArgumentException();
        }
        if (navigation) nav(p);
    }

    private void settings() {
        String[] keys = {
            "decimal_digits",
            "fraction_limit",
            "angle_mode",
            "dimension_mode",
            "display_above",
            "short_command"
        };
        int col = 0;
        for (String k : keys) col = Math.max(col, width(k));
        for (String k : keys)
            line(
                    "   ",
                    fill("§b" + k, cmd + " config " + k),
                    gap(col - width(k) + 2 * space),
                    "§f" + label("setting." + k));
    }

    private void distributions(int start, int end, String group, String kind) {
        int col1 = width(label("distribution")),
                col2 = Math.max(width(label("density")), width(label("mass")));
        for (int i = 0; i < DISTRIBUTIONS.length; i++) {
            String name = DISTRIBUTIONS[i];
            col1 = Math.max(col1, width(label("dist." + name)));
            col2 = Math.max(col2, width(name + (i < 9 ? "pdf" : "pmf")));
        }
        col1 += space * 3;
        col2 += space * 3;
        String kindLabel = label(kind);
        section(group);
        line(
                "§f" + label("distribution"),
                gap(col1 - width(label("distribution"))),
                "§f" + kindLabel,
                gap(col2 - width(kindLabel)),
                "§f" + label("cumulative"));
        for (int i = start; i < end; i++) {
            String d = DISTRIBUTIONS[i],
                    title = label("dist." + d),
                    a = d + (i < 9 ? "pdf" : "pmf");
            line(
                    "§f" + title,
                    gap(col1 - width(title)),
                    fn(a),
                    gap(col2 - width(a)),
                    fn(d + "cdf"));
        }
    }

    private static final Map<String, FunctionInfo> FUNCTIONS = new LinkedHashMap<>();

    private static final class FunctionInfo {
        final int chapter, section;
        final String params, related;
        final String[] examples;

        FunctionInfo(int chapter, int section, String params, String related, String[] examples) {
            this.chapter = chapter;
            this.section = section;
            this.params = params;
            this.related = related;
            this.examples = examples;
        }
    }

    // Each example is evaluated in an isolated environment when its page is requested.
    private static void group(
            int page, int section, String params, String related, String... samples) {
        for (String sample : samples) {
            String name = sample.substring(0, sample.indexOf('('));
            FUNCTIONS.put(
                    name, new FunctionInfo(page, section, params, related, sample.split(" ")));
        }
    }

    static {
        group(2, 3, "items", "item stack", "item(100) item(100,16)", "stack(100) stack(100,16)");
        group(3, 3, "x", "sq sqrt cb cbrt pow", "sq(3)", "sqrt(81)", "cb(3)", "cbrt(-8)");
        group(3, 3, "power", "sq cb sqrt log", "pow(2,5)");
        group(3, 3, "x", "ln log pow", "exp(1)");
        group(3, 4, "x", "floor ceil trunc round", "floor(-1.2)", "ceil(-1.2)", "trunc(-1.2)");
        group(3, 4, "round", "floor ceil trunc", "round(1.234,2) round(2.6)");
        group(3, 4, "x", "abs sign", "abs(-5)", "sign(-5)");
        group(4, 1, "log", "ln lg lb exp", "log(100) log10 log(1000,10) log(8,2)");
        group(4, 1, "positive", "ln lg lb log exp", "ln(e)", "lg(100)", "lb(8)");
        group(4, 2, "angle", "sin cos tan asin acos atan", "sin(30deg)", "cos(0rad)", "tan(45deg)");
        group(4, 2, "x", "asin acos atan atan2", "asin(0.5)", "acos(0)", "atan(1)");
        group(4, 2, "xy", "atan asin acos", "atan2(1,1)");
        group(
                4,
                3,
                "x",
                "sinh cosh tanh asinh acosh atanh",
                "sinh(1)",
                "cosh(0)",
                "tanh(1)",
                "asinh(1)",
                "acosh(2)",
                "atanh(0.5)");
        group(4, 4, "many", "min max clamp hypot", "min(4,1,7)", "max(4,1,7)", "hypot(3,4)");
        group(4, 4, "integers", "gcd lcm mod", "gcd(12,18)", "lcm(12,18)");
        group(4, 4, "bounds", "min max", "clamp(9,0,5)");
        group(4, 4, "mod", "gcd lcm", "mod(7,3)");
        group(4, 4, "factorial", "pow", "factorial(5) 5!");
        String[] values = {
            "0,0,1",
            "1,0,1",
            "1,2",
            "0.5,0,1",
            "2,3,1",
            "2,4",
            "1,10",
            "1,4,6",
            "0.5,2,3",
            "1,2,0.5",
            "2,3",
            "2,20,5,6"
        };
        for (int i = 0; i < DISTRIBUTIONS.length; i++) {
            String d = DISTRIBUTIONS[i],
                    a = d + (i < 9 ? "pdf" : "pmf"),
                    b = d + "cdf",
                    args = "(" + values[i] + ")";
            group(5, i < 9 ? 1 : 2, d, a + " " + b, a + args, b + args);
        }
    }

    private void details(String name) {
        FunctionInfo info = FUNCTIONS.get(name);
        if (info == null) {
            line("§e" + Builtins.help(name));
            return;
        }
        chapter = info.chapter;
        accent = color(chapter);
        nested = true;
        int section = info.section;
        path = chapter + "." + section;
        String trail =
                "0"
                        + chapter
                        + "  "
                        + title(chapter)
                        + " > "
                        + path
                        + "  "
                        + label(SECTIONS[chapter - 1][section - 1])
                        + " > "
                        + name;
        header(width(trail) < room - 50 ? trail : path + "  " + name, 0);
        section("usage_title");
        line("§f" + tr("function." + name));
        line("§b" + Builtins.usage(name));
        line("§e" + label("args_title") + "   §f" + label("args." + info.params));
        section("examples");
        Engine demo =
                new Engine(
                        new Env(),
                        ctx.config.mode(),
                        ctx.config.decimalDigits,
                        new UserFunctions());
        for (String sample : info.examples) {
            String value;
            try {
                value = demo.evaluate(sample).primary();
            } catch (CalcException e) {
                value = e.getMessage();
            }
            line("   ", fill("§f" + sample, cmd + " " + sample), "   §f→   §a" + value);
        }
        if (name.equals("binompmf")) line("§f" + label("binomial_note"));
        List<Object> links = new ArrayList<>();
        section("related");
        for (String sibling : info.related.split(" "))
            if (!sibling.equals(name)) {
                links.add("   ");
                links.add(fn(sibling));
            }
        line(links.toArray());
        back(info.chapter);
    }
}
