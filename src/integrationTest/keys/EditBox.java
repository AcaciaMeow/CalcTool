// SPDX-License-Identifier: MPL-2.0

package net.minecraft.client.gui.components;

// Window-free widget for the packaged ChatMixin handler.
public final class EditBox {
    private String text;
    private int cursor;

    public String getValue() {
        return text;
    }

    public int getCursorPosition() {
        return cursor;
    }

    public void setValue(String s) {
        text = s;
        cursor = s.length();
    }

    public void setCursorPosition(int n) {
        cursor = n;
    }

    public void setHighlightPos(int n) {
        if (n != cursor) throw new AssertionError("selection");
    }
}
