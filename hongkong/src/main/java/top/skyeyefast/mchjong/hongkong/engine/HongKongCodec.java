package top.skyeyefast.mchjong.hongkong.engine;

import top.skyeyefast.mchjong.engine.StrictJson;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;

public final class HongKongCodec {
    private static final int POSITION_LIMIT = 65_536;
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls().create();

    private HongKongCodec() {}

    public static String save(HongKongGame game) { return JSON.toJson(game.save()); }

    public static HongKongGame restore(String json) {
        return HongKongGame.restore(StrictJson.decode(json, HongKongGameState.class, POSITION_LIMIT));
    }

    public static String encodeView(HongKongView view) { return JSON.toJson(view); }

    public static HongKongView decodeView(String json) {
        return StrictJson.decode(json, HongKongView.class, POSITION_LIMIT);
    }

    public static String encodeSessionView(HongKongSession.View view) { return JSON.toJson(view); }

    public static HongKongSession.View decodeSessionView(String json) {
        return StrictJson.decode(json, HongKongSession.View.class, POSITION_LIMIT);
    }

    static HongKongSession restoreTable(JsonObject state) {
        StrictJson.requireFields(state, HongKongSession.State.class);
        return HongKongSession.restore(JSON.fromJson(state, HongKongSession.State.class));
    }
}
