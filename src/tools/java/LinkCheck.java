// SPDX-License-Identifier: MPL-2.0

import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Resolve every game field/method referenced by the release adapter, including inherited members. */
class LinkCheck {
    final ZipFile game;
    final Map<String, ClassNode> cache = new HashMap<>();
    int checked;

    LinkCheck(ZipFile game) {
        this.game = game;
    }

    ClassNode node(String name) throws IOException {
        if (name == null) return null;
        if (cache.containsKey(name)) return cache.get(name);
        var entry = game.getEntry(name + ".class");
        if (entry == null) return null;
        ClassNode cn = new ClassNode();
        new ClassReader(game.getInputStream(entry)).accept(cn, ClassReader.SKIP_CODE);
        cache.put(name, cn);
        return cn;
    }

    boolean exists(String owner, String name, String desc) throws Exception {
        ClassNode n = node(owner);
        if (n == null) return false;
        for (var f : n.fields) if (f.name.equals(name) && f.desc.equals(desc)) return true;
        for (var m : n.methods) if (m.name.equals(name) && m.desc.equals(desc)) return true;
        if (exists(n.superName, name, desc)) return true;
        for (String i : n.interfaces) if (exists(i, name, desc)) return true;
        return false;
    }

    void check(String owner, String name, String desc) throws Exception {
        if (!owner.startsWith("net/minecraft/")
                && !owner.startsWith("com/mojang/blaze3d/")
                && owner.contains("/")) return;
        if (!exists(owner, name, desc)) throw new IllegalStateException(owner + "." + name + desc);
        checked++;
    }

    void validate(ZipFile mod) throws Exception {
        for (var e : Collections.list(mod.entries()))
            if (e.getName().matches("ca/calctool/(client|hooks)/.*[.]class")) {
                ClassNode cn = new ClassNode();
                new ClassReader(mod.getInputStream(e)).accept(cn, 0);
                if (cn.invisibleAnnotations != null)
                    for (var a : cn.invisibleAnnotations)
                        if (a.desc.endsWith("/Mixin;")) {
                            String owner =
                                    ((Type) ((List<?>) a.values.get(1)).get(0)).getInternalName();
                            for (var f : cn.fields)
                                if (f.visibleAnnotations != null)
                                    for (var fa : f.visibleAnnotations)
                                        if (fa.desc.endsWith("/Shadow;"))
                                            check(owner, f.name, f.desc);
                            for (var method : cn.methods)
                                if (method.visibleAnnotations != null)
                                    for (var ma : method.visibleAnnotations)
                                        if (ma.desc.endsWith("/Inject;")) {
                                            String key =
                                                    (String)
                                                            ((List<?>)
                                                                            ma.values.get(
                                                                                    ma.values
                                                                                                    .indexOf(
                                                                                                            "method")
                                                                                            + 1))
                                                                    .get(0);
                                            if (node(owner).methods.stream()
                                                    .noneMatch(
                                                            m ->
                                                                    key.equals(m.name + m.desc)
                                                                            || key.equals(m.name)))
                                                throw new IllegalStateException(
                                                        "Missing injection " + owner + "." + key);
                                            checked++;
                                        }
                        }
                for (var m : cn.methods)
                    for (var op : m.instructions) {
                        if (op instanceof MethodInsnNode x) check(x.owner, x.name, x.desc);
                        if (op instanceof FieldInsnNode x) check(x.owner, x.name, x.desc);
                        if (op instanceof InvokeDynamicInsnNode call)
                            for (Object arg : call.bsmArgs)
                                if (arg instanceof Handle handle)
                                    check(handle.getOwner(), handle.getName(), handle.getDesc());
                    }
            }
        if (checked == 0) throw new AssertionError("Empty adapter");
    }

    public static void main(String[] args) throws Exception {
        try (var game = new ZipFile(args[0]);
                var mod = new ZipFile(args[1])) {
            LinkCheck test = new LinkCheck(game);
            test.validate(mod);
            System.out.println("PASS " + args[1] + " " + test.checked);
        }
    }
}
