// SPDX-License-Identifier: MPL-2.0

package net.minecraft.client.gui.screens;

import ca.calctool.client.Game;
import ca.calctool.hooks.ChatMixin;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;

import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Actual packaged handler and game KeyEvents. Only the UI and chat sink are replaced. */
public class ChatScreen extends ChatMixin {
    private final List<String> failures = new ArrayList<>();
    private boolean closed;

    public void onClose() {
        closed = true;
        Game.bridge().close();
    }

    private void press(String text, int key, int mods, String expected, boolean submit)
            throws Exception {
        Game.bridge().close();
        Game.history.clear();
        Game.replies.clear();
        closed = false;
        input = new EditBox();
        input.setValue(text);
        Method handler =
                ChatMixin.class.getDeclaredMethod(
                        "calctool$key", KeyEvent.class, CallbackInfoReturnable.class);
        handler.setAccessible(true);
        CallbackInfoReturnable<Boolean> result = new CallbackInfoReturnable<>("keyPressed", true);
        int symbol = key == InputConstants.KEY_TAB ? 9 : key == InputConstants.KEY_RETURN ? 13 : 0;
        // 26.4 adds a fourth "repeat" parameter.
        var constructor = KeyEvent.class.getConstructors()[0];
        Object event =
                constructor.getParameterCount() == 4
                        ? constructor.newInstance(key, symbol, mods, false)
                        : constructor.newInstance(key, symbol, mods);
        handler.invoke(this, event, result);
        boolean handled = expected != null;
        if (result.isCancelled() != handled
                || (handled && !Boolean.TRUE.equals(result.getReturnValue()))
                || !(handled ? expected : text).equals(input.getValue())
                || closed != submit
                || (submit && (Game.replies.isEmpty() || !Game.history.equals(List.of(text))))
                || (!submit && (!Game.replies.isEmpty() || !Game.history.isEmpty())))
            failures.add(
                    text
                            + " key="
                            + key
                            + " mods="
                            + mods
                            + " handled="
                            + result.isCancelled()
                            + " after="
                            + input.getValue());
    }

    private void run() throws Exception {
        int tab = InputConstants.KEY_TAB;
        press("/c", InputConstants.KEY_RETURN, 0, "", true);
        press("/c help", InputConstants.KEY_NUMPADENTER, 0, "", true);
        press("/calctool 1+2", InputConstants.KEY_RETURN, 0, "", true);
        press("/c here @", tab, 0, "/c here @a", false);
        press("/calctool look 2 ", tab, 0, "/calctool look 2 @a", false);
        press("/c here 2 Al", tab, 0, "/c here 2 Alex", false);
        press("/c he", tab, 0, "/c help", false);
        press("/c", tab, 0, "/c ", false);
        press("/c 1+2", tab, 1, "/c 3", false);
        press("1+2", tab, 0, "3", false);
        press("/say test", InputConstants.KEY_RETURN, 0, null, false);
        press("/clear", tab, 0, null, false);
        if (InputConstants.MOD_SHIFT == 3) {
            press("/c 1+2", tab, 2, "/c 3", false);
            press("//expand 6*7", tab, 2, "//expand 42", false);
            press("/c he", 258, 0, null, false);
            press("/c", 257, 0, null, false);
        }
        Method navigate =
                ChatMixin.class.getDeclaredMethod(
                        "calctool$navigate", String.class, boolean.class, CallbackInfo.class);
        navigate.setAccessible(true);
        for (String value :
                List.of(
                        "/calctool help",
                        "/calctool help 2",
                        "/calctool help log",
                        "/c 3+4",
                        "/calctool del f",
                        "/calctool help 2 @a")) {
            Game.replies.clear();
            Game.history.clear();
            CallbackInfo ci = new CallbackInfo("insertText", true);
            navigate.invoke(this, value, true, ci);
            boolean nav = value.startsWith("/calctool help") && !value.endsWith("@a");
            if (ci.isCancelled() != nav || Game.replies.isEmpty() == nav || !Game.history.isEmpty())
                failures.add(value);
        }
        if (!failures.isEmpty()) throw new AssertionError(failures);
        System.out.println(
                "KEY EVENTS PASS tab="
                        + tab
                        + " enter="
                        + InputConstants.KEY_RETURN
                        + " keypad="
                        + InputConstants.KEY_NUMPADENTER
                        + " shift="
                        + InputConstants.MOD_SHIFT);
    }

    public static void main(String[] args) throws Exception {
        new ChatScreen().run();
    }
}
