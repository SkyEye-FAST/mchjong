package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import java.util.Objects;

/** Bounded Taiwan JSON boundaries. Gson and the private live game never cross the public API. */
public final class TaiwanCodec {
    public static final int MAX_RULES_CHARS = 262_144;
    private static final int MAX_CHARS = 524_288;
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls().create();

    private TaiwanCodec() {}

    public static String encodeRules(TaiwanGameState.Rules rules) { return encode(Objects.requireNonNull(rules), MAX_RULES_CHARS); }
    public static TaiwanGameState.Rules decodeRules(String json) { return decode(json, TaiwanGameState.Rules.class, MAX_RULES_CHARS); }

    public static String save(TaiwanGame game) { return encode(game.save()); }

    static TaiwanSession restoreTableState(JsonElement tree) {
        StrictJson.requireFields(tree, TaiwanSession.State.class);
        return TaiwanSession.restore(JSON.fromJson(tree, TaiwanSession.State.class));
    }

    public static String encodeSessionView(TaiwanSession.View view) { return encode(Objects.requireNonNull(view)); }

    public static TaiwanSession.View decodeSessionView(String json) {
        try {
            return decode(json, TaiwanSession.View.class);
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid Taiwan session view", invalid);
        }
    }

    /** Accepts an already-redacted view, never live state or a private save. */
    public static String encodeView(TaiwanView view) { return encode(Objects.requireNonNull(view)); }

    public static TaiwanView decodeView(String json) {
        try {
            return decode(json, TaiwanView.class);
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid Taiwan view", invalid);
        }
    }

    /** Restore atomically; malformed saves throw and never silently start a replacement match. */
    public static TaiwanGame restore(String json) {
        try {
            return TaiwanGame.restore(decode(json, TaiwanGameState.class));
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid Taiwan save", invalid);
        }
    }

    private static String encode(Object value) { return encode(value, MAX_CHARS); }

    private static String encode(Object value, int limit) {
        String json = JSON.toJson(value);
        if (json.length() > limit) throw new IllegalArgumentException("Taiwan data exceeds its size limit");
        return json;
    }

    private static <T> T decode(String json, Class<T> type) { return decode(json, type, MAX_CHARS); }

    private static <T> T decode(String json, Class<T> type, int limit) {
        return StrictJson.decode(json, type, limit, JSON);
    }
}
