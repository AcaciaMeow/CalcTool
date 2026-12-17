// SPDX-License-Identifier: MPL-2.0

package ca.calctool.command;

import static ca.calctool.Lang.tr;

import ca.calctool.command.HelpBook.Part;
import ca.calctool.text.Shortcuts;

import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;

/** Grammar shared by submission and completion. The @a suffix is handled by Commands. */
public final class PositionCommand {
    private static final String OVERWORLD = "minecraft:overworld",
            NETHER = "minecraft:the_nether",
            END = "minecraft:the_end";
    private static final Pattern PLAYER = Pattern.compile("[\\p{L}0-9_]{1,16}");
    private static final Pattern NUMBER = Pattern.compile("[0-9]+");

    private PositionCommand() {}

    public static boolean precision(String text) {
        return text.length() <= 2 && NUMBER.matcher(text).matches() && Integer.parseInt(text) <= 12;
    }

    public static boolean player(String name, boolean afterPrecision) {
        return name != null
                && PLAYER.matcher(name).matches()
                && (afterPrecision || !NUMBER.matcher(name).matches());
    }

    private static String label(String id) {
        if (OVERWORLD.equals(id)) return tr("pos.overworld");
        if (NETHER.equals(id)) return tr("pos.nether");
        if (END.equals(id)) return tr("pos.end");
        return id == null || id.isEmpty() ? tr("pos.unknown") : id;
    }

    static Commands.Reply run(String command, String rest, Commands.Context ctx) {
        String[] args = rest.isEmpty() ? new String[0] : rest.split("\\s+");
        String first = args.length == 0 ? "" : Shortcuts.normalize(args[0]);
        boolean numeric = NUMBER.matcher(first).matches();
        int index = numeric ? 1 : 0;
        String recipient = args.length > index ? args[index] : null;
        if ((numeric && !precision(first))
                || args.length > index + 1
                || (recipient != null && (ctx.broadcastWanted || !player(recipient, numeric))))
            return Commands.Reply.of(
                    tr("pos.usage", ctx.config.shortCommand ? "/c" : "/calctool", command));
        int digits = numeric ? Integer.parseInt(first) : 0;
        Shortcuts.World world = ctx.world;
        if (world == null) return Commands.Reply.of(tr("command.world_needed"));
        boolean look = "look".equals(command);
        Shortcuts.Hit hit =
                look ? world.raycast() : new Shortcuts.Hit(true, world.x(), world.y(), world.z());
        if (hit == null) return Commands.Reply.of(tr("command.no_target"));
        if (!Double.isFinite(hit.x) || !Double.isFinite(hit.y) || !Double.isFinite(hit.z))
            return Commands.Reply.of(tr("command.world_needed"));
        BigDecimal[] raw = Shortcuts.position(hit, digits);
        String id = world.dimensionId();
        String mode = ctx.config.dimensionMode;
        boolean end = END.equals(id);
        boolean unknown = !OVERWORLD.equals(id) && !NETHER.equals(id) && !end;
        boolean both = "both".equals(mode) || unknown;
        String source =
                tr(look ? (hit.entity ? "pos.entity" : "pos.block") : "pos.here", label(id));
        List<String> share = new ArrayList<>();
        Commands.Reply result = Commands.Reply.of(new ArrayList<String>());
        addRow(
                result,
                share,
                world,
                look,
                source,
                id,
                Shortcuts.coordinates(raw, digits, 0, false, true),
                true);
        if (!"off".equals(mode)) {
            if (both || NETHER.equals(id)) {
                String title =
                        tr(both ? "pos.estimate_overworld" : "pos.corresponding", label(OVERWORLD));
                addRow(
                        result,
                        share,
                        world,
                        look,
                        title,
                        OVERWORLD,
                        Shortcuts.coordinates(raw, digits, 1, false, true),
                        false);
            }
            if (both || !NETHER.equals(id)) {
                String title =
                        tr(both ? "pos.estimate_nether" : "pos.corresponding", label(NETHER));
                addRow(
                        result,
                        share,
                        world,
                        look,
                        title,
                        NETHER,
                        Shortcuts.coordinates(raw, digits, -1, false, true),
                        false);
            }
            if (end && world.legacyEndScale()) result.lines.add(tr("pos.legacy_end"));
        }
        if (recipient != null) return result.withWhispers(recipient, share);
        return ctx.broadcastWanted ? result.withBroadcast(share) : result;
    }

    private static void addRow(
            Commands.Reply result,
            List<String> share,
            Shortcuts.World world,
            boolean look,
            String title,
            String target,
            String coord,
            boolean current) {
        List<Part> row = new ArrayList<>();
        row.add(new Part((look ? "§d" : "§6") + title + "  ", null, null));
        row.add(new Part("§b" + coord, null, tr("pos.copy", coord), coord));
        String tp = null;
        if (world.crossDimensionTp()
                && target != null
                && target.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))
            tp = "/execute in " + target + " run tp @s " + coord;
        else if (current) tp = "/tp " + coord;
        if (tp != null && tp.length() <= 256)
            row.add(new Part("  §a[TP]", tp, tr("help.insert", tp)));
        result.parts.put(result.lines.size(), row);
        StringBuilder line = new StringBuilder();
        for (Part part : row) line.append(part.text);
        result.lines.add(line.toString());
        share.add((title + " " + coord).replaceAll("§.", ""));
    }
}
