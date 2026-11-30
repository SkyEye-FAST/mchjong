package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.UUID;

/** A bounded private session with its sealed replay histories stored separately in the envelope. */
public final class TableSessionCodec {
    private static final int FORMAT = 3;
    private static final int MAX_CHARS = 8 * 1024 * 1024;
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls().create();

    private TableSessionCodec() {}

    public static String save(TableSession session) {
        var histories = new LinkedHashMap<UUID, ReplayMatch>();
        Gson full = session.variant() == MahjongVariant.MCR ? McrCodec.tableJson() : JSON;
        Gson compact = full.newBuilder().registerTypeAdapter(ReplayMatch.class, (JsonSerializer<ReplayMatch>) (match, type, context) -> {
            var existing = histories.putIfAbsent(match.id(), match);
            if (existing != null && !existing.equals(match))
                throw new IllegalArgumentException("Conflicting sealed replays for the same table match");
            return new JsonPrimitive(match.id().toString());
        }).create();
        var state = compact.toJsonTree(switch (session.variant()) {
            case RIICHI -> ((RiichiSession) session).save();
            case MCR -> ((McrSession) session).save();
            case SICHUAN -> ((SichuanSession) session).save();
            case TAIWAN -> ((TaiwanSession) session).save();
        }).getAsJsonObject();
        if (session.variant() == MahjongVariant.TAIWAN && !state.get("replay").isJsonNull())
            state.add("completed", JsonNull.INSTANCE);
        checkStateSize(state);

        var envelope = new JsonObject();
        envelope.addProperty("format", FORMAT);
        envelope.addProperty("variant", session.variant().name());
        envelope.add("state", state);
        var replays = new JsonObject();
        histories.forEach((id, match) -> replays.add(id.toString(), full.toJsonTree(match)));
        envelope.add("replays", replays);
        return JSON.toJson(envelope);
    }

    public static TableSession restore(String encoded) {
        try {
            return restoreEnvelope(parse(encoded).getAsJsonObject());
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid table session save", invalid);
        }
    }

    private static TableSession restoreEnvelope(JsonObject envelope) {
        if (!envelope.keySet().equals(Set.of("format", "variant", "state", "replays"))
            || !envelope.get("format").toString().equals(Integer.toString(FORMAT))
            || !envelope.get("state").isJsonObject() || !envelope.get("replays").isJsonObject())
            throw new IllegalArgumentException("Unsupported table session save");
        MahjongVariant variant = MahjongVariant.valueOf(envelope.get("variant").getAsString());
        var state = envelope.getAsJsonObject("state");
        checkStateSize(state);
        restoreHistory(state, variant, envelope.getAsJsonObject("replays"));
        TableSession session = switch (variant) {
            case RIICHI -> RiichiCodec.restore(state);
            case MCR -> McrCodec.restoreTableState(state);
            case SICHUAN -> SichuanCodec.restoreTableState(state);
            case TAIWAN -> TaiwanCodec.restoreTableState(state);
        };
        if (session.variant() != variant) throw new IllegalArgumentException("Table variant does not match its state");
        return session;
    }

    private static void checkStateSize(JsonObject state) {
        if (JSON.toJson(state).length() > MAX_CHARS) throw new IllegalArgumentException("Table session exceeds its size limit");
    }

    private static void restoreHistory(JsonObject state, MahjongVariant variant, JsonObject histories) {
        var used = new HashSet<String>();
        var pending = new JsonArray();
        for (var reference : state.getAsJsonArray("archiveQueue")) pending.add(resolve(reference, histories, used));
        state.add("archiveQueue", pending);
        var activeState = variant == MahjongVariant.RIICHI ? state.get("game") : state;
        if (!activeState.isJsonNull()) {
            var active = activeState.getAsJsonObject();
            var reference = active.get("replay");
            if (!reference.isJsonNull()) {
                var replay = resolve(reference, histories, used);
                active.add("replay", replay);
                if (variant == MahjongVariant.TAIWAN) {
                    if (!state.get("completed").isJsonNull())
                        throw new IllegalArgumentException("Duplicate Taiwan completed hand history");
                    var completed = new JsonArray();
                    var hands = replay.getAsJsonObject("taiwan").getAsJsonArray("hands");
                    int count = hands.size() - (state.getAsJsonObject("game").get("settlement").isJsonNull() ? 0 : 1);
                    // The current hand still belongs to live state until the next deal.
                    for (int i = 0; i < count; i++) completed.add(hands.get(i).getAsJsonObject().get("finalState"));
                    state.add("completed", completed);
                }
            }
        }
        if (!used.equals(histories.keySet())) throw new IllegalArgumentException("Unreferenced table replay history");
    }

    private static JsonObject resolve(JsonElement reference, JsonObject histories, Set<String> used) {
        if (!reference.isJsonPrimitive() || !reference.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Invalid table replay reference");
        String id = reference.getAsString();
        var replay = histories.getAsJsonObject(id);
        if (replay == null || !reference.equals(replay.get("id")))
            throw new IllegalArgumentException("Missing table replay history");
        used.add(id);
        return replay;
    }

    private static JsonElement parse(String encoded) {
        if (encoded == null || encoded.isEmpty())
            throw new IllegalArgumentException("Invalid table save size");
        try (var reader = new JsonReader(new StringReader(encoded))) {
            reader.setStrictness(Strictness.LEGACY_STRICT);
            if (reader.peek() != JsonToken.BEGIN_OBJECT) throw new JsonParseException("Expected a table save object");
            var names = new ArrayDeque<Set<String>>();
            while (reader.peek() != JsonToken.END_DOCUMENT) {
                switch (reader.peek()) {
                    case BEGIN_OBJECT, BEGIN_ARRAY -> {
                        if (names.size() >= 32) throw new JsonParseException("Table save nested too deeply");
                        if (reader.peek() == JsonToken.BEGIN_OBJECT) reader.beginObject();
                        else reader.beginArray();
                        names.push(new HashSet<>());
                    }
                    case END_OBJECT, END_ARRAY -> {
                        if (reader.peek() == JsonToken.END_OBJECT) reader.endObject();
                        else reader.endArray();
                        names.pop();
                    }
                    case NAME -> {
                        if (!names.element().add(reader.nextName())) throw new JsonParseException("Duplicate table save field");
                    }
                    case STRING, NUMBER -> reader.nextString();
                    case BOOLEAN -> reader.nextBoolean();
                    case NULL -> reader.nextNull();
                    default -> throw new JsonParseException("Unexpected table save token");
                }
            }
            return JSON.fromJson(encoded, JsonObject.class);
        } catch (IOException | JsonParseException invalid) {
            throw new IllegalArgumentException("Invalid table session save", invalid);
        }
    }
}
