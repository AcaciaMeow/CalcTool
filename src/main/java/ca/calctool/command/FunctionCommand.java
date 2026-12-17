// SPDX-License-Identifier: MPL-2.0

package ca.calctool.command;

import static ca.calctool.Lang.tr;
import static ca.calctool.command.Commands.indexOfSpace;

import ca.calctool.command.Commands.Context;
import ca.calctool.command.Commands.Reply;
import ca.calctool.math.Builtins;
import ca.calctool.math.CalcException;
import ca.calctool.math.UserFunctions;

import java.util.ArrayList;
import java.util.List;

/** 定义、删除与分页列出用户函数，并支持查询内置函数。 */
final class FunctionCommand {
    private FunctionCommand() {}

    static Reply define(String rest, Context ctx) {
        if (rest.isEmpty()) {
            return Reply.of(tr("command.def.usage"));
        }
        String name;
        String[] params;
        String expr;
        int paren = rest.indexOf('(');
        int space = indexOfSpace(rest);
        if (paren > 0 && (space < 0 || paren < space)) {
            int close = rest.indexOf(')', paren);
            if (close < 0) {
                return Reply.of(tr("command.def.parenthesis"));
            }
            name = rest.substring(0, paren).trim();
            String paramText = rest.substring(paren + 1, close).trim();
            params = paramText.isEmpty() ? new String[0] : paramText.split(",", -1);
            for (int i = 0; i < params.length; i++) {
                params[i] = params[i].trim();
            }
            expr = rest.substring(close + 1).trim();
        } else {
            if (space < 0) {
                return Reply.of(tr("command.def.expression"));
            }
            name = rest.substring(0, space);
            params = new String[0];
            expr = rest.substring(space + 1).trim();
        }
        if (name.isEmpty()) {
            return Reply.of(tr("command.def.name"));
        }
        boolean hadName = ctx.functions.has(name);
        boolean existed = ctx.functions.hasArity(name, params.length);
        try {
            UserFunctions.Function f = ctx.functions.define(name, params, expr);
            StringBuilder sb = new StringBuilder();
            sb.append(tr("command.def.success", f.signature()));
            if (existed) {
                sb.append(tr("command.def.replaced"));
            } else if (hadName) {
                sb.append(tr("command.def.overload", name, ctx.functions.overloads(name).size()));
            }
            sb.append(tr("command.def.total", ctx.functions.size()));
            String problem = ctx.save(name, f);
            if (problem != null) {
                sb.append('\n').append(tr("command.save_failed", problem));
            }

            return Reply.ofText(sb.toString());
        } catch (CalcException e) {
            return Reply.of("§c" + e.getMessage());
        }
    }

    static Reply delete(String rest, Context ctx) {
        String name = rest.trim();
        if (name.isEmpty()) {
            return Reply.of(tr("command.del.usage"));
        }
        int sp = indexOfSpace(name);
        if (sp > 0) {
            name = name.substring(0, sp);
        }
        int removed = ctx.functions.delete(name);
        if (removed == 0) {
            return Reply.of(tr("command.del.missing", name));
        }
        String problem = ctx.save(name, null);
        String done =
                removed > 1 ? tr("command.del.many", name, removed) : tr("command.del.one", name);
        if (problem != null) {
            return Reply.of(done, tr("command.save_failed", problem));
        }
        return Reply.of(done);
    }

    static Reply listCustom(String arg, Context ctx) {
        int page = 1,
                pageSize = 20,
                pages = Math.max(1, (ctx.functions.size() + pageSize - 1) / pageSize);
        try {
            if (!arg.isEmpty()) page = Integer.parseInt(arg);
        } catch (NumberFormatException e) {
            page = 0;
        }
        if (page < 1 || page > pages) return Reply.of(tr("command.list.usage", pages));
        List<String> lines = new ArrayList<>();
        lines.add(
                tr("command.list.count", ctx.functions.size())
                        + (pages > 1 ? tr("command.list.page", page, pages) : ""));
        if (ctx.functions.size() == 0) {
            lines.add(tr("command.list.empty"));
        }
        int index = 0;
        for (UserFunctions.Function f : ctx.functions.all()) {
            if (index >= page * pageSize) break;
            if (index++ < (page - 1) * pageSize) continue;
            lines.add("§7" + f.signature() + " §f= §f" + f.body);
        }
        return Reply.of(lines);
    }

    static Reply listBuiltins() {
        List<String> lines = new ArrayList<>();
        lines.add(tr("command.native.count", Builtins.functionNames().size()));
        lines.add(tr("command.native.powers"));
        lines.add(tr("command.native.trig"));
        lines.add(tr("command.native.hyperbolic"));
        lines.add(tr("command.native.round"));
        lines.add(tr("command.native.compare"));
        lines.add(tr("command.native.probability"));
        lines.add(tr("command.native.cdf"));
        lines.add(tr("command.native.discrete"));
        lines.add(tr("command.native.items"));
        lines.add(tr("command.native.constants"));
        return Reply.of(lines);
    }
}
