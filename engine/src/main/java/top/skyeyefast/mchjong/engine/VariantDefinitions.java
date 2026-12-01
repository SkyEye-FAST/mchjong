package top.skyeyefast.mchjong.engine;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;

public final class VariantDefinitions {
    private static final List<VariantDefinition> ALL = List.of(
        new RiichiDefinition(),
        new McrDefinition(),
        new SichuanDefinition(),
        new TaiwanDefinition()
    );
    private static final Map<MahjongVariant, VariantDefinition> BY_VARIANT = new EnumMap<>(MahjongVariant.class);

    static {
        for (var definition : ALL) {
            if (BY_VARIANT.putIfAbsent(definition.variant(), definition) != null)
                throw new IllegalStateException("Duplicate variant definition: " + definition.variant());
        }
        if (BY_VARIANT.size() != MahjongVariant.values().length)
            throw new IllegalStateException("Missing variant definition");
    }

    private VariantDefinitions() {}

    static VariantDefinition get(MahjongVariant variant) {
        return Objects.requireNonNull(BY_VARIANT.get(variant), "Missing variant definition");
    }

    static List<VariantDefinition> all() { return ALL; }

    public static TableSession createDefaultSession(UUID tableId, long seed) {
        return new RiichiSession(tableId, RiichiSession.initialRules(), seed);
    }

    public static TableSession createDebugSession(UUID tableId, long seed, MahjongVariant variant, String preset) {
        return get(variant).createDebugSession(tableId, seed, preset);
    }

    public static List<String> debugPresets(MahjongVariant variant, boolean includeThreePlayer) {
        return get(variant).debugPresets(includeThreePlayer);
    }

    public static List<String> debugRigs() {
        return ALL.stream().flatMap(definition -> definition.debugRigs().stream()).distinct().toList();
    }

    public static List<Integer> seatCounts(MahjongVariant variant) {
        return get(variant).seatCounts().stream().sorted().toList();
    }

    public static boolean supportsSeatCount(MahjongVariant variant, int seats) { return get(variant).seatCounts().contains(seats); }

    public static MatchSummary summarize(ReplayMatch match, int seat) {
        return get(match.variant()).summarize(match, seat);
    }
}
