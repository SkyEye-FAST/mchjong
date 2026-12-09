package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.engine.stats.SichuanStatistics;

final class SichuanDefinition implements VariantDefinition {
    @Override public MahjongVariant variant() { return MahjongVariant.SICHUAN; }
    @Override public TableSession createSession(UUID tableId, long seed) { return new SichuanSession(tableId, seed); }
    @Override public boolean supportsConvenienceHints() { return true; }
    @Override public TableSession createDebugSession(UUID tableId, long seed, String preset) {
        return preset == null ? createSession(tableId, seed)
            : new SichuanSession(tableId, seed, SichuanPreset.valueOf(preset).config());
    }
    @Override public List<String> debugPresets(boolean includeThreePlayer) {
        return Arrays.stream(SichuanPreset.values()).map(Enum::name).toList();
    }

    @Override public JsonObject saveTable(TableSession session, Gson json) {
        return json.toJsonTree(((SichuanSession) session).save()).getAsJsonObject();
    }
    @Override public TableSession restoreTable(JsonObject state) { return SichuanCodec.restoreTableState(state); }

    @Override public Class<SichuanReplay> replayType() { return SichuanReplay.class; }
    @Override public Class<SichuanRules> replayRulesType() { return SichuanRules.class; }
    @Override public void validateReplayHeader(ReplayMatch.Header header) {
        int length = header.rules(SichuanRules.class).matchHands();
        if (header.hands() > length || header.complete() && header.hands() != length
            || !header.exactScores().isEmpty() || !header.hasScoreRanks())
            throw new IllegalArgumentException("Invalid Sichuan replay header");
    }
    @Override public void validateReplayHand(ReplayMatch match, int hand) { SichuanReplayPlayback.timeline(match, hand); }
    @Override public MatchSummary summarize(ReplayMatch match, int seat) { return SichuanStatistics.summarize(match, seat); }
}
