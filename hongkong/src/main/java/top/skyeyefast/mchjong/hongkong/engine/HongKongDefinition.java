package top.skyeyefast.mchjong.hongkong.engine;

import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.VariantDefinition;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;

public final class HongKongDefinition implements VariantDefinition {
    public static final MahjongVariant HONG_KONG = MahjongVariant.declare("HONG_KONG");

    public HongKongDefinition() {}

    @Override public MahjongVariant variant() { return HONG_KONG; }
    @Override public TableSession createSession(UUID tableId, long seed) { return new HongKongSession(tableId, seed); }
    @Override public TableSession createDebugSession(UUID tableId, long seed, String preset) {
        if (preset == null) return createSession(tableId, seed);
        return switch (preset) {
            case "WITH_FLOWERS" -> createSession(tableId, seed);
            case "WITHOUT_FLOWERS" -> new HongKongSession(tableId, seed, new HongKongRules(false));
            default -> throw new IllegalArgumentException("Unknown Hong Kong debug preset: " + preset);
        };
    }
    @Override public List<String> debugPresets(boolean includeThreePlayer) { return List.of("WITH_FLOWERS", "WITHOUT_FLOWERS"); }

    @Override public JsonObject saveTable(TableSession session, Gson json) {
        return json.toJsonTree(((HongKongSession) session).save()).getAsJsonObject();
    }
    @Override public TableSession restoreTable(JsonObject state) { return HongKongCodec.restoreTable(state); }

    @Override public int diceCount() { return 3; }
    @Override public Class<HongKongRules> replayRulesType() { return HongKongRules.class; }
    @Override public Class<HongKongReplay> replayType() { return HongKongReplay.class; }
    @Override public void validateReplayHeader(ReplayMatch.Header header) {
        if (header.hands() > HongKongGame.MATCH_HANDS || header.complete() && header.hands() != HongKongGame.MATCH_HANDS
            || !header.exactScores().isEmpty() || !header.hasScoreRanks())
            throw new IllegalArgumentException("Invalid Hong Kong replay header");
    }
    @Override public void validateReplayHand(ReplayMatch match, int hand) { HongKongReplayPlayback.validate(match, hand); }
    @Override public MatchSummary summarize(ReplayMatch match, int seat) { return HongKongStatistics.summarize(match, seat); }
}
