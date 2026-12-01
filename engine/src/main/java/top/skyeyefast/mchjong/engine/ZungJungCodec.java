package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;

public final class ZungJungCodec {
    private static final int POSITION_LIMIT = 65_536;
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls().create();

    private ZungJungCodec() {}

    public static String save(ZungJungGame game) { return JSON.toJson(game.save()); }

    public static ZungJungGame restore(String json) {
        return ZungJungGame.restore(StrictJson.decode(json, ZungJungGameState.class, POSITION_LIMIT));
    }

    public static String encodeView(ZungJungView view) { return JSON.toJson(view); }

    public static ZungJungView decodeView(String json) {
        return StrictJson.decode(json, ZungJungView.class, POSITION_LIMIT);
    }

    public static String encodeSessionView(ZungJungSession.View view) { return JSON.toJson(view); }

    public static ZungJungSession.View decodeSessionView(String json) {
        return StrictJson.decode(json, ZungJungSession.View.class, POSITION_LIMIT);
    }

    static ZungJungSession restoreTable(JsonObject state) {
        StrictJson.requireFields(state, ZungJungSession.State.class);
        return ZungJungSession.restore(JSON.fromJson(state, ZungJungSession.State.class));
    }
}
