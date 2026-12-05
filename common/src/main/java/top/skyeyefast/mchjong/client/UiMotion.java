package top.skyeyefast.mchjong.client;

import net.minecraft.Util;

/**
 * Short interface motion: entrances slide and fade over at most 250 ms, lists stagger by about 55 ms. Callers keep
 * start times on long-lived objects such as screens, because widgets are rebuilt. When animations are turned off in
 * the personal settings every progress value is complete, so content appears in its final state at once.
 */
final class UiMotion {
    static final long SLIDE = 240, STAGGER = 55;

    private UiMotion() {}

    /** Progress from 0 to 1 of a motion that started at {@code startMs} (Util.getMillis) and lasts {@code durationMs}. */
    static float progress(long startMs, long durationMs) {
        if (!TableSettings.get().animations || durationMs <= 0) return 1;
        return net.minecraft.util.Mth.clamp((Util.getMillis() - startMs) / (float) durationMs, 0f, 1f);
    }

    /** Start time of the {@code index}th item in a list that enters one item after another. */
    static long stagger(long startMs, int index, long stepMs) { return startMs + index * stepMs; }

    /** Quintic deceleration: launches briskly and settles gently without a linear tail. */
    static float easeOut(float t) {
        float u = 1 - net.minecraft.util.Mth.clamp(t, 0, 1);
        float u2 = u * u;
        return 1 - u2 * u2 * u;
    }

    /** Quadratic acceleration, for exit fades. */
    static float easeIn(float t) {
        float c = net.minecraft.util.Mth.clamp(t, 0, 1);
        return c * c;
    }

    /** Overshoots slightly before settling, for impacts such as stamps. */
    static float easeOutBack(float t) {
        float c = 1.70158f, u = net.minecraft.util.Mth.clamp(t, 0, 1) - 1;
        return 1 + (c + 1) * u * u * u + c * u * u;
    }

    /** Remaining sub-pixel offset of an element that travels {@code distance} while decelerating. */
    static float slideOffset(float progress, float distance) { return (1 - easeOut(progress)) * distance; }

    /** Remaining offset in whole pixels of an element that travels {@code distance} while decelerating. */
    static int slide(float progress, int distance) { return Math.round(slideOffset(progress, distance)); }

    /** Eased fade-in factor that reaches full opacity before the slide finishes settling. */
    static float alpha(float progress) {
        float u = 1 - Math.min(1, net.minecraft.util.Mth.clamp(progress, 0, 1) * 1.35f);
        return 1 - u * u * u;
    }
}
