// SPDX-License-Identifier: MPL-2.0

import ca.calctool.Lang;

import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;

import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Integration test using the selected 26.x client pack manager. No game window or user packs. */
public class ResourcePacks {
    static PathPackResources pack(Path path) {
        return new PathPackResources(
                new PackLocationInfo(
                        path.getFileName().toString(), null, PackSource.DEFAULT, Optional.empty()),
                path);
    }

    static void expect(String a, String b) {
        if (!a.equals(b)) throw new AssertionError(a + " != " + b);
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Path dir = Files.createTempDirectory("language-pack");
        try {
            checkLanguages(dir, args);
        } finally {
            try (var paths = Files.walk(dir)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private static void checkLanguages(Path dir, String[] args) throws Exception {
        Path mod = dir.resolve("mod"), pack = dir.resolve("override");
        String folder = "assets/calctool/lang/";
        Files.createDirectories(mod.resolve(folder));
        Files.createDirectories(pack.resolve(folder));
        Path vanilla = Files.createDirectories(mod.resolve("assets/minecraft/lang"));
        try (var in = Language.class.getResourceAsStream("/assets/minecraft/lang/en_us.json")) {
            Files.copy(in, vanilla.resolve("en_us.json"));
        }
        // A selectable vanilla language without any CalcTool translations.
        Files.writeString(
                vanilla.resolve("it_it.json"), "{\"menu.singleplayer\":\"Giocatore singolo\"}");
        try (ZipFile jar = new ZipFile(args[0])) {
            for (String code : List.of("en_us", "zh_cn")) {
                String path = folder + code + ".json";
                try (var stream = jar.getInputStream(jar.getEntry(path))) {
                    Files.copy(stream, mod.resolve(path));
                }
            }
        }
        Files.writeString(
                pack.resolve(folder + "fr_fr.json"),
                "{\"calctool.preview.source\":\"Expression initiale\",\"calctool.error.unknown\":\"Nom inconnu : %1$s\"}");
        Files.writeString(
                pack.resolve(folder + "zh_cn.json"), "{\"calctool.preview.fraction\":\"分数测试\"}");
        if (args.length > 1) {
            String mc = net.minecraft.SharedConstants.getCurrentVersion().id();
            try (ZipFile kit = new ZipFile(args[1])) {
                var entry = kit.getEntry("CalcTool-" + mc + "/pack.mcmeta");
                if (entry == null) throw new AssertionError("Missing translation template for " + mc);
                try (var stream = kit.getInputStream(entry)) {
                    Files.copy(stream, pack.resolve("pack.mcmeta"));
                }
            }
            try (var template = pack(pack)) {
                var metadata =
                        template.getMetadataSection(
                                net.minecraft.server.packs.metadata.pack.PackMetadataSection
                                        .CLIENT_TYPE);
                if (metadata == null) throw new AssertionError("Template metadata");
                System.out.println("Template PASS " + mc + " " + metadata.supportedFormats());
            }
        }
        Lang.bind(I18n::get);
        try (var resources =
                new MultiPackResourceManager(
                        PackType.CLIENT_RESOURCES, List.of(pack(mod), pack(pack)))) {
            for (String code : List.of("zh_cn", "fr_fr", "it_it", "zh_cn")) {
                Language.inject(ClientLanguage.loadFrom(resources, List.of("en_us", code), false));
                boolean zh = code.equals("zh_cn"), fr = code.equals("fr_fr");
                expect(I18n.get("calctool.preview.decimal"), zh ? "小数" : "decimal");
                expect(
                        Lang.tr("preview.source"),
                        zh ? "原式" : fr ? "Expression initiale" : "source");
                expect(Lang.tr("preview.fraction"), zh ? "分数测试" : "fraction");
                expect(
                        Lang.tr("error.unknown", "foo"),
                        zh ? "未知的名字：foo" : fr ? "Nom inconnu : foo" : "Unknown name: foo");
                if (!Lang.tr("help.operators").contains("7%3=1"))
                    throw new AssertionError("percent");
                System.out.println("Resource pack PASS " + code);
            }
        }
    }
}
