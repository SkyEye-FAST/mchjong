package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;

/** The private Riichi state boundary. Only detached records cross Gson. */
final class RiichiCodec {
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls().create();

    private RiichiCodec() {}

    static RiichiSession restore(JsonElement state) {
        try {
            StrictJson.requireFields(state, RiichiSession.State.class);
            return RiichiSession.restore(JSON.fromJson(state, RiichiSession.State.class));
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid Riichi session save", invalid);
        }
    }
}
