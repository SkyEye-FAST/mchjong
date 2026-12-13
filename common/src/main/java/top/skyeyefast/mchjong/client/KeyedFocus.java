package top.skyeyefast.mchjong.client;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;

/**
 * Tracks logical keys for widgets across {@link Screen#rebuildWidgets()} and post-click focus handoff so rebuilt
 * screens keep focus on the matching control instead of falling back to an unrelated or detached widget.
 */
final class KeyedFocus {
    private final Map<AbstractWidget, String> keys = new IdentityHashMap<>();
    private Map<AbstractWidget, String> previousKeys = Map.of();

    /** Clears current-build widget keys at the start of {@link Screen#init()}; preserves previous-build keys. */
    void clear() { keys.clear(); }

    /** Associates {@code key} with {@code widget} for the current build and returns {@code widget}. */
    <T extends AbstractWidget> T track(String key, T widget) {
        keys.put(widget, key);
        return widget;
    }

    /**
     * Snapshots current-build keys for post-click lookup after the rebuild and returns the focused widget's key, or
     * {@code null} when no keyed widget is focused. Call immediately before {@code super.rebuildWidgets()}.
     */
    String beforeRebuild(Screen screen) {
        previousKeys = new IdentityHashMap<>(keys);
        return screen.getFocused() instanceof AbstractWidget widget ? keys.get(widget) : null;
    }

    /** Focuses the active, visible widget in {@code screen} matching {@code key}, or clears focus when none matches. */
    void restore(Screen screen, String key) {
        restore(screen, key, null);
    }

    /**
     * Focuses the active, visible widget in {@code screen} matching {@code key}, trying {@code fallback.apply(key)}
     * when {@code key} is non-null and has no active, visible match. Clears focus when neither matches or {@code key}
     * is {@code null}.
     */
    void restore(Screen screen, String key, UnaryOperator<String> fallback) {
        AbstractWidget target = find(screen, key);
        if (target == null && key != null && fallback != null) {
            target = find(screen, fallback.apply(key));
        }
        screen.setFocused(target);
    }

    /**
     * Moves focus off a pre-rebuild widget left focused by {@code ContainerEventHandler.mouseClicked} after a click
     * callback triggered {@link Screen#rebuildWidgets()}. Call when {@code super.mouseClicked} returns {@code true}.
     */
    void afterClick(Screen screen) {
        afterClick(screen, null);
    }

    /** Variant of {@link #afterClick(Screen)} applying {@code fallback} when the clicked key's replacement is inactive. */
    void afterClick(Screen screen, UnaryOperator<String> fallback) {
        if (screen.getFocused() instanceof AbstractWidget widget && !screen.children().contains(widget)) {
            restore(screen, previousKeys.get(widget), fallback);
        }
    }

    /** Returns the active, visible widget in {@code screen} tracked under {@code key}, or {@code null}. */
    AbstractWidget find(Screen screen, String key) {
        if (key == null) return null;
        for (var child : screen.children()) {
            if (child instanceof AbstractWidget widget && widget.isActive() && widget.isVisible()
                    && key.equals(keys.get(widget))) {
                return widget;
            }
        }
        return null;
    }
}
