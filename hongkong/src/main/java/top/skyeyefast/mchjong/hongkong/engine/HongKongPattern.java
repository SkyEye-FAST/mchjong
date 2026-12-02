package top.skyeyefast.mchjong.hongkong.engine;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The fixed scoring library's award IDs, in rulebook order. */
public enum HongKongPattern {
    ALL_SEQUENCES, SEAT_FLOWER, NO_FLOWERS, COMPLETE_FLOWER_SET, SELF_DRAW,
    DRAGON_TRIPLET, SEAT_WIND, PREVAILING_WIND, MIXED_TERMINALS_AND_HONORS,
    ROBBING_A_KONG, KONG_REPLACEMENT, LAST_WALL_DRAW, CONCEALED_HAND,
    HALF_FLUSH, ALL_TRIPLETS, SMALL_THREE_DRAGONS, SMALL_FLOWER_WIN, BIG_THREE_DRAGONS, FULL_FLUSH,
    ALL_HONORS, SMALL_FOUR_WINDS, BIG_FOUR_WINDS, FOUR_CONCEALED_TRIPLETS, FOUR_KONGS, ALL_TERMINALS,
    HEAVENLY_HAND, EARTHLY_HAND, THIRTEEN_ORPHANS, CONSECUTIVE_KONG_WIN, NINE_GATES, BIG_FLOWER_WIN;

    private static final Map<String, HongKongPattern> BY_ID = Arrays.stream(values())
        .collect(Collectors.toUnmodifiableMap(HongKongPattern::id, Function.identity()));

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static HongKongPattern fromId(String id) {
        var pattern = id == null ? null : BY_ID.get(id);
        if (pattern == null) throw new IllegalArgumentException("Unknown Hong Kong pattern: " + id);
        return pattern;
    }
}
