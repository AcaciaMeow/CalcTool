// SPDX-License-Identifier: MPL-2.0

package calctooltest;

import java.io.File;

/** Open each Forge artifact with the matching unmodified game's FilePackResources.
 * The names below are from Mojang's mappings for these three releases. */
public final class ForgePackCheck {
    public static void main(String[] args) throws Exception {
        Class<?> pack = Class.forName(args[0]);
        Class<?> serializer = Class.forName(args[1]);
        Class<?> section = Class.forName(args[2]);
        int expected = Integer.parseInt(args[3]);
        for (int i = 4; i < args.length; i++) {
            File jar = new File(args[i]);
            Object src =
                    pack.getConstructors()[0].getParameterCount() == 1
                            ? pack.getConstructor(File.class).newInstance(jar)
                            : pack.getConstructor(String.class, File.class, boolean.class)
                                    .newInstance("mod:calctool", jar, true);
            try {
                Object info;
                try {
                    info =
                            pack.getMethod("a", serializer)
                                    .invoke(src, section.getField("a").get(null));
                } catch (java.lang.reflect.InvocationTargetException e) {
                    // Earlier game versions throw instead of returning null for a missing file.
                    if (i == 4
                            || !(e.getCause() instanceof java.io.IOException)
                            || !String.valueOf(e.getCause().getMessage()).contains("pack.mcmeta"))
                        throw e;
                    info = null;
                }
                int format = info == null ? -1 : (Integer) section.getMethod("b").invoke(info);
                if (i == 4 ? format != expected : info != null)
                    throw new AssertionError(jar + " unexpected pack metadata " + format);
                System.out.println(
                        "PASS "
                                + jar.getName()
                                + (info == null
                                        ? " (reproduced missing metadata)"
                                        : " format=" + format));
            } finally {
                pack.getMethod("close").invoke(src);
            }
        }
    }
}
