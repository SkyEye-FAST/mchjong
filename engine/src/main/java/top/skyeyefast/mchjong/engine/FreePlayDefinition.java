package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.Set;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;

/** Registered variant definition for referee-free physical mahjong tables. */
public final class FreePlayDefinition implements VariantDefinition {
    public static final MahjongVariant FREE_PLAY = MahjongVariant.declare("FREE_PLAY");

    /** Uninstantiable marker type so no ReplayMatch can be constructed or decoded for free play. */
    private interface NoReplay extends ReplayPayload {}

    FreePlayDefinition() {}

    @Override public MahjongVariant variant() { return FREE_PLAY; }
    @Override public TableSession createSession(UUID tableId, long seed) { return new FreePlaySession(tableId, seed); }
    @Override public Set<Integer> seatCounts() { return Set.of(3, 4); }
    @Override public boolean keepsRecords() { return false; }

    @Override public JsonObject saveTable(TableSession session, Gson json) {
        return json.toJsonTree(((FreePlaySession) session).save()).getAsJsonObject();
    }

    @Override public TableSession restoreTable(JsonObject state) { return FreePlayCodec.restoreTable(state); }

    @Override public Class<? extends ReplayPayload> replayType() { return NoReplay.class; }

    @Override public void validateReplayHeader(ReplayMatch.Header header) {
        throw new IllegalArgumentException("Free play does not produce replays");
    }

    @Override public void validateReplayHand(ReplayMatch match, int hand) {
        throw new IllegalArgumentException("Free play does not produce replays");
    }

    @Override public MatchSummary summarize(ReplayMatch match, int seat) {
        throw new IllegalArgumentException("Free play does not produce match summaries");
    }
}
