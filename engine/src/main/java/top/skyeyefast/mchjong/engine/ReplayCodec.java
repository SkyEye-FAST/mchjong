package top.skyeyefast.mchjong.engine;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

public final class ReplayCodec {
    private static final com.google.gson.Gson JSON = new com.google.gson.GsonBuilder().disableJdkUnsafe().serializeNulls().create();
    private ReplayCodec() {}
    public static String encode(Object value) { return JSON.toJson(value); }
    public static <T> T decode(String json, Class<T> type) {
        if (type != ReplayMatch.class && type != ReplayMatch.Header.class && type != ReplayMatch.Index.class)
            throw new IllegalArgumentException("Not a replay document");
        return SichuanCodec.decode(json, type, 8 * 1024 * 1024);
    }
    public static void validate(ReplayMatch match) {
        for (int index = 0; index < match.handCount(); index++) {
            switch (match.variant()) {
                case RIICHI -> ReplayPlayback.timeline(match, index);
                case MCR -> McrReplayPlayback.timeline(match, index);
                case SICHUAN -> SichuanReplayPlayback.timeline(match, index);
                case TAIWAN -> TaiwanReplayPlayback.timeline(match, index);
            }
        }
    }

    static void validateHistory(UUID table, MahjongVariant variant, ReplayMatch active, List<ReplayMatch> pending) {
        if (active != null) {
            if (active.variant() != variant || !active.tableId().equals(table))
                throw new IllegalArgumentException("Replay history does not belong to the table");
            validate(active);
        }
        var ids = new HashSet<UUID>();
        for (var match : pending) {
            if (match.variant() != variant || !match.tableId().equals(table) || match.handCount() == 0 || !ids.add(match.id()))
                throw new IllegalArgumentException("Invalid pending replay history");
            if (active != null && active.id().equals(match.id())) {
                if (!active.equals(match)) throw new IllegalArgumentException("Conflicting replay history for the same match");
            } else validate(match);
        }
    }
}
