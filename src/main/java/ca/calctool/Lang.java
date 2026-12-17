// SPDX-License-Identifier: MPL-2.0

package ca.calctool;

import ca.calctool.config.Json;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Minecraft owns language selection, resource-pack priority and reloads. */
public final class Lang {
    private Lang() {}

    public interface Lookup {
        String get(String key, Object... args);
    }

    private static volatile Lookup lookup;

    public static void bind(Lookup provider) {
        lookup = provider;
    }

    public static String tr(String suffix, Object... args) {
        String key = "calctool." + suffix;
        Lookup current = lookup;
        if (current != null) {
            try {
                String value = current.get(key, args);
                if (value != null && !key.equals(value) && !value.startsWith("Format error:"))
                    return value;
            } catch (IllegalFormatException | NullPointerException unavailable) {
                // Through 1.15, I18n has a null locale before the first resource reload.
                // Fall back for this lookup only. The next call can see the loaded packs.
            }
        }
        return format(English.entries, key, args);
    }

    // Used before client resources are ready and by the standalone Java tests.
    private static final class English {
        static final Map<String, Object> entries = load("en_us");
    }

    private static String format(Map<String, Object> table, String key, Object[] args) {
        Object pattern = table.get(key);
        return pattern == null ? key : String.format(Locale.ROOT, pattern.toString(), args);
    }

    public static void useBundled(String code) {
        Map<String, Object> table = load(code);
        bind((key, args) -> format(table, key, args));
    }

    private static Map<String, Object> load(String code) {
        String path = "/assets/calctool/lang/" + code;
        InputStream stream = Lang.class.getResourceAsStream(path + ".json");
        boolean legacy = stream == null;
        if (legacy) stream = Lang.class.getResourceAsStream(path + ".lang");
        if (stream == null) return Collections.emptyMap();
        try (BufferedReader reader =
                new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            StringBuilder json = new StringBuilder();
            Map<String, Object> entries = new HashMap<>();
            String line;
            while ((line = reader.readLine()) != null) {
                if (!legacy) json.append(line).append('\n');
                else {
                    int eq = line.indexOf('=');
                    if (eq > 0 && !line.startsWith("#"))
                        entries.put(line.substring(0, eq), line.substring(eq + 1));
                }
            }
            return legacy ? entries : Json.asObject(Json.parse(json.toString()), code);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
