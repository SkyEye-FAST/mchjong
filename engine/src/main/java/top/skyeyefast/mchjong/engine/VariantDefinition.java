package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;

interface VariantDefinition {
    MahjongVariant variant();
    TableSession createSession(UUID tableId, long seed);
    default Set<Integer> seatCounts() { return Set.of(4); }
    default boolean supportsConvenienceHints() { return false; }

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
