package top.skyeyefast.mchjong.client;

import net.minecraft.Util;

/**
 * Short interface motion: entrances slide and fade over at most 250 ms, lists stagger by about 70 ms. Callers keep
 * start times on long-lived objects such as screens, because widgets are rebuilt. When animations are turned off in
 * the personal settings every progress value is complete, so content appears in its final state at once.
 */
final class UiMotion {
    static final long SLIDE = 220, STAGGER = 70;

    private UiMotion() {}

    /** Progress from 0 to 1 of a motion that started at {@code startMs} (Util.getMillis) and lasts {@code durationMs}. */
    static float progress(long startMs, long durationMs) {
        if (!TableSettings.get().animations || durationMs <= 0) return 1;
        return net.minecraft.util.Mth.clamp((Util.getMillis() - startMs) / (float) durationMs, 0f, 1f);
    }

    /** Start time of the {@code index}th item in a list that enters one item after another. */
    static long stagger(long startMs, int index, long stepMs) { return startMs + index * stepMs; }

    static float easeOutCubic(float t) { float u = 1 - t; return 1 - u * u * u; }

    /** Overshoots slightly before settling, for impacts such as stamps. */
    static float easeOutBack(float t) {
        float c = 1.70158f, u = t - 1;
        return 1 + (c + 1) * u * u * u + c * u * u;
    }

    /** Remaining offset in pixels of an element that travels {@code distance} while easing out. */
    static int slide(float progress, int distance) { return Math.round((1 - easeOutCubic(progress)) * distance); }

    /** Fade-in factor that reaches full opacity at two thirds of the motion. */
    static float alpha(float progress) { return Math.min(1, progress * 1.5f); }
}
