package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.engine.stats.RiichiStatistics;
import static top.skyeyefast.mchjong.engine.YakuSet.RewardType.HAN;
import static top.skyeyefast.mchjong.engine.YakuSet.RewardType.YAKUMAN;

final class RiichiDefinition implements VariantDefinition {
    @Override public MahjongVariant variant() { return MahjongVariant.RIICHI; }
    @Override public TableSession createSession(UUID tableId, long seed) {
        return new RiichiSession(tableId, RiichiPreset.MAHJONG_SOUL_4, seed);
    }
    @Override public TableSession createDebugSession(UUID tableId, long seed, String preset) {
        return preset == null ? createSession(tableId, seed) : new RiichiSession(tableId, RiichiPreset.valueOf(preset), seed);
    }
    @Override public List<String> debugPresets(boolean includeThreePlayer) {
        return Arrays.stream(RiichiPreset.values()).filter(preset -> includeThreePlayer || !preset.sanma())
            .map(Enum::name).toList();
    }
    @Override public List<String> debugRigs() { return Arrays.stream(RiichiRig.values()).map(Enum::name).toList(); }
    @Override public Set<Integer> seatCounts() { return Set.of(3, 4); }
    @Override public PaymentMedium paymentMedium() { return PaymentMedium.POINT_STICKS; }
    @Override public boolean supportsConvenienceHints() { return true; }
    @Override public List<FreePlayProfile> freePlayProfiles() {
        return Arrays.stream(RiichiPreset.values()).filter(preset -> preset != RiichiPreset.WASHIZU).map(preset -> {
            var base = preset.config();
            var defaultReds = preset.defaultRedFives();
            var order = new ArrayList<RedFives>();
            order.add(defaultReds);
            for (var reds : new RedFives[]{RedFives.THREE, RedFives.FOUR, RedFives.NONE}) {
                if (reds != defaultReds && preset.allows(reds)) order.add(reds);
            }
            var tileSets = new ArrayList<FreePlayProfile.TileSet>(order.size());
            RiichiSession sample = null;
            for (var reds : order) {
                var rules = base.with(RiichiRuleOption.RED_FIVES, reds.ordinal());
                var candidate = new RiichiSession(FreePlayProfile.TEMPLATE_TABLE, rules, 0L);
                if (sample == null) sample = candidate;
                tileSets.add(new FreePlayProfile.TileSet(rules, candidate.requiredTiles()));
            }
            return new FreePlayProfile(variant().key() + "/" + preset.name().toLowerCase(Locale.ROOT),
                variant(), sample.capacity(), tileSets, diceCount(), 13,
                paymentMedium(), sample.startingPaymentBalance(), true);
        }).toList();
    }

    @Override public JsonObject saveTable(TableSession session, Gson json) {
        return json.toJsonTree(((RiichiSession) session).save()).getAsJsonObject();
    }
    @Override public TableSession restoreTable(JsonObject state) { return RiichiCodec.restore(state); }
    @Override public JsonElement activeReplayState(JsonObject state) { return state.get("game"); }

    @Override public Class<RiichiReplay> replayType() { return RiichiReplay.class; }
    @Override public Class<RiichiRules> replayRulesType() { return RiichiRules.class; }
    @Override public void validateReplayHeader(ReplayMatch.Header header) {
        if (!header.exactScores().isEmpty() || header.names().size() != header.rules(RiichiRules.class).players())
            throw new IllegalArgumentException("Invalid Riichi replay header");
    }
    @Override public void validateReplayHand(ReplayMatch match, int hand) { ReplayPlayback.timeline(match, hand); }
    @Override public MatchSummary summarize(ReplayMatch match, int seat) { return RiichiStatistics.summarize(match, seat); }

    @Override public Optional<AwardVocabulary> awards() { return Optional.of(Awards.VOCABULARY); }

    private static final class Awards {
        private static final Set<String> FIXED_NATIVE_AWARDS = Set.of(YakuCatalog.awardId("Nagashi"), YakuCatalog.awardId("Renhou"));
        private static final AwardVocabulary VOCABULARY = new AwardVocabulary(Set.of("regular", "seven_pairs", "thirteen_orphans"),
            AwardVocabulary.withCommonFlags("riichi", "double_riichi", "ippatsu", "riichi_discard", "after_kong_discard"),
            Set.of(YakuCondition.Type.REDS), Set.of(HAN, YAKUMAN), YakuCatalog.nativeIds(),
            (reward, id) -> YakuCatalog.customExclusionIds().contains(id)
                || reward == YAKUMAN && YakuCatalog.nativeIds().contains(id) && !FIXED_NATIVE_AWARDS.contains(id),
            (reward, excluded) -> reward != HAN || excluded != YAKUMAN);
    }
}
