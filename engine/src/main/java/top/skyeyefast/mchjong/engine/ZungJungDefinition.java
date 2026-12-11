package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.engine.stats.ZungJungStatistics;

public final class ZungJungDefinition implements VariantDefinition {
    public static final MahjongVariant ZUNG_JUNG = MahjongVariant.declare("ZUNG_JUNG");

    ZungJungDefinition() {}

    @Override public MahjongVariant variant() { return ZUNG_JUNG; }
    @Override public TableSession createSession(UUID tableId, long seed) { return new ZungJungSession(tableId, seed); }
    @Override public boolean supportsConvenienceHints() { return true; }
    @Override public List<FreePlayProfile> freePlayProfiles() {
        var sample = new ZungJungSession(FreePlayProfile.TEMPLATE_TABLE, 0L);
        return List.of(new FreePlayProfile(variant().key() + "/standard",
            variant(), sample.capacity(), List.of(new FreePlayProfile.TileSet(null, sample.requiredTiles())),
            diceCount(), 13, paymentMedium(), sample.startingPaymentBalance(), false));
    }

    @Override public JsonObject saveTable(TableSession session, Gson json) {
        return json.toJsonTree(((ZungJungSession) session).save()).getAsJsonObject();
    }
    @Override public TableSession restoreTable(JsonObject state) { return ZungJungCodec.restoreTable(state); }

    @Override public Class<ZungJungReplay> replayType() { return ZungJungReplay.class; }
    @Override public void validateReplayHeader(ReplayMatch.Header header) {
        if (header.hands() > ZungJungGame.MATCH_HANDS || header.complete() && header.hands() != ZungJungGame.MATCH_HANDS
            || !header.exactScores().isEmpty() || !header.hasScoreRanks())
            throw new IllegalArgumentException("Invalid Zung Jung replay header");
    }
    @Override public void validateReplayHand(ReplayMatch match, int hand) { ZungJungReplayPlayback.validate(match, hand); }
    @Override public MatchSummary summarize(ReplayMatch match, int seat) { return ZungJungStatistics.summarize(match, seat); }
}
