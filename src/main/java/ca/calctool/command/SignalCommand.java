// SPDX-License-Identifier: MPL-2.0

package ca.calctool.command;

import static ca.calctool.Lang.tr;

import ca.calctool.command.Commands.Context;
import ca.calctool.command.Commands.Reply;
import ca.calctool.config.Config;
import ca.calctool.math.InventoryText;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

/** 计算容器比较器信号对应的物品范围与每级阈值。 */
final class SignalCommand {
    private SignalCommand() {}

    /** {@code /c signal <信号> [槽位] [堆叠]}：信号 → 物品数；信号 &gt; 15 时按溢出算。 */
    static Reply query(String rest, Context ctx) {
        String[] parts = rest.trim().isEmpty() ? new String[0] : rest.trim().split("\\s+");
        if (parts.length == 0) {
            return Reply.of(tr("command.signal.usage"));
        }
        int signal;
        try {
            signal = Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return Reply.of(tr("command.signal.integer"));
        }
        if (signal < 0) {
            return Reply.of(tr("command.signal.negative"));
        }
        int slots = -1;
        if (parts.length >= 2) {
            try {
                slots = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                return Reply.of(tr("command.slots.integer"));
            }
            if (slots < 1 || slots > 54) {
                return Reply.of(tr("command.slots.range"));
            }
        }
        int m = InventoryText.DEFAULT_STACK;
        if (parts.length >= 3) {
            try {
                m = Integer.parseInt(parts[2]);
            } catch (NumberFormatException e) {
                return Reply.of(tr("command.stack.integer"));
            }
            if (m < 1 || m > InventoryText.MAX_STACK) {
                return Reply.of(tr("command.stack.range", InventoryText.MAX_STACK));
            }
        }
        List<String[]> rows = new ArrayList<>();
        if (slots > 0) {
            rows.add(signalLine(tr("signal.container"), slots, signal, m));
        } else {
            for (Config.Preset preset : ctx.config.presets) {
                rows.add(signalLine(preset.displayLabel(), preset.slots, signal, m));
            }
        }
        List<String> lines = new ArrayList<>();
        String head =
                signal > 15 ? tr("signal.overflow", signal, m) : tr("signal.normal", signal, m);
        lines.add(head);
        for (String[] row : rows) {
            lines.add(row[0]);
        }
        Reply reply = Reply.of(lines);
        for (int i = 0; i < rows.size(); i++) {
            String[] row = rows.get(i);
            if (row.length > 2) {
                reply.copy(i + 1, row[1], row[2]);
            } else {
                reply.copy(i + 1, row[1]);
            }
        }
        return withBroadcast(reply, ctx);
    }

    /** 返回完整文本和可点击复制的边界值。上下界相同时只保留一个复制目标。 */
    private static String[] signalLine(String label, int slots, int signal, int stack) {
        boolean overflow = signal > 15;
        long low, high;
        if (overflow) {
            long capacity = (long) slots * stack;
            low = ceilDiv((signal - 1L) * capacity, 14);
            high = Math.max(low, ceilDiv(signal * capacity, 14) - 1);
        } else {
            low = minItems(slots, signal, stack);
            high = maxItems(slots, signal, stack);
        }
        String range = Long.toString(low);
        String detail = describeItems(low, stack, overflow);
        if (low != high) {
            range += "~" + high;
            detail += "~" + describeItems(high, stack, overflow);
        }
        String line = tr("signal.range", pad(label, slots), range, detail);
        return low == high
                ? new String[] {line, range}
                : new String[] {line, Long.toString(low), Long.toString(high)};
    }

    private static String describeItems(long count, int stack, boolean overflow) {
        BigInteger items = BigInteger.valueOf(count);
        return overflow
                ? InventoryText.signalOverflow(items, stack)
                : InventoryText.signalChest(items, stack);
    }

    /** {@code /c signallist <槽位> [堆叠]}：1–15 每级最少物品数。 */
    static Reply list(String rest, Context ctx) {
        String[] parts = rest.trim().isEmpty() ? new String[0] : rest.trim().split("\\s+");
        if (parts.length == 0) {
            return Reply.of(tr("command.signallist.usage"));
        }
        int slots;
        try {
            slots = Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return Reply.of(tr("command.slots.integer"));
        }
        if (slots < 1 || slots > 54) {
            return Reply.of(tr("command.slots.range"));
        }
        int m = InventoryText.DEFAULT_STACK;
        if (parts.length >= 2) {
            try {
                m = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                return Reply.of(tr("command.stack.integer"));
            }
            if (m < 1 || m > InventoryText.MAX_STACK) {
                return Reply.of(tr("command.stack.range", InventoryText.MAX_STACK));
            }
        }
        long capacity = (long) slots * m;
        List<String> lines = new ArrayList<>();
        lines.add(tr("command.signallist.header", slots, m, capacity));
        double avg = capacity / 14.0;
        long avgCeil = ceilDiv(capacity, 14);
        lines.add(
                tr(
                        "command.signallist.average",
                        trimNumber(avg),
                        InventoryText.signalChest(BigInteger.valueOf(avgCeil), m)));

        for (int s = 1; s <= 15; s++) {
            long min = minItems(slots, s, m);
            lines.add(
                    tr(
                            "command.signallist.level",
                            s,
                            min,
                            InventoryText.signalChest(BigInteger.valueOf(min), m)));
        }
        Reply reply = Reply.of(lines).copy(0, String.valueOf(capacity)).copy(1, trimNumber(avg));
        for (int s = 1; s <= 15; s++) {
            reply.copy(s + 1, String.valueOf(minItems(slots, s, m)));
        }
        return withBroadcast(reply, ctx);
    }

    private static Reply withBroadcast(Reply reply, Context ctx) {
        if (!ctx.broadcastWanted) {
            return reply;
        }
        List<String> texts = new ArrayList<>(reply.lines.size());
        for (String line : reply.lines) {
            String text = Commands.plain(line);
            if (!text.isEmpty()) {
                texts.add(text);
            }
        }
        return reply.withBroadcast(texts);
    }

    private static long minItems(int slots, int signal, int m) {
        long capacity = (long) slots * m;
        if (signal <= 0) {
            return 0;
        }
        if (signal == 1) {
            return 1;
        }
        if (signal >= 15) {
            return capacity;
        }
        return ceilDiv((signal - 1L) * capacity, 14);
    }

    private static long maxItems(int slots, int signal, int m) {
        long capacity = (long) slots * m;
        if (signal <= 0) {
            return 0;
        }
        if (signal >= 15) {
            return capacity;
        }
        return ceilDiv((long) signal * capacity, 14) - 1;
    }

    private static long ceilDiv(long a, long b) {
        return (a + b - 1) / b;
    }

    private static String trimNumber(double v) {
        String s = String.format(java.util.Locale.ROOT, "%.2f", v);
        while (s.endsWith("0")) {
            s = s.substring(0, s.length() - 1);
        }
        if (s.endsWith(".")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String pad(String label, int slots) {
        String s = tr("command.signal.label", label, slots);
        int width = 0;
        for (int i = 0; i < s.length(); i++) {
            width += s.charAt(i) > 0x2E7F ? 2 : 1;
        }
        StringBuilder sb = new StringBuilder(s);
        for (int i = width; i < 22; i++) {
            sb.append(' ');
        }
        return sb.toString();
    }
}
