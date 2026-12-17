// SPDX-License-Identifier: MPL-2.0

import net.minecraftforge.srgutils.*;

import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;
import org.objectweb.asm.tree.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Build-time only. Compile against Mojang names, translate references to the target loader's production namespace. */
public class Names extends Remapper {
    final IMappingFile names;
    IMappingFile original, runtime;
    final Map<String, List<String>> parents = new HashMap<>();
    final Map<String, String> mixins = new HashMap<>();

    Names(IMappingFile names) {
        super(Opcodes.ASM9);
        this.names = names;
    }

    static IMappingFile load(String file, String entry) throws Exception {
        try (ZipFile zip = new ZipFile(file)) {
            return IMappingFile.load(zip.getInputStream(zip.getEntry(entry)));
        }
    }

    public String map(String owner) {
        return names.remapClass(owner);
    }

    String resolve(String owner, String name, String desc) {
        owner = mixins.getOrDefault(owner, owner);
        if (original == null) {
            var cls = names.getClass(owner);
            if (cls != null) {
                var member = desc == null ? cls.getField(name) : cls.getMethod(name, desc);
                if (member != null) return member.getMapped();
            }
            // A Fabric override may have an intermediary name only on its base class.
            if (desc != null) {
                for (String parent : parents.getOrDefault(owner, List.of())) {
                    String inherited = resolve(parent, name, desc);
                    if (!inherited.equals(name)) return inherited;
                }
            }
            return name;
        }
        var cls = original.getClass(owner);
        if (cls != null) {
            var member = desc == null ? cls.getField(name) : cls.getMethod(name, desc);
            if (member != null) {
                String mapped =
                        inherited(
                                owner,
                                member.getMapped(),
                                desc == null ? null : original.remapDescriptor(desc));
                if (mapped != null) return mapped;
                return member.getMapped();
            }
        }
        for (String parent : parents.getOrDefault(owner, List.of())) {
            String n = resolve(parent, name, desc);
            if (!n.equals(name)) return n;
        }
        return name;
    }

    // Intermediary stores virtual methods only on their declaring base/interface.
    String inherited(String owner, String obf, String desc) {
        var cls = runtime.getClass(original.remapClass(owner));
        if (cls != null) {
            var m = desc == null ? cls.getField(obf) : cls.getMethod(obf, desc);
            if (m != null) return m.getMapped();
        }
        if (desc != null)
            for (String parent : parents.getOrDefault(owner, List.of())) {
                String n = inherited(parent, obf, desc);
                if (n != null) return n;
            }
        return null;
    }

    public String mapFieldName(String owner, String name, String desc) {
        return resolve(owner, name, null);
    }

    public String mapMethodName(String owner, String name, String desc) {
        return resolve(owner, name, desc);
    }

    void index(ZipFile zip) throws IOException {
        for (var e : Collections.list(zip.entries()))
            if (e.getName().endsWith(".class")) {
                var cr = new ClassReader(zip.getInputStream(e));
                var list = new ArrayList<>(Arrays.asList(cr.getInterfaces()));
                if (cr.getSuperName() != null) list.add(cr.getSuperName());
                parents.put(cr.getClassName(), list);
            }
    }

    void compileJar(Path client, Path destination) throws Exception {
        Files.createDirectories(destination.getParent());
        try (var zip = new ZipFile(client.toFile());
                var out = new ZipOutputStream(Files.newOutputStream(destination))) {
            out.setLevel(1);
            for (var e : Collections.list(zip.entries()))
                if (e.getName().endsWith(".class")) {
                    var cr = new ClassReader(zip.getInputStream(e));
                    var cw = new ClassWriter(0);
                    cr.accept(
                            new ClassRemapper(cw, this),
                            ClassReader.SKIP_DEBUG
                                    | ClassReader.SKIP_CODE
                                    | ClassReader.SKIP_FRAMES);
                    var entry = new ZipEntry(map(cr.getClassName()) + ".class");
                    entry.setTime(0);
                    out.putNextEntry(entry);
                    out.write(cw.toByteArray());
                    out.closeEntry();
                }
        }
    }

    void rewrite(Path dir, File named) throws Exception {
        try (var zip = new ZipFile(named)) {
            index(zip);
        }
        try (var paths = Files.walk(dir)) {
            for (var file : paths.filter(p -> p.toString().endsWith(".class")).toList()) {
                rewriteClass(file);
            }
        }
    }

    private void rewriteClass(Path file) throws IOException {
        var cn = new ClassNode();
        new ClassReader(Files.readAllBytes(file)).accept(cn, 0);
        if (cn.invisibleAnnotations != null)
            for (var ann : cn.invisibleAnnotations)
                if (ann.desc.endsWith("/Mixin;")) {
                    String owner = ((Type) ((List<?>) ann.values.get(1)).get(0)).getInternalName();
                    mixins.put(cn.name, owner);
                    for (var method : cn.methods)
                        if (method.visibleAnnotations != null)
                            for (var a : method.visibleAnnotations)
                                if (a.desc.endsWith("/Inject;")) {
                                    int i = a.values.indexOf("method") + 1;
                                    String key = (String) ((List<?>) a.values.get(i)).get(0);
                                    var candidates =
                                            names.getClass(owner).getMethods().stream()
                                                    .filter(m -> m.getOriginal().equals(key))
                                                    .toList();
                                    if (candidates.size() != 1)
                                        throw new IllegalArgumentException(
                                                owner + "." + key + " " + candidates);
                                    var m = candidates.get(0);
                                    a.values.set(
                                            i,
                                            List.of(
                                                    mapMethodName(owner, key, m.getDescriptor())
                                                            + mapMethodDesc(m.getDescriptor())));
                                }
                }
        var cw = new ClassWriter(0);
        cn.accept(new ClassRemapper(cw, this));
        Files.write(file, cw.toByteArray());
    }

    // 1.12.2 uses SRG source names. Other obfuscated releases use Mojang names.
    private static IMappingFile sourceNames(String version, String mappings) throws Exception {
        return version.equals("1.12.2")
                ? load(mappings, "joined.srg").reverse()
                : IMappingFile.load(new File(mappings));
    }

    private static IMappingFile runtimeNames(
            String version, String loader, String mappings, IMappingFile source) throws Exception {
        if (loader.equals("liteloader")) return source.reverse().chain(source);
        if (loader.equals("fabric")) return load(mappings, "mappings/mappings.tiny");
        if (!loader.equals("forge")) throw new IllegalArgumentException(loader);
        var runtime = load(mappings, "config/joined.tsrg");
        if (version.equals("1.16.5")) return runtime;

        // Newer TSRG archives already use Mojang class names, but retain SRG members.
        var obfuscated = source.reverse();
        return runtime.rename(
                new IRenamer() {
                    public String rename(IMappingFile.IClass cls) {
                        return obfuscated.remapClass(cls.getOriginal());
                    }
                });
    }

    public static void main(String[] args) throws Exception {
        String operation = args[0], version = args[1];
        var source = sourceNames(version, args[2]);
        if (operation.equals("named")) {
            new Names(source.reverse()).compileJar(Path.of(args[3]), Path.of(args[4]));
            return;
        }

        String loader = args[3];
        var runtime = runtimeNames(version, loader, args[4], source);
        switch (operation) {
            case "runtime" -> {
                var signatures = new Names(runtime);
                if (loader.equals("fabric")) {
                    try (var game = new ZipFile(args[5])) {
                        signatures.index(game);
                    }
                }
                signatures.compileJar(Path.of(args[5]), Path.of(args[6]));
            }
            case "remap" -> {
                var converter =
                        new Names(loader.equals("liteloader") ? source : source.chain(runtime));
                converter.original = source;
                converter.runtime = runtime;
                converter.rewrite(Path.of(args[5]), new File(args[6]));
            }
            default -> throw new IllegalArgumentException(operation);
        }
    }
}
