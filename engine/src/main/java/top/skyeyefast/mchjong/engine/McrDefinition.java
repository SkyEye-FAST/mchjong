package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.engine.stats.McrStatistics;

final class McrDefinition implements VariantDefinition {
    @Override public MahjongVariant variant() { return MahjongVariant.MCR; }
    @Override public TableSession createSession(UUID tableId, long seed) { return new McrSession(tableId, seed); }
    @Override public boolean supportsConvenienceHints() { return true; }

    @Override public Gson tableJson(Gson standard) { return McrCodec.tableJson(); }
    @Override public JsonObject saveTable(TableSession session, Gson json) {
        return json.toJsonTree(((McrSession) session).save()).getAsJsonObject();
    }
    @Override public TableSession restoreTable(JsonObject state) { return McrCodec.restoreTableState(state); }

    @Override public Class<McrReplay> replayType() { return McrReplay.class; }
    @Override public void validateReplayHeader(ReplayMatch.Header header) {
        if (header.hands() > 16 || header.complete() && header.hands() != 16
            || !header.exactScores().isEmpty() || !header.hasScoreRanks())
            throw new IllegalArgumentException("Invalid MCR replay header");
    }
    @Override public void validateReplayHand(ReplayMatch match, int hand) { McrReplayPlayback.timeline(match, hand); }
    @Override public MatchSummary summarize(ReplayMatch match, int seat) { return McrStatistics.summarize(match, seat); }
}
