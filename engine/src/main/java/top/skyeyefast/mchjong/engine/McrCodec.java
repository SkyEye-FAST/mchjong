package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import java.lang.reflect.Type;
import java.util.Objects;
import java.util.Set;

/** Bounded MCR JSON boundaries. Gson and the private live game never cross the public API. */
public final class McrCodec {
    private static final int MAX_CHARS = 65_536;
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls()
        .registerTypeAdapter(McrSettlement.Result.class, new ResultAdapter()).create();

    private McrCodec() {}

    public static String save(McrGame game) { return encode(game.save()); }

    static Gson tableJson() { return JSON; }

    static McrSession restoreTableState(JsonElement tree) {
        StrictJson.requireFields(tree, McrSession.State.class);
        return McrSession.restore(JSON.fromJson(tree, McrSession.State.class));
    }

    public static String encodeSessionView(McrSession.View view) { return encode(Objects.requireNonNull(view)); }

    public static McrSession.View decodeSessionView(String json) {
        try {
            return decode(json, McrSession.View.class);
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid MCR session view", invalid);
        }
    }

    /** Accepts an already-redacted view, never live state or a private save. */
    public static String encodeView(McrView view) { return encode(Objects.requireNonNull(view)); }

    public static McrView decodeView(String json) {
        try {
            return decode(json, McrView.class);
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid MCR view", invalid);
        }
    }

    /** Restore atomically; malformed saves throw and never silently start a replacement match. */
    public static McrGame restore(String json) {
        try {
            var game = McrGame.restore(decode(json, McrGameState.class));
            if (game.phase() == McrGame.Phase.REPLACE_FLOWER && game.remaining() == 0)
                game.act(game.turn(), game.decision(), 0);
            return game;
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid MCR save", invalid);
        }
    }

    private static String encode(Object value) {
        String json = JSON.toJson(value);
        if (json.length() > MAX_CHARS) throw new IllegalArgumentException("MCR data exceeds its size limit");
        return json;
    }

    private static <T> T decode(String json, Class<T> type) {
        return StrictJson.decode(json, type, MAX_CHARS, JSON);
    }

    private static final class ResultAdapter implements JsonSerializer<McrSettlement.Result>, JsonDeserializer<McrSettlement.Result> {
        @Override public JsonElement serialize(McrSettlement.Result result, Type type, JsonSerializationContext context) {
            var object = new JsonObject();
            if (result instanceof McrSettlement.Win win) {
                object.addProperty("type", "win");
                object.add("win", context.serialize(win));
            } else object.addProperty("type", "draw");
            return object;
        }

        @Override public McrSettlement.Result deserialize(JsonElement value, Type type, JsonDeserializationContext context) {
            var object = value.getAsJsonObject();
            String kind = object.get("type").getAsString();
            if (kind.equals("draw") && object.keySet().equals(Set.of("type"))) return new McrSettlement.Draw();
            if (!kind.equals("win") || !object.keySet().equals(Set.of("type", "win")) || object.get("win").isJsonNull())
                throw new JsonParseException("Invalid MCR result tag");
            StrictJson.requireFields(object.get("win"), McrSettlement.Win.class);
            return context.deserialize(object.get("win"), McrSettlement.Win.class);
        }
    }
}
