package ca.calctool.command;

import static ca.calctool.Lang.tr;

import ca.calctool.config.Config;
import ca.calctool.math.Builtins;
import ca.calctool.math.CalcException;
import ca.calctool.math.Engine;
import ca.calctool.math.Env;
import ca.calctool.math.InventoryText;
import ca.calctool.math.NumberTheory;
import ca.calctool.math.Testcases;
import ca.calctool.math.UserFunctions;
import ca.calctool.math.Value;
import ca.calctool.text.Shortcuts;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * {@code /c} 命令。
 *
 * <p>这一层不碰 Minecraft：参数是纯文本，输出是若干行带 {@code §} 颜色码的字符串，
 * 游戏里再由聊天层逐行发出去。
 */
public final class Commands {

    /** 命令前缀，注册到 Brigadier 时用。 */
    public static final String NAME = "c";

    /** 子命令（也是补全列表）。 */
    public static final String[] KEYWORDS = UserFunctions.SUBCOMMANDS.toArray(new String[0]);

    public static boolean isKeyword(String word) {
        for (String keyword : KEYWORDS) {
            if (keyword.equals(word)) {
                return true;
            }
        }
        return false;
    }

    /** 一次分派的结果。 */
    public static final class Reply {
        /** false 表示不是本模组的命令，交给服务端。 */
        public final boolean handled;

        public final List<String> lines;

        /** 非 null = 这条回复要作为普通聊天消息发给别人（{@code /c … @a}），逐行一条。 */
        public final List<String> broadcast;

        /** Private messages must never be passed to the public chat sender. */
        public final List<String> whispers;

        /** 行号 → 该行里可以点击复制的子串（按出现顺序）；只影响客户端显示。 */
        public final Map<Integer, List<String>> copies = new LinkedHashMap<Integer, List<String>>();

        /** Styled help rows share the same plain text as the standalone command API. */
        public final Map<Integer, List<HelpBook.Part>> parts = new LinkedHashMap<>();

        private Reply(boolean handled, List<String> lines, List<String> broadcast) {
            this(handled, lines, broadcast, null);
        }

        private Reply(
                boolean handled,
                List<String> lines,
                List<String> broadcast,
                List<String> whispers) {
            this.whispers = whispers;
            this.handled = handled;
            this.lines = lines;
            this.broadcast = broadcast;
        }

        /** 标记第 {@code line} 行里这些子串可以点击复制。 */
        public Reply copy(int line, String... texts) {
            if (texts == null) {
                return this;
            }
            List<String> out = new ArrayList<String>(texts.length);
            for (String text : texts) {
                if (text != null && !text.isEmpty()) {
                    out.add(text);
                }
            }
            if (!out.isEmpty()) {
                copies.put(line, out);
            }
            return this;
        }

        public static Reply no() {
            return new Reply(false, new ArrayList<String>(0), null);
        }

        public static Reply of(String... lines) {
            List<String> out = new ArrayList<String>(lines.length);
            for (String line : lines) {
                if (line != null && !line.isEmpty()) {
                    out.add(line);
                }
            }
            return new Reply(true, out, null);
        }

        public static Reply of(List<String> lines) {
            return new Reply(true, lines, null);
        }

        Reply withBroadcast(List<String> texts) {
            return withDelivery(texts, null);
        }

        Reply withWhispers(String player, List<String> texts) {
            List<String> commands = new ArrayList<>();
            for (String text : texts) commands.add("msg " + player + " " + text);
            return withDelivery(null, commands);
        }

        private Reply withDelivery(List<String> texts, List<String> commands) {
            Reply out = new Reply(handled, lines, texts, commands);
            out.copies.putAll(copies);
            out.parts.putAll(parts);
            return out;
        }

        Reply withBroadcast(String text) {
            List<String> texts = new ArrayList<String>(1);
            if (text != null && !text.isEmpty()) {
                texts.add(text);
            }
            return withBroadcast(texts);
        }

        /** 多行文本按 {@code \n} 拆开。 */
        public static Reply ofText(String text) {
            List<String> out = new ArrayList<String>();
            if (text != null) {
                for (String line : text.split("\n", -1)) {
                    if (!line.isEmpty()) {
                        out.add(line);
                    }
                }
            }
            return new Reply(true, out, null);
        }
    }

    /** 命令层依赖的运行时状态，游戏里由模组入口创建一次。 */
    public static final class Context {
        public final Env env;
        public final UserFunctions functions;
        public final Path configFile;
        public final Consumer<String> log;
        public Config config;

        /** 游戏内由兼容层注入；纯测试里可以是 {@code null}。 */
        public Shortcuts.World world;

        private java.lang.ref.WeakReference<Object> connection =
                new java.lang.ref.WeakReference<>(null);
        private final java.util.Set<String> notified = new java.util.HashSet<>();

        public void warnConflicts(Consumer<String> sink) {
            List<String> conflicts = functions.takeConflicts();
            if (conflicts.isEmpty()) return;
            Object session = world == null ? null : world.sessionIdentity();
            if (connection.get() != session) {
                notified.clear();
                connection = new java.lang.ref.WeakReference<>(session);
            }
            for (String name : conflicts)
                if (notified.add(name))
                    sink.accept(tr("command.conflict", name, Config.FUNCTIONS_FILE));
        }

        /** 本次 {@code /c … @a} 要求把结果发到聊天（由 {@link #handle} 临时置位）。 */
        public boolean broadcastWanted;

        public HelpBook.Metrics metrics = new HelpBook.Metrics() {};

        public Context(
                Env env,
                Config config,
                UserFunctions functions,
                Path configFile,
                Consumer<String> log) {
            this.env = env;
            this.config = config;
            this.functions = functions;
            this.configFile = configFile;
            this.log = log;
        }

        public Engine engine() {
            return new Engine(env, config.mode(), config.decimalDigits, functions);
        }

        /** @return 保存失败的提示，成功返回 null */
        public String save(String name, UserFunctions.Function value) {
            try {
                if (name != null) config.saveDefinition(name, value, functions);
                else config.saveBase();
                return null;
            } catch (IOException e) {
                return e.getMessage();
            }
        }
    }

    private Commands() {}

    public static boolean matches(String message) {
        String t = message == null ? "" : message.trim();
        return t.equals("/" + NAME) || t.startsWith("/" + NAME + " ");
    }

    /** @return 命令体（{@code /c} 之后的文本）；不是本模组的命令返回 null */
    public static String bodyOf(String message) {
        String t = message == null ? "" : message.trim();
        if (t.equals("/" + NAME)) {
            return "";
        }
        if (t.startsWith("/" + NAME + " ")) {
            return t.substring(NAME.length() + 2).trim();
        }
        return null;
    }

    public static Reply handle(String message, Context ctx) {
        String body = bodyOf(message);
        if (body == null) {
            return Reply.no();
        }
        body = body.trim();
        boolean toChat = body.toLowerCase(Locale.ROOT).endsWith("@a");
        if (toChat) {
            body = body.substring(0, body.length() - 2).trim();
        }
        if (body.isEmpty()) {
            return toChat ? Reply.of(tr("command.broadcast_empty")) : help("", ctx);
        }
        ctx.broadcastWanted = toChat;
        Reply reply;
        try {
            reply = route(body, ctx);
        } finally {
            ctx.broadcastWanted = false;
        }
        ctx.warnConflicts(reply.lines::add);
        if (toChat && reply.handled && reply.broadcast == null) {
            reply.lines.add(tr("command.no_broadcast"));
        }
        return reply;
    }

    private static Reply route(String body, Context ctx) {
        String head = firstWord(body);
        String rest = body.substring(head.length()).trim();
        String key = head.toLowerCase(Locale.ROOT);
        if (UserFunctions.isCommand(key)) ctx.functions.invoked(key);
        if (key.equals("here") || key.equals("look")) return PositionCommand.run(key, rest, ctx);
        if (key.equals("def")) {
            return def(rest, ctx);
        }
        if (key.equals("del")) {
            return del(rest, ctx);
        }
        if (key.equals("listcustom")) {
            return listcustom(rest, ctx);
        }
        if (key.equals("listnative") || key.equals("listbase")) {
            return listnative();
        }
        if (key.equals("signal")) {
            return signal(rest, ctx);
        }
        if (key.equals("signallist")) {
            return signallist(rest, ctx);
        }
        if (key.equals("config")) {
            return config(rest, ctx);
        }
        if (key.equals("reload")) {
            return reload(ctx);
        }
        if (key.equals("help") || key.equals("?")) {
            return help(rest, ctx);
        }
        if (key.equals("testcases")) {
            return Reply.ofText(Testcases.runAll());
        }
        if (key.equals("factor")) {
            return numberTheory(rest, ctx);
        }
        Optional<Shortcuts.Token> shortcut = plainShortcut(body);
        if (shortcut.isPresent()) {
            return shortcut(shortcut.get(), ctx);
        }
        return call(body, ctx);
    }

    // ------------------------------------------------------------ 快捷命令

    /** {@code /c ~~} 这类不带位数、不带 * / 的快捷。 */
    private static Optional<Shortcuts.Token> plainShortcut(String body) {
        Optional<Shortcuts.Token> token = Shortcuts.parse(body);
        if (!token.isPresent()) {
            return Optional.empty();
        }
        Shortcuts.Token t = token.get();
        if (t.digits != 0 || t.hasScale()) {
            return Optional.empty();
        }
        return token;
    }

    private static Reply shortcut(Shortcuts.Token token, Context ctx) {
        if (ctx.world == null) {
            return Reply.of(tr("command.world_needed"));
        }
        Optional<String> rendered = Shortcuts.render(token, ctx.world);
        if (!rendered.isPresent()) {
            return Reply.of(tr("command.no_target"));
        }
        return Reply.of("§f" + rendered.get());
    }

    // ------------------------------------------------------------ def / fn

    private static Reply def(String rest, Context ctx) {
        if (rest.isEmpty()) {
            return Reply.of(tr("command.def.usage"));
        }
        String name;
        String[] params;
        String expr;
        int paren = rest.indexOf('(');
        if (paren > 0 && (indexOfSpace(rest) < 0 || paren < indexOfSpace(rest))) {
            int close = rest.indexOf(')', paren);
            if (close < 0) {
                return Reply.of(tr("command.def.parenthesis"));
            }
            name = rest.substring(0, paren).trim();
            String paramText = rest.substring(paren + 1, close).trim();
            params = paramText.isEmpty() ? new String[0] : paramText.split(",", -1);
            for (int i = 0; i < params.length; i++) {
                params[i] = params[i].trim();
            }
            expr = rest.substring(close + 1).trim();
        } else {
            int sp = indexOfSpace(rest);
            if (sp < 0) {
                return Reply.of(tr("command.def.expression"));
            }
            name = rest.substring(0, sp);
            params = new String[0];
            expr = rest.substring(sp + 1).trim();
        }
        if (name.isEmpty()) {
            return Reply.of(tr("command.def.name"));
        }
        boolean hadName = ctx.functions.has(name);
        boolean existed = ctx.functions.hasArity(name, params.length);
        try {
            UserFunctions.Function f = ctx.functions.define(name, params, expr);
            StringBuilder sb = new StringBuilder();
            sb.append(tr("command.def.success", f.signature()));
            if (existed) {
                sb.append(tr("command.def.replaced"));
            } else if (hadName) {
                sb.append(tr("command.def.overload", name, ctx.functions.overloads(name).size()));
            }
            sb.append(tr("command.def.total", ctx.functions.size()));
            String problem = ctx.save(name, f);
            if (problem != null) {
                sb.append('\n').append(tr("command.save_failed", problem));
            }

            return Reply.ofText(sb.toString());
        } catch (CalcException e) {
            return Reply.of("§c" + e.getMessage());
        }
    }

    private static Reply del(String rest, Context ctx) {
        String name = rest.trim();
        if (name.isEmpty()) {
            return Reply.of(tr("command.del.usage"));
        }
        int sp = indexOfSpace(name);
        if (sp > 0) {
            name = name.substring(0, sp);
        }
        int removed = ctx.functions.delete(name);
        if (removed == 0) {
            return Reply.of(tr("command.del.missing", name));
        }
        String problem = ctx.save(name, null);
        String done =
                removed > 1 ? tr("command.del.many", name, removed) : tr("command.del.one", name);
        if (problem != null) {
            return Reply.of(done, tr("command.save_failed", problem));
        }
        return Reply.of(done);
    }

    private static Reply listcustom(String arg, Context ctx) {
        int page = 1,
                pageSize = 20,
                pages = Math.max(1, (ctx.functions.size() + pageSize - 1) / pageSize);
        try {
            if (!arg.isEmpty()) page = Integer.parseInt(arg);
        } catch (NumberFormatException e) {
            page = 0;
        }
        if (page < 1 || page > pages) return Reply.of(tr("command.list.usage", pages));
        List<String> lines = new ArrayList<String>();
        lines.add(
                tr("command.list.count", ctx.functions.size())
                        + (pages > 1 ? tr("command.list.page", page, pages) : ""));
        if (ctx.functions.size() == 0) {
            lines.add(tr("command.list.empty"));
        }
        int index = 0;
        for (UserFunctions.Function f : ctx.functions.all()) {
            if (index >= page * pageSize) break;
            if (index++ < (page - 1) * pageSize) continue;
            lines.add("§7" + f.signature() + " §f= §f" + f.body);
        }
        return Reply.of(lines);
    }

    private static Reply listnative() {
        List<String> lines = new ArrayList<String>();
        lines.add(tr("command.native.count", Builtins.functionNames().size()));
        lines.add(tr("command.native.powers"));
        lines.add(tr("command.native.trig"));
        lines.add(tr("command.native.hyperbolic"));
        lines.add(tr("command.native.round"));
        lines.add(tr("command.native.compare"));
        lines.add(tr("command.native.probability"));
        lines.add(tr("command.native.cdf"));
        lines.add(tr("command.native.discrete"));
        lines.add(tr("command.native.items"));
        lines.add(tr("command.native.constants"));
        return Reply.of(lines);
    }

    // ------------------------------------------------------------ factor

    /**
     * {@code /c factor}：输入先当表达式求值，必须是 2..Long.MAX（64 位正整数）。
     * 与数值体系独立：不算 Tab、不进 {@code ans}、不进预览。质数会在结果里直接说明。
     */
    private static Reply numberTheory(String rest, Context ctx) {
        if (rest.isEmpty()) {
            return Reply.of(tr("command.factor.usage"));
        }
        try {
            Value v = ctx.engine().evaluate(rest).value;
            if (!v.isExact() || !v.asExact().isInteger()) {
                return Reply.of(tr("command.factor.integer"));
            }
            BigInteger n = v.asExact().numerator();
            if (n.compareTo(BigInteger.valueOf(2)) < 0 || n.compareTo(NumberTheory.MAX) > 0) {
                return Reply.of(tr("command.factor.range"));
            }
            String[] line = NumberTheory.factorLine(n, NumberTheory.deadline());
            Reply reply = Reply.of(line[0]).copy(0, line[1]);
            return ctx.broadcastWanted ? reply.withBroadcast(plain(line[0])) : reply;
        } catch (CalcException e) {
            return Reply.of("§c" + e.getMessage());
        }
    }

    // ------------------------------------------------------------ signal / signallist

    /** {@code /c signal <信号> [槽位] [堆叠]}：信号 → 物品数；信号 &gt; 15 时按溢出算。 */
    private static Reply signal(String rest, Context ctx) {
        String[] parts = rest.trim().isEmpty() ? new String[0] : rest.trim().split("\\s+");
        if (parts.length == 0) {
            return Reply.of(tr("command.signal.usage"));
        }
        int signal;
        try {
            signal = Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return Reply.of(tr("command.signal.integer"));
        }
        if (signal < 0) {
            return Reply.of(tr("command.signal.negative"));
        }
        int slots = -1;
        if (parts.length >= 2) {
            try {
                slots = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                return Reply.of(tr("command.slots.integer"));
            }
            if (slots < 1 || slots > 54) {
                return Reply.of(tr("command.slots.range"));
            }
        }
        int m = InventoryText.DEFAULT_STACK;
        if (parts.length >= 3) {
            try {
                m = Integer.parseInt(parts[2]);
            } catch (NumberFormatException e) {
                return Reply.of(tr("command.stack.integer"));
            }
            if (m < 1 || m > InventoryText.MAX_STACK) {
                return Reply.of(tr("command.stack.range", InventoryText.MAX_STACK));
            }
        }
        List<String[]> rows = new ArrayList<String[]>();
        if (slots > 0) {
            rows.add(signalLine(tr("signal.container"), slots, signal, m));
        } else {
            for (Config.Preset preset : ctx.config.presets) {
                rows.add(signalLine(preset.displayLabel(), preset.slots, signal, m));
            }
        }
        List<String> lines = new ArrayList<String>();
        String head =
                signal > 15 ? tr("signal.overflow", signal, m) : tr("signal.normal", signal, m);
        lines.add(head);
        for (String[] row : rows) {
            lines.add(row[0]);
        }
        Reply reply = Reply.of(lines);
        for (int i = 0; i < rows.size(); i++) {
            String[] row = rows.get(i);
            if (row.length > 2) {
                reply.copy(i + 1, row[1], row[2]);
            } else {
                reply.copy(i + 1, row[1]);
            }
        }
        return withBroadcast(reply, lines, ctx);
    }

    /** 返回 {整行, 下界, 上界}；上下界相同时只有两个元素。 */
    private static String[] signalLine(String label, int slots, int signal, int m) {
        long capacity = (long) slots * m;
        if (signal > 15) {
            long low = ceilDiv((signal - 1L) * capacity, 14);
            long high = ceilDiv(signal * capacity, 14) - 1;
            if (high < low) {
                high = low;
            }
            StringBuilder detail =
                    new StringBuilder(InventoryText.signalOverflow(BigInteger.valueOf(low), m));
            if (low != high) {
                detail.append('~')
                        .append(InventoryText.signalOverflow(BigInteger.valueOf(high), m));
            }
            String range = low == high ? String.valueOf(low) : low + "~" + high;
            String line = tr("signal.range", pad(label, slots), range, detail);
            return low == high
                    ? new String[] {line, range}
                    : new String[] {line, String.valueOf(low), String.valueOf(high)};
        }
        long min = minItems(slots, signal, m);
        long max = maxItems(slots, signal, m);
        StringBuilder detail =
                new StringBuilder(InventoryText.signalChest(BigInteger.valueOf(min), m));
        if (min != max) {
            detail.append('~').append(InventoryText.signalChest(BigInteger.valueOf(max), m));
        }
        String range = min == max ? String.valueOf(min) : min + "~" + max;
        String line = tr("signal.range", pad(label, slots), range, detail);
        return min == max
                ? new String[] {line, range}
                : new String[] {line, String.valueOf(min), String.valueOf(max)};
    }

    /** {@code /c signallist <槽位> [堆叠]}：1–15 每级最少物品数。 */
    private static Reply signallist(String rest, Context ctx) {
        String[] parts = rest.trim().isEmpty() ? new String[0] : rest.trim().split("\\s+");
        if (parts.length == 0) {
            return Reply.of(tr("command.signallist.usage"));
        }
        int slots;
        try {
            slots = Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return Reply.of(tr("command.slots.integer"));
        }
        if (slots < 1 || slots > 54) {
            return Reply.of(tr("command.slots.range"));
        }
        int m = InventoryText.DEFAULT_STACK;
        if (parts.length >= 2) {
            try {
                m = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                return Reply.of(tr("command.stack.integer"));
            }
            if (m < 1 || m > InventoryText.MAX_STACK) {
                return Reply.of(tr("command.stack.range", InventoryText.MAX_STACK));
            }
        }
        long capacity = (long) slots * m;
        List<String> lines = new ArrayList<String>();
        lines.add(tr("command.signallist.header", slots, m, capacity));
        double avg = capacity / 14.0;
        long avgCeil = (long) Math.ceil(avg - 1e-9);
        lines.add(
                tr(
                        "command.signallist.average",
                        trimNumber(avg),
                        InventoryText.signalChest(BigInteger.valueOf(avgCeil), m)));

        for (int s = 1; s <= 15; s++) {
            long min = minItems(slots, s, m);
            lines.add(
                    tr(
                            "command.signallist.level",
                            s,
                            min,
                            InventoryText.signalChest(BigInteger.valueOf(min), m)));
        }
        Reply reply = Reply.of(lines).copy(0, String.valueOf(capacity)).copy(1, trimNumber(avg));
        for (int s = 1; s <= 15; s++) {
            reply.copy(s + 1, String.valueOf(minItems(slots, s, m)));
        }
        return withBroadcast(reply, lines, ctx);
    }

    private static Reply withBroadcast(Reply reply, List<String> lines, Context ctx) {
        if (!ctx.broadcastWanted) {
            return reply;
        }
        List<String> texts = new ArrayList<String>(lines.size());
        for (String line : lines) {
            String text = plain(line);
            if (!text.isEmpty()) {
                texts.add(text);
            }
        }
        return reply.withBroadcast(texts);
    }

    static long minItems(int slots, int signal, int m) {
        long capacity = (long) slots * m;
        if (signal <= 0) {
            return 0;
        }
        if (signal == 1) {
            return 1;
        }
        if (signal >= 15) {
            return capacity;
        }
        return ceilDiv((signal - 1L) * capacity, 14);
    }

    static long maxItems(int slots, int signal, int m) {
        long capacity = (long) slots * m;
        if (signal <= 0) {
            return 0;
        }
        if (signal >= 15) {
            return capacity;
        }
        return ceilDiv((long) signal * capacity, 14) - 1;
    }

    private static long ceilDiv(long a, long b) {
        return (a + b - 1) / b;
    }

    private static String trimNumber(double v) {
        String s = String.format(java.util.Locale.ROOT, "%.2f", v);
        while (s.endsWith("0")) {
            s = s.substring(0, s.length() - 1);
        }
        if (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String pad(String label, int slots) {
        String s = tr("command.signal.label", label, slots);
        int width = 0;
        for (int i = 0; i < s.length(); i++) {
            width += s.charAt(i) > 0x2E7F ? 2 : 1;
        }
        StringBuilder sb = new StringBuilder(s);
        for (int i = width; i < 22; i++) {
            sb.append(' ');
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ config / reload

    private static Reply config(String rest, Context ctx) {
        if (rest.isEmpty()) {
            List<String> lines = new ArrayList<String>();
            lines.add(
                    tr(
                            "command.config.paths",
                            ctx.configFile,
                            Config.functionsPath(ctx.configFile)));
            lines.add("§7decimal_digits §f" + ctx.config.decimalDigits);
            lines.add("§7fraction_limit §f" + ctx.config.fractionLimit());
            lines.add("§7angle_mode §f" + ctx.config.angleMode);
            lines.add("§7dimension_mode §f" + ctx.config.dimensionMode);
            lines.add("§7short_command §f" + ctx.config.shortCommand);
            lines.add("§7display_above §f" + ctx.config.displayAbove);
            lines.add(tr("command.config.presets", ctx.config.presets.size()));
            lines.add(tr("command.config.functions", ctx.functions.size()));
            return Reply.of(lines);
        }
        String[] parts = rest.split("\\s+");
        if (parts.length == 1) {
            return Reply.of(describe(parts[0].toLowerCase(Locale.ROOT), ctx));
        }
        if (parts.length != 2) {
            return Reply.of(tr("command.config.usage"));
        }
        String key = parts[0].toLowerCase(Locale.ROOT);
        String value = parts[1];
        if (key.equals("decimal_digits")) {
            int n;
            try {
                n = Integer.parseInt(value);
            } catch (NumberFormatException e) {
                return Reply.of(tr("command.config.digits"));
            }
            if (n < Config.DIGITS_MIN || n > Config.DIGITS_MAX) {
                return Reply.of(tr("command.config.digits"));
            }
            ctx.config.decimalDigits = n;
        } else if (key.equals("fraction_limit") || key.equals("exact_digits")) {
            int limit = -1;
            if (!value.equalsIgnoreCase("int64")) {
                if (!value.matches("(digits:)?([0-9]|1[0-9])"))
                    return Reply.of(tr("command.config.limit"));
                limit = Integer.parseInt(value.substring(value.indexOf(':') + 1));
            }
            ctx.config.exactDigits = limit;
            ca.calctool.math.Limits.setExactDigits(limit);
        } else if (key.equals("angle_mode")) {
            String v = value.toLowerCase(Locale.ROOT);
            if (!v.equals("auto") && !v.equals("deg") && !v.equals("rad")) {
                return Reply.of(tr("command.config.angle"));
            }
            ctx.config.angleMode = v;
        } else if (key.equals("dimension_mode")) {
            String v = value.toLowerCase(Locale.ROOT);
            if (!Config.validDimensionMode(v)) return Reply.of(tr("command.config.dimension"));
            ctx.config.dimensionMode = v;
        } else if (key.equals("short_command")) {
            if (!value.matches("(?i)true|false")) return Reply.of(tr("command.config.alias"));
            ctx.config.shortCommand = Boolean.parseBoolean(value);
        } else if (key.equals("display_above")) {
            if (value.equalsIgnoreCase("true")
                    || value.equalsIgnoreCase("on")
                    || value.equals("1")) {
                ctx.config.displayAbove = true;
            } else if (value.equalsIgnoreCase("false")
                    || value.equalsIgnoreCase("off")
                    || value.equals("0")) {
                ctx.config.displayAbove = false;
            } else {
                return Reply.of(tr("command.config.display"));
            }
        } else {
            return Reply.of(tr("command.config.unknown", key));
        }
        String problem = ctx.save(null, null);
        if (problem != null) {
            return Reply.of(
                    tr("command.config.set", key, value), tr("command.save_failed", problem));
        }
        return Reply.of(tr("command.config.set", key, value));
    }

    /** 只给项名不给值：告诉用户这项是干什么的、默认多少、现在多少。 */
    private static String describe(String key, Context ctx) {
        if (key.equals("decimal_digits")) {
            return tr("command.describe.digits", ctx.config.decimalDigits);
        }
        if (key.equals("exact_digits") || key.equals("fraction_limit")) {
            return tr("command.describe.limit", ctx.config.fractionLimit());
        }
        if (key.equals("angle_mode")) {
            return tr("command.describe.angle", ctx.config.angleMode);
        }
        if (key.equals("dimension_mode"))
            return tr("command.describe.dimension", ctx.config.dimensionMode);
        if (key.equals("short_command"))
            return tr("command.describe.alias", ctx.config.shortCommand);
        if (key.equals("display_above")) {
            return tr("command.describe.display", ctx.config.displayAbove);
        }
        if (key.equals("signal_presets")) {
            return tr("command.describe.presets", ctx.config.presets.size());
        }
        if (key.equals("user_functions")) {
            return tr("command.describe.functions", ctx.functions.size());
        }
        return tr("command.describe.unknown", key);
    }

    private static Reply reload(Context ctx) {
        List<String> warnings = new ArrayList<String>();
        ctx.warnConflicts(warnings::add);
        ctx.functions.clear();
        Config loaded =
                Config.load(
                        ctx.configFile,
                        ctx.functions,
                        new Consumer<String>() {
                            @Override
                            public void accept(String line) {
                                warnings.add("§7" + line);
                            }
                        });
        ctx.config = loaded;
        List<String> lines = new ArrayList<String>();
        lines.add(tr("command.reload.success", ctx.functions.size()));
        int shown = Math.min(10, warnings.size());
        lines.addAll(warnings.subList(0, shown));
        if (shown < warnings.size())
            lines.add(tr("command.reload.more", (warnings.size() - shown)));
        return Reply.of(lines);
    }

    // ------------------------------------------------------------ 默认：调用函数 / 求值

    /** Used by Enter, preview and Shift+Tab. Keep explicit calls and variable expressions intact. */
    public static String expression(String body, UserFunctions functions) {
        String head = firstWord(body);
        if (!functions.has(head) && !Builtins.isFunction(head)) return body;
        String rest = body.substring(head.length()).trim();
        if (rest.isEmpty()) return functions.isZeroArg(head) ? body : head + "()";
        if (rest.startsWith("(")
                || (functions.isZeroArg(head) && "+-*/%^!".indexOf(rest.charAt(0)) >= 0))
            return body;
        // Shorthand calls keep whitespace as an argument separator outside parentheses.
        StringBuilder expr = new StringBuilder(head).append('(');
        int depth = 0;
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (c == '(' || c == '[') depth++;
            if (c == ')' || c == ']') depth--;
            if (depth == 0 && Character.isWhitespace(c)) {
                expr.append(',');
                while (i + 1 < rest.length() && Character.isWhitespace(rest.charAt(i + 1))) i++;
            } else expr.append(c);
        }
        return expr.append(')').toString();
    }

    private static Reply call(String body, Context ctx) {
        String expr = expression(body, ctx.functions);
        String shown = ctx.functions.has(firstWord(body)) ? body : expr;
        try {
            return calcReply(shown, ctx.engine().evaluateAndRemember(expr), ctx);
        } catch (CalcException e) {
            if (e.kind() == CalcException.Kind.HELP) {
                return Reply.of("§e" + e.getMessage());
            }
            List<String> lines = new ArrayList<String>();
            lines.add("§f" + shown);
            lines.add("§c" + e.getMessage());
            return Reply.of(lines).copy(0, shown);
        }
    }

    /** 先回显原式，再给 {@code = 结果}。 */
    private static Reply calcReply(String shown, Engine.Result result, Context ctx) {
        List<String> lines = new ArrayList<String>();
        lines.add("§f" + shown);
        lines.add("§e= §f" + result.primary());
        Reply reply = Reply.of(lines).copy(0, shown).copy(1, result.primary());
        if (result.hasFraction()) {
            lines.add(tr("command.fraction", result.fraction));
            reply.copy(2, result.fraction);
        }
        return ctx.broadcastWanted ? reply.withBroadcast(shown + " = " + result.primary()) : reply;
    }

    // ------------------------------------------------------------ help

    public static int helpPageCount() {
        return HelpBook.count();
    }

    private static Reply help(String query, Context ctx) {
        return HelpBook.open(query, ctx);
    }

    // ------------------------------------------------------------ 小工具

    /** 去掉 {@code §x} 颜色码，得到能直接发到聊天的纯文本。 */
    private static String plain(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u00a7' && i + 1 < s.length()) {
                i++;
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    private static String firstWord(String s) {
        int sp = indexOfSpace(s);
        return sp < 0 ? s : s.substring(0, sp);
    }

    private static int indexOfSpace(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == ' ' || s.charAt(i) == '\t') {
                return i;
            }
        }
        return -1;
    }
}
