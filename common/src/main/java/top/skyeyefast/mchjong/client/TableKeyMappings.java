package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/** Client key bindings for live mahjong tables. */
public final class TableKeyMappings {
    public static final String CATEGORY = "key.categories.mchjong";
    public static final KeyMapping TOGGLE_VIEW = new KeyMapping(
        "key.mchjong.toggle_view", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY);
    public static final KeyMapping PASS = new KeyMapping(
        "key.mchjong.pass", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_X, CATEGORY);
    public static final KeyMapping AUTO_WIN = new KeyMapping(
        "key.mchjong.auto_win", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);
    public static final KeyMapping NO_CALLS = new KeyMapping(
        "key.mchjong.no_calls", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);
    public static final KeyMapping AUTO_DISCARD = new KeyMapping(
        "key.mchjong.auto_discard", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);

    private static final List<KeyMapping> ALL = List.of(TOGGLE_VIEW, PASS, AUTO_WIN, NO_CALLS, AUTO_DISCARD);

    private TableKeyMappings() {}

    public static List<KeyMapping> all() {
        return ALL;
    }

    static boolean matches(KeyMapping mapping, int key, int scanCode) {
        return !mapping.isUnbound() && mapping.matches(key, scanCode);
    }

    static String automationKey(int key, int scanCode) {
        if (matches(AUTO_WIN, key, scanCode)) return "ui.mchjong.auto_win";
        if (matches(NO_CALLS, key, scanCode)) return "ui.mchjong.no_calls";
        if (matches(AUTO_DISCARD, key, scanCode)) return "ui.mchjong.auto_discard";
        return null;
    }

    static int cycleSelection(List<Integer> hand, int current, int step) {
        if (hand.isEmpty()) return -1;
        int index = hand.indexOf(current);
        if (index < 0) return step >= 0 ? hand.getFirst() : hand.getLast();
        return hand.get(Math.floorMod(index + step, hand.size()));
    }
}
