package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;

@VariantApi
public interface VariantDefinition {
    MahjongVariant variant();
    TableSession createSession(UUID tableId, long seed);
    default TableSession createDebugSession(UUID tableId, long seed, String preset) {
        return createSession(tableId, seed);
    }
    default List<String> debugPresets(boolean includeThreePlayer) { return List.of(); }
    default List<String> debugRigs() { return List.of(); }
    default Set<Integer> seatCounts() { return Set.of(4); }
    default PaymentMedium paymentMedium() { return PaymentMedium.SCORING_CARDS; }
    default int diceCount() { return 2; }
    default boolean supportsConvenienceHints() { return false; }
    default List<FreePlayProfile> freePlayProfiles() { return List.of(); }
    default boolean keepsRecords() { return true; }

    default Gson tableJson(Gson standard) { return standard; }
    JsonObject saveTable(TableSession session, Gson json);
    TableSession restoreTable(JsonObject state);
    default JsonElement activeReplayState(JsonObject state) { return state; }

    Class<? extends ReplayPayload> replayType();
    default Class<?> replayRulesType() { return Void.class; }
    void validateReplayHeader(ReplayMatch.Header header);
    void validateReplayHand(ReplayMatch match, int hand);
    MatchSummary summarize(ReplayMatch match, int seat);

    default Optional<AwardVocabulary> awards() { return Optional.empty(); }
}
