package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

public final class ReplayCodec {
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls().create();
    private ReplayCodec() {}
    public static String encode(Object value) { return JSON.toJson(value); }
    public static <T> T decode(String json, Class<T> type) {
        if (type != ReplayMatch.class && type != ReplayMatch.Header.class && type != ReplayMatch.Index.class)
            throw new IllegalArgumentException("Not a replay document");
        return StrictJson.decode(json, type, 8 * 1024 * 1024);
    }
    public static void validate(ReplayMatch match) {
        var definition = VariantDefinitions.get(match.variant());
        for (int index = 0; index < match.handCount(); index++) definition.validateReplayHand(match, index);
    }

    @VariantApi
    public static void validateHistory(UUID table, MahjongVariant variant, ReplayMatch active, List<ReplayMatch> pending) {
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
