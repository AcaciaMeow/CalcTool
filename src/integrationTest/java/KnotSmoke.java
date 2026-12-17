// SPDX-License-Identifier: MPL-2.0

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.knot.Knot;

public class KnotSmoke {
    private static void checkPreview(ClassLoader cl, Object bridge) throws Exception {
        Class<?> type = bridge.getClass();
        Class<?> canvas = Class.forName("ca.calctool.platform.ChatBridge$Canvas", false, cl);
        java.util.List<String> rows = new java.util.ArrayList<>();
        Object recorder =
                java.lang.reflect.Proxy.newProxyInstance(
                        cl,
                        new Class<?>[] {canvas},
                        (obj, m, args) -> {
                            if (m.getName().equals("width")) return 6 * ((String) args[0]).length();
                            if (m.getName().equals("draw")) rows.add((String) args[0]);
                            return null;
                        });
        java.lang.reflect.Method paint =
                type.getMethod(
                        "paint",
                        canvas,
                        String.class,
                        int.class,
                        java.util.function.IntUnaryOperator.class,
                        int.class,
                        int.class,
                        boolean.class);
        java.util.function.IntUnaryOperator anchor = index -> index * 6 + 4;
        java.util.function.IntUnaryOperator forbidden =
                index -> {
                    throw new AssertionError("Foreign command anchor");
                };
        Class<?> helper = Class.forName("ca.calctool.text.ChatHelper", false, cl);
        java.lang.reflect.Method start =
                helper.getMethod("getSmartStartOfSection", String.class, int.class);
        for (String text : new String[] {"/a ", "/abcdef ", "/give @p ", "hello ", "1+2 ", "/c "}) {
            int cursor = text.length();
            if (!start.invoke(null, text, cursor).equals(cursor)) throw new AssertionError(text);
            rows.clear();
            paint.invoke(
                    bridge,
                    recorder,
                    text,
                    cursor,
                    text.equals("/c ") ? anchor : forbidden,
                    90,
                    320,
                    false);
            if (text.equals("/c ") == rows.isEmpty()) throw new AssertionError(text + " " + rows);
        }
        String expr = "1/3+1/6";
        rows.clear();
        for (int pass = 0; rows.isEmpty() && pass < 150; pass++) {
            paint.invoke(bridge, recorder, expr, expr.length(), anchor, 90, 320, false);
            Thread.sleep(10);
        }
        if (rows.size() != 3 || !rows.get(2).contains("▶ source") || !rows.get(1).endsWith("1/2"))
            throw new AssertionError("Preview " + rows);
        String next =
                (String)
                        type.getMethod("tab", String.class, int.class, boolean.class, boolean.class)
                                .invoke(bridge, expr, expr.length(), false, false);
        rows.clear();
        paint.invoke(bridge, recorder, next, next.length(), anchor, 90, 320, false);
        if (!"0.5".equals(next)
                || rows.size() != 3
                || !rows.get(0).contains("▶ decimal")
                || !rows.get(2).endsWith(expr)) throw new AssertionError("Tab " + rows);
        java.lang.reflect.Method tab =
                type.getMethod("tab", String.class, int.class, boolean.class, boolean.class);
        for (String cmd :
                new String[] {"/c 1 + 2", "//expand 1+2", "/give @s minecraft:stone 1+2"}) {
            if (tab.invoke(bridge, cmd, cmd.length(), false, true) != null
                    || !((String) tab.invoke(bridge, cmd, cmd.length(), true, true)).endsWith(" 3"))
                throw new AssertionError(cmd);
        }
        type.getMethod("close").invoke(bridge);
    }

    public static void main(String[] args) {
        try {
            ClassLoader cl = new Knot(EnvType.CLIENT).init(new String[] {"--gameDir", "."});
            Class<?> screen = Class.forName(args[0], false, cl);
            int hooks = 0;
            boolean navigation = false;
            for (java.lang.reflect.Method m : screen.getDeclaredMethods())
                if (m.getName().contains("calctool")) {
                    hooks++;
                    if (m.getName().contains("calctool$navigate")) navigation = true;
                }
            if (!navigation || hooks < 4) throw new AssertionError("Only " + hooks + " handlers");
            Class<?> formatter = screen;
            for (java.lang.reflect.Field f : screen.getDeclaredFields())
                if (f.getType().getName().equals("net.minecraft.class_4717")
                        || f.getType().getName().endsWith(".CommandSuggestions"))
                    formatter = f.getType();
            boolean format = false;
            for (java.lang.reflect.Method m : formatter.getDeclaredMethods())
                if (m.getName().contains("calctool$format")) format = true;
            if (!format) throw new AssertionError("Missing formatter on " + formatter);
            Class<?> game = Class.forName("ca.calctool.client.Game", false, cl);
            checkPreview(cl, game.getMethod("bridge").invoke(null));
            System.out.println("CALCTOOL PASS " + hooks);
            System.exit(0);
        } catch (Throwable ex) {
            ex.printStackTrace();
            System.exit(1);
        }
    }
}
