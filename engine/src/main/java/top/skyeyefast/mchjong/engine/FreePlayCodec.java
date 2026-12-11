package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;

/** Strict JSON codec helpers for free play saves and views. */
public final class FreePlayCodec {
    private static final int LIMIT = 131_072;
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls().create();

    private FreePlayCodec() {}

    public static String encodeView(FreePlayView view) { return JSON.toJson(view); }

    public static FreePlayView decodeView(String json) {
        return StrictJson.decode(json, FreePlayView.class, LIMIT);
    }

    public static String encodeSessionView(FreePlaySession.View view) { return JSON.toJson(view); }

    public static FreePlaySession.View decodeSessionView(String json) {
        return StrictJson.decode(json, FreePlaySession.View.class, LIMIT);
    }

    static FreePlaySession restoreTable(JsonObject state) {
        StrictJson.requireFields(state, FreePlaySession.State.class);
        try {
            return FreePlaySession.restore(JSON.fromJson(state, FreePlaySession.State.class));
        } catch (RuntimeException error) {
            for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                if (cause instanceof FreePlayProfile.UnknownProfile missing) throw missing;
            }
            throw error;
        }
    }
}
