package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import java.util.Objects;

public final class SichuanCodec {
    private static final int MAX_CHARS = 8 * 1024 * 1024;
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls().create();
    private SichuanCodec() {}
    public static String save(SichuanGame game) { return encode(game.save()); }
    public static SichuanGame restore(String json) { return SichuanGame.restore(decode(json, SichuanGame.State.class)); }
    public static String saveSession(SichuanSession session) { return encode(session.save()); }
    public static SichuanSession restoreSession(String json) { return SichuanSession.restore(decode(json, SichuanSession.State.class)); }
    static SichuanSession restoreTableState(JsonElement tree) {
        StrictJson.requireFields(tree, SichuanSession.State.class);
        return SichuanSession.restore(JSON.fromJson(tree, SichuanSession.State.class));
    }
    public static String encodeView(SichuanView view) { return encode(Objects.requireNonNull(view)); }
    public static SichuanView decodeView(String json) { return decode(json, SichuanView.class); }
    public static String encodeSessionView(SichuanSession.View view) { return encode(Objects.requireNonNull(view)); }
    public static SichuanSession.View decodeSessionView(String json) { return decode(json, SichuanSession.View.class); }
    private static String encode(Object value) {
        String json = JSON.toJson(value);
        if (json.length() > MAX_CHARS) throw new IllegalArgumentException("Sichuan document exceeds its size limit");
        return json;
    }
    private static <T> T decode(String json, Class<T> type) { return StrictJson.decode(json, type, MAX_CHARS); }
}
