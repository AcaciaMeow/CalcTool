// SPDX-License-Identifier: MPL-2.0

package ca.calctool.command;

import static ca.calctool.Lang.tr;

import ca.calctool.command.Commands.Context;
import ca.calctool.command.Commands.Reply;
import ca.calctool.config.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 查看、修改与重新载入配置。 */
final class ConfigCommand {
    private ConfigCommand() {}

    static Reply run(String rest, Context ctx) {
        if (rest.isEmpty()) {
            List<String> lines = new ArrayList<>();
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

    static Reply reload(Context ctx) {
        List<String> warnings = new ArrayList<>();
        ctx.warnConflicts(warnings::add);
        ctx.functions.clear();
        ctx.config = Config.load(ctx.configFile, ctx.functions, line -> warnings.add("§7" + line));
        List<String> lines = new ArrayList<>();
        lines.add(tr("command.reload.success", ctx.functions.size()));
        int shown = Math.min(10, warnings.size());
        lines.addAll(warnings.subList(0, shown));
        if (shown < warnings.size())
            lines.add(tr("command.reload.more", (warnings.size() - shown)));
        return Reply.of(lines);
    }
}
