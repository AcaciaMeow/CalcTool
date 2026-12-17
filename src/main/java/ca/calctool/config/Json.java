// SPDX-License-Identifier: MPL-2.0

package ca.calctool.config;

import static ca.calctool.Lang.tr;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 极简 JSON 读写，只覆盖配置文件需要的子集。
 *
 * <p>不引第三方库：模组离线环境里没有 Gson 的构建期依赖，自己写 200 行更省事。
 * 解析结果用 {@link Map}、{@link List}、{@link String}、{@link Long}、{@link Double}、
 * {@link Boolean}、{@code null} 表示。
 */
public final class Json {

    private Json() {}

    // ------------------------------------------------------------ 解析

    public static Object parse(String text) {
        Parser p = new Parser(text);
        p.skipWhitespace();
        Object v = p.value();
        p.skipWhitespace();
        if (p.pos < p.text.length()) {
            throw p.error(tr("json.trailing"));
        }
        return v;
    }

    private static final class Parser {
        private final String text;
        private int pos;

        Parser(String text) {
            this.text = text;
        }

        IllegalArgumentException error(String msg) {
            return new IllegalArgumentException(tr("json.position", pos, msg));
        }

        void skipWhitespace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        Object value() {
            if (pos >= text.length()) {
                throw error(tr("json.end"));
            }
            char c = text.charAt(pos);
            switch (c) {
                case '{':
                    return object();
                case '[':
                    return array();
                case '"':
                    return string();
                case 't':
                    expect("true");
                    return Boolean.TRUE;
                case 'f':
                    expect("false");
                    return Boolean.FALSE;
                case 'n':
                    expect("null");
                    return null;
                default:
                    return number();
            }
        }

        Map<String, Object> object() {
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            pos++; // {
            skipWhitespace();
            if (pos < text.length() && text.charAt(pos) == '}') {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                String key = string();
                skipWhitespace();
                if (pos >= text.length() || text.charAt(pos) != ':') {
                    throw error(tr("json.colon"));
                }
                pos++;
                skipWhitespace();
                map.put(key, value());
                skipWhitespace();
                if (pos >= text.length()) {
                    throw error(tr("json.object_end"));
                }
                char c = text.charAt(pos);
                pos++;
                if (c == '}') {
                    return map;
                }
                if (c != ',') {
                    throw error(tr("json.object_comma"));
                }
            }
        }

        List<Object> array() {
            List<Object> list = new ArrayList<Object>();
            pos++; // [
            skipWhitespace();
            if (pos < text.length() && text.charAt(pos) == ']') {
                pos++;
                return list;
            }
            while (true) {
                skipWhitespace();
                list.add(value());
                skipWhitespace();
                if (pos >= text.length()) {
                    throw error(tr("json.array_end"));
                }
                char c = text.charAt(pos);
                pos++;
                if (c == ']') {
                    return list;
                }
                if (c != ',') {
                    throw error(tr("json.array_comma"));
                }
            }
        }

        String string() {
            if (pos >= text.length() || text.charAt(pos) != '"') {
                throw error(tr("json.string"));
            }
            pos++;
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (pos >= text.length()) {
                    throw error(tr("json.string_end"));
                }
                char c = text.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                if (pos >= text.length()) {
                    throw error(tr("json.escape"));
                }
                char e = text.charAt(pos++);
                switch (e) {
                    case '"':
                        sb.append('"');
                        break;
                    case '\\':
                        sb.append('\\');
                        break;
                    case '/':
                        sb.append('/');
                        break;
                    case 'b':
                        sb.append('\b');
                        break;
                    case 'f':
                        sb.append('\f');
                        break;
                    case 'n':
                        sb.append('\n');
                        break;
                    case 'r':
                        sb.append('\r');
                        break;
                    case 't':
                        sb.append('\t');
                        break;
                    case 'u':
                        if (pos + 4 > text.length()) {
                            throw error(tr("json.unicode"));
                        }
                        sb.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                        pos += 4;
                        break;
                    default:
                        throw error(tr("json.unknown_escape", e));
                }
            }
        }

        Object number() {
            int start = pos;
            if (pos < text.length() && text.charAt(pos) == '-') {
                pos++;
            }
            boolean fraction = false;
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c >= '0' && c <= '9') {
                    pos++;
                } else if (c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                    fraction |= c == '.' || c == 'e' || c == 'E';
                    pos++;
                } else {
                    break;
                }
            }
            String s = text.substring(start, pos);
            if (s.isEmpty() || s.equals("-")) {
                throw error(tr("json.number"));
            }
            try {
                if (!fraction) {
                    return Long.valueOf(Long.parseLong(s));
                }
                return Double.valueOf(Double.parseDouble(s));
            } catch (NumberFormatException e) {
                throw error(tr("json.invalid_number", s));
            }
        }

        void expect(String literal) {
            if (!text.startsWith(literal, pos)) {
                throw error(tr("json.expected", literal));
            }
            pos += literal.length();
        }
    }

    // ------------------------------------------------------------ 写出

    public static String write(Object value, boolean pretty) {
        StringBuilder sb = new StringBuilder();
        writeValue(sb, value, pretty, 0);
        return sb.toString();
    }

    private static void writeValue(StringBuilder sb, Object value, boolean pretty, int depth) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof String) {
            quote(sb, (String) value);
        } else if (value instanceof Boolean) {
            sb.append(value.toString());
        } else if (value instanceof Number) {
            Number n = (Number) value;
            if (n instanceof Double || n instanceof Float) {
                double d = n.doubleValue();
                if (d == Math.rint(d) && !Double.isInfinite(d) && Math.abs(d) < 1e15) {
                    sb.append((long) d);
                } else {
                    sb.append(d);
                }
            } else {
                sb.append(n.longValue());
            }
        } else if (value instanceof Map) {
            writeObject(sb, (Map<?, ?>) value, pretty, depth);
        } else if (value instanceof List) {
            writeArray(sb, (List<?>) value, pretty, depth);
        } else {
            throw new IllegalArgumentException(tr("json.type", value.getClass()));
        }
    }

    private static void writeObject(StringBuilder sb, Map<?, ?> map, boolean pretty, int depth) {
        if (map.isEmpty()) {
            sb.append("{}");
            return;
        }
        sb.append('{');
        boolean first = true;
        for (Map.Entry<?, ?> e : map.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            newline(sb, pretty, depth + 1);
            quote(sb, String.valueOf(e.getKey()));
            sb.append(pretty ? ": " : ":");
            writeValue(sb, e.getValue(), pretty, depth + 1);
        }
        newline(sb, pretty, depth);
        sb.append('}');
    }

    private static void writeArray(StringBuilder sb, List<?> list, boolean pretty, int depth) {
        if (list.isEmpty()) {
            sb.append("[]");
            return;
        }
        // 对象数组一项一行、纯标量数组一行写完：配置文件里信号预设和参数表更好改
        boolean allObjects = true;
        boolean allScalars = true;
        for (Object o : list) {
            if (!(o instanceof Map)) {
                allObjects = false;
            }
            if (o instanceof Map || o instanceof List) {
                allScalars = false;
            }
        }
        if (pretty && allScalars) {
            sb.append('[');
            boolean first = true;
            for (Object o : list) {
                if (!first) {
                    sb.append(", ");
                }
                first = false;
                writeValue(sb, o, false, 0);
            }
            sb.append(']');
            return;
        }
        boolean inlineObjects = pretty && allObjects;
        sb.append('[');
        boolean first = true;
        for (Object o : list) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            newline(sb, pretty, depth + 1);
            if (inlineObjects) {
                writeInlineObject(sb, (Map<?, ?>) o);
            } else {
                writeValue(sb, o, pretty, depth + 1);
            }
        }
        newline(sb, pretty, depth);
        sb.append(']');
    }

    private static void writeInlineObject(StringBuilder sb, Map<?, ?> map) {
        sb.append('{');
        boolean first = true;
        for (Map.Entry<?, ?> e : map.entrySet()) {
            if (!first) {
                sb.append(", ");
            }
            first = false;
            quote(sb, String.valueOf(e.getKey()));
            sb.append(": ");
            writeValue(sb, e.getValue(), false, 0);
        }
        sb.append('}');
    }

    private static void newline(StringBuilder sb, boolean pretty, int depth) {
        if (!pretty) {
            return;
        }
        sb.append('\n');
        for (int i = 0; i < depth; i++) {
            sb.append("  ");
        }
    }

    private static void quote(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                case '\b':
                    sb.append("\\b");
                    break;
                case '\f':
                    sb.append("\\f");
                    break;
                default:
                    if (c < 0x20) {
                        String hex = Integer.toHexString(c);
                        sb.append("\\u");
                        for (int k = hex.length(); k < 4; k++) {
                            sb.append('0');
                        }
                        sb.append(hex);
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
    }

    // ------------------------------------------------------------ 取值辅助

    @SuppressWarnings("unchecked")
    public static Map<String, Object> asObject(Object value, String what) {
        if (!(value instanceof Map)) {
            throw new IllegalArgumentException(tr("json.object", what));
        }
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> asArray(Object value, String what) {
        if (!(value instanceof List)) {
            throw new IllegalArgumentException(tr("json.array", what));
        }
        return (List<Object>) value;
    }

    public static String asString(Object value, String fallback) {
        return value instanceof String ? (String) value : fallback;
    }

    public static int asInt(Object value, int fallback) {
        return value instanceof Number ? ((Number) value).intValue() : fallback;
    }

    public static boolean asBoolean(Object value, boolean fallback) {
        return value instanceof Boolean ? (Boolean) value : fallback;
    }
}
