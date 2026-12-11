package top.skyeyefast.mchjong.engine;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;

public final class VariantDefinitions {
    private static final Map<MahjongVariant, VariantDefinition> BY_VARIANT = new LinkedHashMap<>();
    private static List<MahjongVariant> variants;
    private static List<VariantDefinition> definitions;
    private static List<FreePlayProfile> freePlayProfiles;
    private static Map<String, FreePlayProfile> freePlayProfilesById;

    static {
        register(new RiichiDefinition());
        register(new McrDefinition());
        register(new SichuanDefinition());
        register(new TaiwanDefinition());
        register(new HongKongDefinition());
        register(new ZungJungDefinition());
        register(new FreePlayDefinition());
    }

    private VariantDefinitions() {}

    /** Adds a definition during loader initialization, before the first registry read. */
    @VariantApi
    public static synchronized void register(VariantDefinition definition) {
        if (definitions != null) throw new IllegalStateException("Variant definitions are frozen");
        var variant = Objects.requireNonNull(definition.variant(), "Missing variant identity");
        // MahjongVariant.declare interns persisted names, so this also rejects duplicate names.
        if (BY_VARIANT.putIfAbsent(variant, definition) != null)
            throw new IllegalStateException("Duplicate variant definition: " + variant);
    }

    private static void freeze() {
        if (definitions != null) return;
        variants = List.copyOf(BY_VARIANT.keySet());
        definitions = List.copyOf(BY_VARIANT.values());
    }

    static synchronized VariantDefinition get(MahjongVariant variant) {
        freeze();
        return Objects.requireNonNull(BY_VARIANT.get(variant), "Missing variant definition");
    }

    static synchronized List<VariantDefinition> all() { freeze(); return definitions; }
    static synchronized List<MahjongVariant> variants() { freeze(); return variants; }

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
        return all().stream().flatMap(definition -> definition.debugRigs().stream()).distinct().toList();
    }

    public static List<Integer> seatCounts(MahjongVariant variant) {
        return get(variant).seatCounts().stream().sorted().toList();
    }

    public static boolean supportsSeatCount(MahjongVariant variant, int seats) { return get(variant).seatCounts().contains(seats); }

    public static boolean keepsRecords(MahjongVariant variant) { return get(variant).keepsRecords(); }

    public static synchronized List<FreePlayProfile> freePlayProfiles() {
        if (freePlayProfiles == null) {
            var byId = new LinkedHashMap<String, FreePlayProfile>();
            for (var definition : all()) {
                for (var profile : definition.freePlayProfiles()) {
                    Objects.requireNonNull(profile, "Null free play profile");
                    if (byId.putIfAbsent(profile.id(), profile) != null)
                        throw new IllegalStateException("Duplicate free play profile: " + profile.id());
                }
            }
            freePlayProfilesById = Map.copyOf(byId);
            freePlayProfiles = List.copyOf(byId.values());
        }
        return freePlayProfiles;
    }

    public static synchronized Optional<FreePlayProfile> freePlayProfile(String id) {
        freePlayProfiles();
        return id == null ? Optional.empty() : Optional.ofNullable(freePlayProfilesById.get(id));
    }

    public static MatchSummary summarize(ReplayMatch match, int seat) {
        return get(match.variant()).summarize(match, seat);
    }
}
