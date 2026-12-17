// SPDX-License-Identifier: MPL-2.0

package ca.calctool.config;

import static ca.calctool.Lang.tr;

import ca.calctool.math.Engine;
import ca.calctool.math.Limits;
import ca.calctool.math.UserFunctions;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 两个配置文件：
 * <ul>
 *   <li>{@code calctool-base.json}——基本参数与信号预设；</li>
 *   <li>{@code calctool-functions.txt}——用户函数，一行一条 {@code /c def} 命令，可手写。</li>
 * </ul>
 *
 * <p>读坏了不报错给玩家：用默认值覆盖，只写日志——配置文件坏掉不该让模组用不了。
 */
public final class Config {

    /** 基本参数文件名（放在 {@code .minecraft/config/} 下）。 */
    public static final String BASE_FILE = "calctool-base.json";

    /** 用户函数文件名。 */
    public static final String FUNCTIONS_FILE = "calctool-functions.txt";

    /** 旧版单文件配置，存在时自动迁移。 */
    public static final String LEGACY_FILE = "chatcalc.json";

    public static final int DIGITS_MIN = 1;
    public static final int DIGITS_MAX = 15;
    public static final int DEFAULT_DIGITS = 12;

    /** 输出固定小数位，1–15。 */
    public int decimalDigits = DEFAULT_DIGITS;

    /** {@code auto} / {@code deg} / {@code rad}。 */
    public String angleMode = "auto";

    /** 聊天框上方实时预览。 */
    public boolean displayAbove = true;

    public boolean shortCommand = true;
    public String dimensionMode = "auto";

    public static boolean validDimensionMode(String mode) {
        return "auto".equals(mode) || "both".equals(mode) || "off".equals(mode);
    }

    private final Map<String, Object> preserved = new LinkedHashMap<>();

    /** 精确阈值：非整数的分子/分母超过 10^n 就降级 double。 */
    public int exactDigits = -1;

    public String fractionLimit() {
        return exactDigits < 0 ? "int64" : "digits:" + exactDigits;
    }

    /** 信号强度预设。 */
    public final List<Preset> presets = new ArrayList<Preset>();

    private Path baseFile;
    private Path functionsFile;

    public static final class Preset {
        public final String label;
        public final int slots;

        public Preset(String label, int slots) {
            this.label = label;
            this.slots = slots;
        }

        /** Old installations stored default names in Chinese. Keep custom labels literal. */
        public String displayLabel() {
            if (label.equals("calctool.preset.pot") || (slots == 1 && label.equals("陶罐")))
                return tr("preset.pot");
            if (label.equals("calctool.preset.furnace") || (slots == 3 && label.equals("炉子")))
                return tr("preset.furnace");
            if (label.equals("calctool.preset.hopper") || (slots == 5 && label.equals("漏斗/酿造台")))
                return tr("preset.hopper");
            if (label.equals("calctool.preset.dropper") || (slots == 9 && label.equals("投掷器")))
                return tr("preset.dropper");
            if (label.equals("calctool.preset.chest") || (slots == 27 && label.equals("箱子/盒子")))
                return tr("preset.chest");
            if (label.equals("calctool.preset.double_chest")
                    || (slots == 54 && label.equals("大箱子"))) return tr("preset.double_chest");
            return label;
        }
    }

    public static Config defaults() {
        Config c = new Config();
        c.presets.add(new Preset("calctool.preset.pot", 1));
        c.presets.add(new Preset("calctool.preset.furnace", 3));
        c.presets.add(new Preset("calctool.preset.hopper", 5));
        c.presets.add(new Preset("calctool.preset.dropper", 9));
        c.presets.add(new Preset("calctool.preset.chest", 27));
        c.presets.add(new Preset("calctool.preset.double_chest", 54));
        return c;
    }

    /** 旧默认标签 → 新默认标签，避免老配置里留着过时的名字。 */
    private static void migratePresetLabels(List<Preset> presets) {
        Map<String, String> renamed = new LinkedHashMap<String, String>();
        renamed.put("熔炉/高炉/烟熏炉", "炉子");
        renamed.put("发射器/投掷器", "投掷器");
        renamed.put("箱子/木桶/潜影盒", "箱子/盒子");
        List<Preset> copy = new ArrayList<Preset>(presets);
        presets.clear();
        for (Preset p : copy) {
            String to = renamed.get(p.label);
            presets.add(to == null ? p : new Preset(to, p.slots));
        }
    }

    public Engine.AngleMode mode() {
        if ("deg".equals(angleMode)) {
            return Engine.AngleMode.DEG;
        }
        if ("rad".equals(angleMode)) {
            return Engine.AngleMode.RAD;
        }
        return Engine.AngleMode.AUTO;
    }

    public Path baseFile() {
        return baseFile;
    }

    public Path functionsFile() {
        return functionsFile;
    }

    public static Path functionsPath(Path base) {
        Path parent = base.getParent();
        return parent == null
                ? base.getFileSystem().getPath(FUNCTIONS_FILE)
                : parent.resolve(FUNCTIONS_FILE);
    }

    // ------------------------------------------------------------ 读写

    /** 文件不存在或损坏时返回默认值（损坏的那份会被新配置覆盖）。 */
    public static Config load(Path base, UserFunctions functions, Consumer<String> warn) {
        Path funcsPath = functionsPath(base);
        if (!Files.isRegularFile(base)) {
            Config c = migrateLegacy(base, functions, warn);
            if (c != null) {
                return c;
            }
            c = defaults();
            c.baseFile = base;
            c.functionsFile = funcsPath;
            c.loadFunctions(functions, warn);
            try {
                if (Files.exists(funcsPath)) c.saveBase();
                else c.save(functions);
            } catch (IOException e) {
                warn.accept(tr("config.write_defaults", e.getMessage()));
            }
            return c;
        }
        String text;
        try {
            text = new String(Files.readAllBytes(base), StandardCharsets.UTF_8);
        } catch (IOException e) {
            warn.accept(tr("config.read_defaults", e.getMessage()));
            return defaults();
        }
        try {
            Config c = parse(text, functions, warn);
            c.baseFile = base;
            c.functionsFile = funcsPath;
            c.loadFunctions(functions, warn);
            return c;
        } catch (RuntimeException e) {
            warn.accept(tr("config.damaged", e.getMessage()));
            Config c = defaults();
            c.baseFile = base;
            c.functionsFile = funcsPath;
            c.loadFunctions(functions, warn);
            try {
                Files.copy(
                        base,
                        base.resolveSibling(BASE_FILE + "." + System.currentTimeMillis() + ".bak"));
                atomicWrite(base, c.toJson());
            } catch (IOException failure) {
                warn.accept(tr("config.backup_failed", failure.getMessage()));
            }
            return c;
        }
    }

    /** 旧版 {@code chatcalc.json} 存在时迁到两个新文件；不存在返回 {@code null}。 */
    private static Config migrateLegacy(Path base, UserFunctions functions, Consumer<String> warn) {
        Path legacy = base.resolveSibling(LEGACY_FILE);
        if (!Files.isRegularFile(legacy)) {
            return null;
        }
        String text;
        try {
            text = new String(Files.readAllBytes(legacy), StandardCharsets.UTF_8);
        } catch (IOException e) {
            warn.accept(tr("config.read_legacy", e.getMessage()));
            return null;
        }
        Config c;
        try {
            c = parse(text, functions, warn);
        } catch (RuntimeException e) {
            warn.accept(tr("config.invalid_legacy", e.getMessage()));
            return null;
        }
        c.baseFile = base;
        c.functionsFile = functionsPath(base);
        try {
            if (Files.exists(c.functionsFile)) {
                functions.clear();
                c.loadFunctions(functions, warn);
                c.saveBase();
            } else c.save(functions);
            warn.accept(tr("config.migrated", BASE_FILE, FUNCTIONS_FILE));
        } catch (IOException e) {
            warn.accept(tr("config.migration_failed", e.getMessage()));
        }
        return c;
    }

    public static Config parse(String text, UserFunctions functions, Consumer<String> warn) {
        Config c = defaults();
        Map<String, Object> root = Json.asObject(Json.parse(text), tr("config.root"));
        c.preserved.putAll(root);
        c.preserved.remove("exact_digits");

        int digits = Json.asInt(root.get("decimal_digits"), DEFAULT_DIGITS);
        if (digits < DIGITS_MIN || digits > DIGITS_MAX) {
            warn.accept(tr("config.digits_range", DIGITS_MIN, DIGITS_MAX, DEFAULT_DIGITS));
            digits = DEFAULT_DIGITS;
        }
        c.decimalDigits = digits;

        int exact = Json.asInt(root.get("exact_digits"), -1);
        if (exact == 12) exact = -1;
        String limit = Json.asString(root.get("fraction_limit"), "");
        if (!limit.isEmpty()) {
            exact = -1;
            if (limit.matches("digits:([0-9]|1[0-9])"))
                exact = Integer.parseInt(limit.substring(7));
            else if (!limit.equals("int64")) warn.accept(tr("config.invalid_limit"));
        }
        c.exactDigits = exact < 0 || exact > 19 ? -1 : exact;
        Limits.setExactDigits(c.exactDigits);

        String mode =
                Json.asString(root.get("angle_mode"), "auto").toLowerCase(java.util.Locale.ROOT);
        if (!mode.equals("auto") && !mode.equals("deg") && !mode.equals("rad")) {
            warn.accept(tr("config.invalid_angle"));
            mode = "auto";
        }
        c.angleMode = mode;
        String dimension =
                Json.asString(root.get("dimension_mode"), "auto")
                        .toLowerCase(java.util.Locale.ROOT);
        if (validDimensionMode(dimension)) c.dimensionMode = dimension;
        else warn.accept(tr("config.invalid_dimension"));
        c.displayAbove = Json.asBoolean(root.get("display_above"), true);
        c.shortCommand = Json.asBoolean(root.get("short_command"), true);

        if (root.containsKey("signal_presets")) {
            c.presets.clear();
            List<Object> raw = Json.asArray(root.get("signal_presets"), "signal_presets");
            for (int i = 0; i < raw.size(); i++) {
                try {
                    Map<String, Object> item =
                            Json.asObject(raw.get(i), "signal_presets[" + i + "]");
                    String label = Json.asString(item.get("label"), null);
                    int slots = Json.asInt(item.get("slots"), -1);
                    if (label == null || label.trim().isEmpty() || slots < 1 || slots > 54) {
                        throw new IllegalArgumentException(tr("config.invalid_preset"));
                    }
                    c.presets.add(new Preset(label.trim(), slots));
                } catch (RuntimeException e) {
                    warn.accept(tr("config.skipped_preset", i, e.getMessage()));
                }
            }
            if (c.presets.isEmpty()) {
                c.presets.addAll(defaults().presets);
            } else {
                migratePresetLabels(c.presets);
            }
        }

        // 旧单文件里的 user_functions（仅在迁移时出现）。
        Object rawFunctions = root.get("user_functions");
        if (rawFunctions != null) {
            Map<String, Object> map = Json.asObject(rawFunctions, "user_functions");
            for (Map.Entry<String, Object> e : map.entrySet()) {
                try {
                    Map<String, Object> f =
                            Json.asObject(e.getValue(), "user_functions." + e.getKey());
                    List<Object> rawParams = Json.asArray(f.get("params"), "params");
                    String[] params = new String[rawParams.size()];
                    for (int i = 0; i < params.length; i++) {
                        params[i] = String.valueOf(rawParams.get(i));
                    }
                    String body = Json.asString(f.get("body"), null);
                    if (body == null) {
                        throw new IllegalArgumentException(tr("config.missing_body"));
                    }
                    String signature =
                            e.getKey()
                                    + (params.length == 0
                                            ? ""
                                            : "(" + String.join(",", params) + ")");
                    functions.loadDefinition(
                            e.getKey(), params, body, "/c def " + signature + " " + body);
                } catch (RuntimeException ex) {
                    warn.accept(tr("config.skipped_function", e.getKey(), ex.getMessage()));
                }
            }
        }
        return c;
    }

    /** 写回两个文件：基本参数 JSON + 用户函数文本。 */
    public void save(UserFunctions functions) throws IOException {
        saveBase();
        atomicWrite(functionsFile, toFunctionsText(functions));
    }

    public void saveBase() throws IOException {
        if (baseFile == null) {
            throw new IOException(tr("config.no_path"));
        }
        Path parent = baseFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        atomicWrite(baseFile, toJson());
    }

    private static void atomicWrite(Path target, String value) throws IOException {
        Path tmp = Files.createTempFile(target.toAbsolutePath().getParent(), "calctool-", ".tmp");
        try {
            Files.write(tmp, value.getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(
                        tmp,
                        target,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    public String toJson() {
        Map<String, Object> root = new LinkedHashMap<>(preserved);
        root.put("decimal_digits", Long.valueOf(decimalDigits));
        root.put("fraction_limit", fractionLimit());
        root.put("angle_mode", angleMode);
        root.put("dimension_mode", dimensionMode);
        root.put("display_above", Boolean.valueOf(displayAbove));
        root.put("short_command", shortCommand);

        List<Object> presetList = new ArrayList<Object>();
        for (Preset p : presets) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("label", p.label);
            m.put("slots", Long.valueOf(p.slots));
            presetList.add(m);
        }
        root.put("signal_presets", presetList);
        return Json.write(root, true) + "\n";
    }

    /** 一行一条 {@code /c def}，玩家可以直接照抄聊天里的命令。 */
    public static String toFunctionsText(UserFunctions functions) {
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(tr("config.file.title")).append('\n');
        sb.append("# ").append(tr("config.file.example")).append('\n');
        sb.append("# ").append(tr("config.file.delete")).append('\n');
        for (String original : functions.disabledDefinitions()) sb.append(original).append('\n');
        for (UserFunctions.Function f : functions.all()) {
            sb.append("/c def ").append(f.name);
            if (f.params.length > 0) {
                sb.append('(');
                for (int i = 0; i < f.params.length; i++) {
                    if (i > 0) {
                        sb.append(',');
                    }
                    sb.append(f.params[i]);
                }
                sb.append(')');
            }
            sb.append(' ').append(f.body).append('\n');
        }
        return sb.toString();
    }

    /** 读函数文件；单行坏了只跳过这一行。 */
    public void loadFunctions(UserFunctions functions, Consumer<String> warn) {
        if (functionsFile == null || !Files.isRegularFile(functionsFile)) {
            return;
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(functionsFile, StandardCharsets.UTF_8);
        } catch (IOException e) {
            warn.accept(tr("config.read_functions", e.getMessage()));
            return;
        }
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (i == 0 && line.startsWith("\uFEFF")) line = line.substring(1).trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
                continue;
            }
            try {
                Definition d = parseLine(line);
                functions.loadDefinition(d.name, d.params, d.body, line);
            } catch (RuntimeException e) {
                warn.accept(tr("config.functions_line", (i + 1), e.getMessage()));
            }
        }
    }

    /** 解析 {@code /c def f(x,y) body}（前缀可省）。 */
    private static Definition parseLine(String line) {
        String s = line.replace('\t', ' ');
        if (s.regionMatches(true, 0, "/calctool def ", 0, 14)) s = s.substring(10);
        if (s.regionMatches(true, 0, "/c def ", 0, 7)) {
            s = s.substring(7).trim();
        } else if (s.regionMatches(true, 0, "def ", 0, 4)) {
            s = s.substring(4).trim();
        }
        int open = s.indexOf('(');
        int close = s.indexOf(')', open + 1);
        String name;
        String[] params;
        String rest;
        if (open > 0 && close > open && (s.indexOf(' ') < 0 || open < s.indexOf(' '))) {
            name = s.substring(0, open).trim();
            String inside = s.substring(open + 1, close).trim();
            if (inside.isEmpty()) {
                params = new String[0];
            } else {
                String[] parts = inside.split(",", -1);
                params = new String[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    params[i] = parts[i].trim();
                }
            }
            rest = s.substring(close + 1).trim();
        } else {
            int space = s.indexOf(' ');
            if (space <= 0) {
                throw new IllegalArgumentException(tr("config.definition"));
            }
            name = s.substring(0, space).trim();
            params = new String[0];
            rest = s.substring(space + 1).trim();
        }
        if (name.isEmpty() || rest.isEmpty()) {
            throw new IllegalArgumentException(tr("config.incomplete"));
        }
        return new Definition(name, params, rest);
    }

    private static final class Definition {
        final String name, body;
        final String[] params;

        Definition(String name, String[] params, String body) {
            this.name = name;
            this.params = params;
            this.body = body;
        }
    }

    /** Replace only the requested overload, or delete every overload of a name.
     * Keep unrelated comments, invalid lines and user ordering in hand-edited files. */
    public void saveDefinition(String name, UserFunctions.Function value, UserFunctions functions)
            throws IOException {
        if (functionsFile == null) throw new IOException(tr("config.no_path"));
        if (!Files.exists(functionsFile)) {
            atomicWrite(functionsFile, toFunctionsText(functions));
            return;
        }
        List<String> lines = Files.readAllLines(functionsFile, StandardCharsets.UTF_8);
        boolean bom = !lines.isEmpty() && lines.get(0).startsWith("\uFEFF");
        if (bom) lines.set(0, lines.get(0).substring(1));
        String replacement =
                value == null ? null : "/c def " + value.signature() + " " + value.body;
        List<String> out = new ArrayList<>();
        int match = -1;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.contains(name) && !line.startsWith("#") && !line.startsWith("//")) {
                try {
                    Definition d = parseLine(line);
                    if (name.equals(d.name)) {
                        if (value == null) continue;
                        if (value.arity() == d.params.length) match = out.size();
                    }
                } catch (IllegalArgumentException ignored) {
                    // Keep malformed lines available for the user to fix.
                }
            }
            out.add(raw);
        }
        if (value != null) {
            if (match < 0) out.add(replacement);
            else out.set(match, replacement);
        }
        atomicWrite(functionsFile, (bom ? "\uFEFF" : "") + String.join("\n", out) + "\n");
    }
}
