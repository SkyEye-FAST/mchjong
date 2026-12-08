package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/** Client key bindings for live mahjong tables. */
public final class TableKeyMappings {
    public static final KeyMapping.Category CATEGORY = new KeyMapping.Category(
        Identifier.fromNamespaceAndPath("mchjong", "table"));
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

    static boolean matches(KeyMapping mapping, KeyEvent event) {
        return !mapping.isUnbound() && mapping.matches(event);
    }

    static boolean matchesMouse(KeyMapping mapping, net.minecraft.client.input.MouseButtonEvent event) {
        return !mapping.isUnbound() && mapping.matchesMouse(event);
    }

    static String automationKey(KeyEvent event) {
        if (matches(AUTO_WIN, event)) return "ui.mchjong.auto_win";
        if (matches(NO_CALLS, event)) return "ui.mchjong.no_calls";
        if (matches(AUTO_DISCARD, event)) return "ui.mchjong.auto_discard";
        return null;
    }

    static String automationMouseKey(net.minecraft.client.input.MouseButtonEvent event) {
        if (matchesMouse(AUTO_WIN, event)) return "ui.mchjong.auto_win";
        if (matchesMouse(NO_CALLS, event)) return "ui.mchjong.no_calls";
        if (matchesMouse(AUTO_DISCARD, event)) return "ui.mchjong.auto_discard";
        return null;
    }

    static KeyMapping automationMapping(String key) {
        return switch (key) {
            case "ui.mchjong.auto_win" -> AUTO_WIN;
            case "ui.mchjong.no_calls" -> NO_CALLS;
            case "ui.mchjong.auto_discard" -> AUTO_DISCARD;
            default -> null;
        };
    }

    static Component keyHint(KeyMapping mapping) {
        if (mapping == null || mapping.isUnbound()) return null;
        return Component.translatable("ui.mchjong.shortcut", mapping.getTranslatedKeyMessage());
    }

    static Component withShortcut(Component label, KeyMapping mapping) {
        Component hint = keyHint(mapping);
        return hint == null ? label : label.copy().append("\n").append(hint);
    }

    static Component withKeyText(Component label, String keyText) {
        if (keyText == null || keyText.isEmpty()) return label;
        return label.copy().append("\n").append(Component.translatable("ui.mchjong.shortcut", Component.literal(keyText)));
    }

    static int cycleSelection(List<Integer> hand, int current, int step) {
        if (hand.isEmpty()) return -1;
        int index = hand.indexOf(current);
        if (index < 0) return step >= 0 ? hand.getFirst() : hand.getLast();
        return hand.get(Math.floorMod(index + step, hand.size()));
    }
}
