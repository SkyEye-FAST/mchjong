package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.engine.stats.TaiwanStatistics;

final class TaiwanDefinition implements VariantDefinition {
    @Override public MahjongVariant variant() { return MahjongVariant.TAIWAN; }
    @Override public TableSession createSession(UUID tableId, long seed) { return new TaiwanSession(tableId, seed); }
    @Override public TableSession createDebugSession(UUID tableId, long seed, String preset) {
        return preset == null ? createSession(tableId, seed)
            : new TaiwanSession(tableId, seed, TaiwanPreset.valueOf(preset).rules());
    }
    @Override public List<String> debugPresets(boolean includeThreePlayer) {
        return Arrays.stream(TaiwanPreset.values()).map(Enum::name).toList();
    }
    @Override public int diceCount() { return 3; }
    @Override public boolean supportsConvenienceHints() { return true; }
    @Override public List<FreePlayProfile> freePlayProfiles() {
        return Arrays.stream(TaiwanPreset.values()).map(preset -> {
            var rules = preset.rules();
            var sample = new TaiwanSession(FreePlayProfile.TEMPLATE_TABLE, 0L, rules);
            return new FreePlayProfile(variant().key() + "/" + preset.name().toLowerCase(Locale.ROOT),
                variant(), sample.capacity(),
                List.of(new FreePlayProfile.TileSet(TaiwanGameState.Rules.of(rules), sample.requiredTiles())),
                diceCount(), 16, paymentMedium(), sample.startingPaymentBalance(), false);
        }).toList();
    }

    @Override public JsonObject saveTable(TableSession session, Gson json) {
        var state = json.toJsonTree(((TaiwanSession) session).save()).getAsJsonObject();
        if (!state.get("replay").isJsonNull()) state.add("completed", JsonNull.INSTANCE);
        return state;
    }
    @Override public TableSession restoreTable(JsonObject state) {
        if (!state.get("replay").isJsonNull()) {
            if (!state.get("completed").isJsonNull())
                throw new IllegalArgumentException("Duplicate Taiwan completed hand history");
            var completed = new JsonArray();
            var hands = state.getAsJsonObject("replay").getAsJsonObject(ReplayJson.slot(this)).getAsJsonArray("hands");
            int count = hands.size() - (state.getAsJsonObject("game").get("settlement").isJsonNull() ? 0 : 1);
            // The current hand still belongs to live state until the next deal.
            for (int i = 0; i < count; i++) completed.add(hands.get(i).getAsJsonObject().get("finalState"));
            state.add("completed", completed);
        }
        return TaiwanCodec.restoreTableState(state);
    }

    @Override public Class<TaiwanReplay> replayType() { return TaiwanReplay.class; }
    @Override public Class<TaiwanGameState.Rules> replayRulesType() { return TaiwanGameState.Rules.class; }
    @Override public void validateReplayHeader(ReplayMatch.Header header) {
        if (header.complete() && header.hands() < 16 || !header.finalScores().isEmpty() || !header.hasScoreRanks())
            throw new IllegalArgumentException("Invalid Taiwan replay header");
    }
    @Override public void validateReplayHand(ReplayMatch match, int hand) { TaiwanReplayPlayback.timeline(match, hand); }
    @Override public MatchSummary summarize(ReplayMatch match, int seat) { return TaiwanStatistics.summarize(match, seat); }

    @Override public Optional<AwardVocabulary> awards() { return Optional.of(Awards.VOCABULARY); }

    private static final class Awards {
        private static final Set<String> NATIVE_IDS = Arrays.stream(TaiwanRules.Pattern.values())
            .map(Awards::id).collect(Collectors.toUnmodifiableSet());
        private static final Set<String> EXCLUSION_IDS = Arrays.stream(TaiwanRules.Pattern.values())
            .filter(pattern -> pattern != TaiwanRules.Pattern.EIGHT_FLOWERS && pattern != TaiwanRules.Pattern.SEVEN_ROBS_ONE)
            .map(Awards::id).collect(Collectors.toUnmodifiableSet());
        private static final AwardVocabulary VOCABULARY = new AwardVocabulary(Set.of("regular"),
            AwardVocabulary.withCommonFlags("ready", "heavenly_ready", "earthly_ready", "flower_replacement"),
            Set.of(YakuCondition.Type.FLOWERS), Set.of(YakuSet.RewardType.TAI), NATIVE_IDS,
            (reward, id) -> EXCLUSION_IDS.contains(id), (reward, excluded) -> true);

        private static String id(TaiwanRules.Pattern pattern) {
            return "mchjong:taiwan/" + pattern.name().toLowerCase(Locale.ROOT);
        }
    }
}
