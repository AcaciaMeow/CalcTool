// SPDX-License-Identifier: MPL-2.0

package ca.calctool.platform;

import static ca.calctool.Lang.tr;

import ca.calctool.command.Commands;
import ca.calctool.command.HelpBook;
import ca.calctool.command.PositionCommand;
import ca.calctool.config.Config;
import ca.calctool.math.*;
import ca.calctool.text.*;

import java.nio.file.Path;
import java.util.*;

/** Main-thread contract. No loader objects or world calls are passed to the preview worker. */
public final class ChatBridge {
    public interface Client extends Shortcuts.World, HelpBook.Metrics {
        void send(String text);

        void sendCommand(String command);

        default Collection<String> playerNames() {
            return Collections.emptyList();
        }

        void line(String text, List<String> copy);

        void hint(String text);

        default void helpLine(String text, List<HelpBook.Part> parts) {
            line(text, null);
        }
    }

    public interface Canvas {
        int width(String text);

        void fill(int x, int y, int right, int bottom, int color);

        void draw(String text, int x, int y);
    }

    private final Client client;
    private final Commands.Context context;
    private final ChatSession session;
    private String last;
    private int position;
    private String completion;
    private List<String> options = Collections.emptyList();
    private int selected;
    private String prefix, suffix;

    public ChatBridge(Client client, Path configDir) {
        this.client = client;
        UserFunctions functions = new UserFunctions();
        Path path = configDir.resolve(Config.BASE_FILE);
        Config config = Config.load(path, functions, System.err::println);
        Limits.setExactDigits(config.exactDigits);
        context = new Commands.Context(new Env(), config, functions, path, System.err::println);
        context.world = client;
        context.metrics = client;
        session = new ChatSession(context.engine(), context, client::send, client::sendCommand);
    }

    public void close() {
        session.edited();
        last = completion = null;
        options = Collections.emptyList();
    }

    public boolean local(String input) {
        return session.local(input);
    }

    private void show(Commands.Reply reply) {
        for (int i = 0; i < reply.lines.size(); i++) {
            List<HelpBook.Part> parts = reply.parts.get(i);
            if (parts == null) client.line(reply.lines.get(i), reply.copies.get(i));
            else client.helpLine(reply.lines.get(i), parts);
        }
    }

    public boolean navigate(String suggestion) {
        Commands.Reply page = HelpBook.navigate(suggestion, context);
        if (page == null) return false;
        show(page);
        return true;
    }

    public boolean submit(String text) {
        if (!local(text)) return false;
        try {
            show(session.send(text));
        } catch (RuntimeException ex) {
            client.hint(tr("chat.failed", ex.getMessage()));
        }
        return true;
    }

    private void observe(String s, int pos) {
        if (s.equals(last) && pos == position) return;
        close();
        last = s;
        position = pos;
        if (!local(s) || pos < 1) return;
        int separator = s.indexOf(' ', s.indexOf('/'));
        if (separator < 0 || pos <= separator) return;
        int start = pos;
        while (start > 0
                && (Character.isLetterOrDigit(s.charAt(start - 1)) || s.charAt(start - 1) == '_'))
            start--;
        // Include a single @ in a position recipient, never in other completion contexts.
        String[] head = s.substring(0, start).trim().split("\\s+");
        boolean location =
                head.length >= 2
                        && ("here".equalsIgnoreCase(head[1]) || "look".equalsIgnoreCase(head[1]));
        if (location) {
            while (start > 0 && !Character.isWhitespace(s.charAt(start - 1))) start--;
        }
        prefix = s.substring(0, start);
        if (prefix.endsWith("@") || prefix.endsWith("~")) return;
        int end = pos;
        while (end < s.length()
                && (Character.isLetterOrDigit(s.charAt(end)) || s.charAt(end) == '_')) end++;
        if (location) while (end < s.length() && !Character.isWhitespace(s.charAt(end))) end++;
        suffix = s.substring(end);
        String part = s.substring(start, pos);
        String[] words = prefix.trim().split("\\s+");
        Set<String> list = new LinkedHashSet<>();
        if (words.length == 2 && (words[1].equals("help") || words[1].equals("?"))) {
            for (int i = 1; i <= Commands.helpPageCount(); i++) list.add(Integer.toString(i));
            list.add("all");
            list.addAll(Builtins.functionNames());
            for (String name : context.functions.names())
                if (name.regionMatches(true, 0, part, 0, part.length())) list.add(name);
        } else if (location && words.length >= 2) {
            boolean first = words.length == 2;
            boolean afterDigits =
                    words.length == 3 && PositionCommand.precision(Shortcuts.normalize(words[2]));
            boolean lastArg = suffix.trim().isEmpty();
            if (lastArg && (first || afterDigits)) list.add("@a");
            if (first) for (int i = 0; i <= 12; i++) list.add(Integer.toString(i));
            if (lastArg && (first || afterDigits) && !part.startsWith("@")) {
                for (String name : client.playerNames())
                    if (PositionCommand.player(name, afterDigits)) list.add(name);
            }
        } else if (words.length == 2 && words[1].equals("config")) {
            Collections.addAll(
                    list,
                    "fraction_limit",
                    "decimal_digits",
                    "angle_mode",
                    "dimension_mode",
                    "display_above",
                    "short_command",
                    "exact_digits");
        } else if (words.length == 3 && words[1].equals("config")) {
            switch (words[2]) {
                case "dimension_mode":
                    Collections.addAll(list, "auto", "both", "off");
                    break;
                case "angle_mode":
                    Collections.addAll(list, "deg", "rad", "auto");
                    break;
                case "display_above":
                case "short_command":
                    Collections.addAll(list, "true", "false");
                    break;
                case "decimal_digits":
                    Collections.addAll(list, "12", "1", "15");
                    break;
                default:
                    Collections.addAll(list, "int64", "12", "19");
            }
        } else {
            if (prefix.matches("/(c|calctool) +")) Collections.addAll(list, Commands.KEYWORDS);
            if (!part.isEmpty() && !prefix.trim().endsWith(" del")) {
                list.addAll(Builtins.functionNames());
                list.addAll(Builtins.constantNames());
            }
            if ((!part.isEmpty() && !Character.isDigit(part.charAt(0)))
                    || prefix.matches("/(c|calctool) +(del +)?"))
                for (String name : context.functions.names())
                    if (name.regionMatches(true, 0, part, 0, part.length())) list.add(name);
        }
        options = new ArrayList<>();
        for (String candidate : list)
            if (candidate.regionMatches(true, 0, part, 0, part.length())
                    && !candidate.equals(part)
                    && prefix.length() + candidate.length() + suffix.length()
                            <= ChatHelper.MAX_LENGTH) options.add(candidate);
        selected = -1;
    }

    /** Null lets vanilla handle the key. Cursor is returned via cursor(). */
    public String tab(String s, int pos, boolean shift, boolean vanilla) {
        if (pos < 0 || pos > s.length()) return null;
        observe(s, pos);
        if (!shift && pos == s.length() && (s.equals("/c") || s.equals("/calctool")) && local(s)) {
            String next = s + " ";
            observe(next, next.length());
            return next;
        }
        boolean slash = s.trim().startsWith("/");
        if (slash && shift) {
            TabController.Outcome out = session.tab(s, pos, client, false);
            context.warnConflicts(line -> client.line(line, null));
            if (out != null) {
                options = Collections.emptyList();
                position = out.cursor;
                return last = out.text;
            }
            if (local(s) && session.lastMessage() != null && options.isEmpty())
                client.hint(session.lastMessage());
        }
        if (local(s)) {
            if (options.isEmpty()) return null;
            selected =
                    Math.floorMod(
                            selected < 0 ? (shift ? -1 : 0) : selected + (shift ? -1 : 1),
                            options.size());
            completion = prefix + options.get(selected);
            position = completion.length();
            return last = completion + suffix;
        }
        if (vanilla || slash) return null;
        TabController.Outcome out = session.tab(s, pos, client, shift);
        context.warnConflicts(line -> client.line(line, null));
        if (out == null) {
            if (session.lastMessage() != null) client.hint(session.lastMessage());
            return null;
        }
        position = out.cursor;
        return last = out.text;
    }

    public boolean hideSuggestions(String s, int pos) {
        return local(s)
                || (context.config.displayAbove
                        && s.equals(last)
                        && pos == position
                        && session.tabs().isCycleActive());
    }

    public int cursor() {
        return position;
    }

    public void paint(
            Canvas c,
            String text,
            int pos,
            java.util.function.IntUnaryOperator screenX,
            int bottom,
            int screenWidth,
            boolean vanilla) {
        if (pos < 0 || pos > text.length()) return;
        observe(text, pos);
        if (!context.config.displayAbove || (vanilla && !hideSuggestions(text, pos))) return;
        List<String> lines = session.previewAsync(text, pos, client);
        if (lines.isEmpty() && !options.isEmpty()) {
            lines = new ArrayList<>();
            int from = Math.max(0, selected - 4);
            for (int i = from; i < Math.min(options.size(), from + 5); i++)
                lines.add((i == selected ? "§e▶ " : "§7  ") + options.get(i));
        }
        if (lines.isEmpty()) return;
        int x = screenX.applyAsInt(session.previewStart(text, pos));
        int max = Math.max(10, screenWidth - 12), width = 0;
        List<String> visible = new ArrayList<>();
        for (String raw : lines) {
            String line = raw;
            if (c.width(line) > max) {
                int lo = 0, hi = line.length();
                while (lo + 1 < hi) {
                    int mid = (lo + hi) / 2;
                    if (c.width(line.substring(0, mid) + "…") <= max) lo = mid;
                    else hi = mid;
                }
                line = line.substring(0, lo) + "…";
            }
            visible.add(line);
            width = Math.max(width, c.width(line));
        }
        x = Math.max(5, Math.min(x, screenWidth - width - 5));
        int y = bottom - visible.size() * 11 - 3;
        c.fill(x - 3, y - 2, x + width + 3, bottom - 2, 0xD0101010);
        for (String line : visible) {
            if (line.startsWith("§e▶")) c.fill(x - 3, y - 1, x + width + 3, y + 10, 0x903F4770);
            c.draw(line, x, y);
            y += 11;
        }
    }
}
