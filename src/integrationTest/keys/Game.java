// SPDX-License-Identifier: MPL-2.0

package ca.calctool.client;

import ca.calctool.platform.ChatBridge;
import ca.calctool.text.Shortcuts;

import java.nio.file.Paths;
import java.util.*;

public final class Game implements ChatBridge.Client {
    public static final List<String> replies = new ArrayList<>();
    public static final List<String> history = new ArrayList<>();
    private static final ChatBridge bridge =
            new ChatBridge(new Game(), Paths.get(System.getProperty("test.config")));

    public static ChatBridge bridge() {
        return bridge;
    }

    public static void history(String s) {
        history.add(s);
    }

    public void line(String s, List<String> copies) {
        replies.add(s);
    }

    public void sendCommand(String cmd) {
        throw new AssertionError("Unexpected command: " + cmd);
    }

    public Collection<String> playerNames() {
        return Arrays.asList("Alex", "2");
    }

    public void send(String s) {
        throw new AssertionError("Unexpected broadcast: " + s);
    }

    public void hint(String s) {
        throw new AssertionError(s);
    }

    public double x() {
        return 0;
    }

    public double y() {
        return 0;
    }

    public double z() {
        return 0;
    }

    public double yaw() {
        return 0;
    }

    public double pitch() {
        return 0;
    }

    public Shortcuts.Hit raycast() {
        return null;
    }
}
