package top.skyeyefast.mchjong.engine;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiPredicate;

record AwardVocabulary(Set<String> shapes, Set<String> flags, Set<YakuCondition.Type> extraConditions,
                       Set<YakuSet.RewardType> rewards, Set<String> nativeIds,
                       BiPredicate<YakuSet.RewardType, String> nativeExclusion,
                       BiPredicate<YakuSet.RewardType, YakuSet.RewardType> customExclusion) {
    private static final Set<String> COMMON_FLAGS = Set.of("self_draw", "discard", "robbing_kong", "last_draw",
        "last_discard", "kong_replacement", "heavenly_win", "earthly_win", "human_win");

    static Set<String> withCommonFlags(String... extra) {
        var flags = new HashSet<>(COMMON_FLAGS);
        flags.addAll(Set.of(extra));
        return Set.copyOf(flags);
    }

    static AwardVocabulary require(MahjongVariant variant) {
        return VariantDefinitions.get(variant).awards()
            .orElseThrow(() -> new IllegalArgumentException("Unsupported custom award variant"));
    }
}
