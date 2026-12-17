package top.skyeyefast.mchjong.engine;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import static top.skyeyefast.mchjong.engine.RiichiRuleOption.*;

/** A complete immutable rules snapshot. Presets supply values, never hidden runtime exceptions. */
public record RiichiRules(RiichiPreset preset, Map<RiichiRuleOption, Integer> settings, YakuSelection yakuSelection)
    implements TableRules {
    public RiichiRules {
        Objects.requireNonNull(preset);
        Objects.requireNonNull(yakuSelection);
        if (yakuSelection.variant() != MahjongVariant.RIICHI) throw new IllegalArgumentException("Not a Riichi award set");
        if (preset.players() == 3 && yakuSelection.sets().stream().anyMatch(s -> s.id().equals(BuiltinYakuSets.MAHJONG_SOUL_ANCIENT_ID)))
            throw new IllegalArgumentException("Mahjong Soul ancient awards require four players");
        var copy = new EnumMap<RiichiRuleOption, Integer>(RiichiRuleOption.class);
        copy.putAll(settings);
        if (copy.size() != RiichiRuleOption.values().length) throw new IllegalArgumentException("Incomplete rules");
        for (var option : RiichiRuleOption.values()) {
            var value = copy.get(option);
            if (value == null || !option.valid(value)) throw new IllegalArgumentException("Invalid rule: " + option);
            // Old Washizu templates could toggle pao and north robbery without changing play.
            if (!option.applicable(preset)) copy.put(option, option.defaultValue(preset));
        }
        settings = java.util.Collections.unmodifiableMap(copy);
    }

    public static RiichiRules from(RiichiPreset preset) {
        var values = new EnumMap<RiichiRuleOption, Integer>(RiichiRuleOption.class);
        for (var option : RiichiRuleOption.values()) values.put(option, option.defaultValue(preset));
        return new RiichiRules(preset, values, YakuSelection.defaults(MahjongVariant.RIICHI));
    }
    public int get(RiichiRuleOption option) { return settings.get(option); }
    public boolean enabled(RiichiRuleOption option) { return get(option) != 0; }
    public RiichiRules with(RiichiRuleOption option, int value) {
        var values = new EnumMap<>(settings);
        values.put(option, value);
        return new RiichiRules(preset, values, yakuSelection);
    }
    public RiichiRules withYakuSelection(YakuSelection value) { return new RiichiRules(preset, settings, value); }
    public boolean custom() {
        return !yakuSelection.isDefault() || settings.entrySet().stream().anyMatch(entry -> !preset.adjustable(entry.getKey())
            && entry.getValue() != entry.getKey().defaultValue(preset));
    }

    /** Retain supported table variants while replacing all fixed rules with the new preset. */
    public RiichiRules withPreset(RiichiPreset next) {
        var config = next.config();
        for (var option : RiichiRuleOption.values())
            if (next.adjustable(option)) config = config.with(option, get(option));
        return config;
    }
    public String name() { return custom() ? "CUSTOM_" + preset.name() : preset.name(); }
    public String translationKey() { return custom() ? "rules.mchjong.custom" : preset.translationKey(); }
    public int players() { return preset.players(); }
    public boolean sanma() { return players() == 3; }
    public int startingPoints() { return get(STARTING_POINTS); }
    public int returnPoints() { return get(RETURN_POINTS); }
    public int targetPoints() { return get(TARGET_POINTS); }
    public boolean floatingPlacement() { return enabled(FLOATING_PLACEMENT); }
    public boolean sharedRanks() { return enabled(SHARED_RANKS); }
    public boolean roundSharedPlacement() { return enabled(ROUND_SHARED_PLACEMENT); }
    public boolean awardFinalDeposits() { return enabled(AWARD_FINAL_DEPOSITS); }
    public int[] placementPoints(int floating) {
        int[] points = new int[players()];
        for (int rank = 0; rank < points.length; rank++)
            points[rank] = get(RiichiRuleOption.placement(floatingPlacement() ? floating : -1, rank));
        return points;
    }
    public boolean kuitan() { return enabled(KUITAN); }
    public int minHan() { return get(MIN_HAN); }
    public boolean ippatsuCountsTowardMinimum() { return enabled(IPPATSU_COUNTS_TOWARD_MINIMUM); }
    public int matchLength() { return get(MATCH_LENGTH); }
    public int scheduledRounds() { return matchLength() * players(); }
    public boolean ippatsu() { return enabled(IPPATSU); }
    public boolean uraDora() { return enabled(URA_DORA); }
    public boolean kanDora() { return enabled(KAN_DORA); }
    public boolean kazoeYakuman() { return enabled(KAZOE_YAKUMAN); }
    public boolean kiriageMangan() { return enabled(KIRIAGE_MANGAN); }
    public boolean doubleYakuman() { return enabled(DOUBLE_YAKUMAN); }
    public boolean compoundYakuman() { return enabled(COMPOUND_YAKUMAN); }
    public boolean doubleWindPairFu() { return enabled(DOUBLE_WIND_PAIR_FU); }
    public boolean renhouMangan() { return enabled(RENHOU_MANGAN) && yakuSelection.enabled(YakuCatalog.awardId("Renhou")); }
    public boolean allows(RedFives reds) {
        return reds == redFives();
    }
    public RedFives redFives() { return RedFives.values()[get(RED_FIVES)]; }
    public boolean headBump() { return enabled(HEAD_BUMP); }
    public boolean tripleRonDraw() { return enabled(TRIPLE_RON_DRAW); }
    public boolean bankruptcy() { return enabled(BANKRUPTCY); }
    public boolean abortiveDraws() { return enabled(ABORTIVE_DRAWS); }
    public boolean nagashiMangan() { return enabled(NAGASHI_MANGAN) && yakuSelection.enabled(YakuCatalog.awardId("Nagashi")); }
    public boolean nagashiAllowsCalls() { return enabled(NAGASHI_ALLOWS_CALLS); }
    public boolean agariYame() { return enabled(AGARI_YAME); }
    public boolean extension() { return enabled(EXTENSION); }
    public boolean formalTenpaiIgnoresMelds() { return enabled(FORMAL_TENPAI_IGNORES_MELDS); }
    public int minRiichiWall() { return get(MIN_RIICHI_WALL); }
    public boolean needsRiichiDeposit() { return enabled(NEEDS_RIICHI_DEPOSIT); }
    public boolean riichiKanKeepsMelds() { return enabled(RIICHI_KAN_KEEPS_MELDS); }
    public boolean riichiKanKeepsYaku() { return enabled(RIICHI_KAN_KEEPS_YAKU); }
    public boolean robConcealedKan() { return enabled(ROB_CONCEALED_KAN); }
    public boolean robNorthWithoutKokushi() { return enabled(ROB_NORTH_WITHOUT_KOKUSHI); }
    public boolean delayedOpenKanDora() { return enabled(DELAYED_OPEN_KAN_DORA); }
    public int replacementCapacity() { return get(REPLACEMENT_CAPACITY); }
    public boolean drawsClearFuriten() { return enabled(DRAWS_CLEAR_FURITEN); }
    public boolean callsClearFuriten() { return enabled(CALLS_CLEAR_FURITEN); }
    public boolean yakulessFuriten() { return enabled(YAKULESS_FURITEN); }
    public boolean pao() { return preset.pao(); }
    public boolean holeWall() { return preset.holeWall(); }
    public boolean allowsExternalBots() { return preset.allowsExternalBots(); }
    /** Copy 0 of each kind is opaque in Washizu mahjong; copies 1-3 are glass. */
    public boolean glassTile(int id) {
        return preset == RiichiPreset.WASHIZU && id >= 0 && !Tile.isFlower(id) && Tile.physicalId(id) % 4 != 0;
    }
    /** Hand sort order: glass tiles before opaque tiles in Washizu mahjong, otherwise {@link Tile#ORDER}. */
    public Comparator<Integer> handOrder() {
        return preset == RiichiPreset.WASHIZU
            ? Comparator.<Integer, Boolean>comparing(tile -> !glassTile(tile)).thenComparing(Tile.ORDER)
            : Tile.ORDER;
    }
    public boolean suukantsuPao() { return enabled(SUUKANTSU_PAO); }
    public boolean wholeHandPao() { return enabled(WHOLE_HAND_PAO); }
    public boolean paoRonHonbaByDiscarder() { return enabled(PAO_RON_HONBA_BY_DISCARDER); }
    public boolean paoTsumoHonbaShared() { return enabled(PAO_TSUMO_HONBA_SHARED); }
    public int washizuHanchan() { return get(WASHIZU_HANCHAN); }
    public int washizuChallengerStake() { return get(WASHIZU_CHALLENGER_STAKE); }
    public int washizuDefenderStake() { return get(WASHIZU_DEFENDER_STAKE); }
}
