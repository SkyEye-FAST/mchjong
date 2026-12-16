package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import java.util.ArrayList;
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
        var definition = VariantDefinitions.get(session.variant());
        Gson full = definition.tableJson(JSON);
        Gson compact = full.newBuilder().registerTypeAdapter(ReplayMatch.class, (JsonSerializer<ReplayMatch>) (match, type, context) -> {
            var existing = histories.putIfAbsent(match.id(), match);
            if (existing != null && !existing.equals(match))
                throw new IllegalArgumentException("Conflicting sealed replays for the same table match");
            return new JsonPrimitive(match.id().toString());
        }).create();
        var state = definition.saveTable(session, compact);
        checkStateSize(state);

        var envelope = new JsonObject();
        envelope.addProperty("format", FORMAT);
        envelope.addProperty("variant", session.variant().name());
        envelope.add("state", state);
        var replays = new JsonObject();
        histories.forEach((id, match) -> replays.add(id.toString(), full.toJsonTree(match)));
        envelope.add("replays", replays);
        if (session.debugTainted) envelope.addProperty("debugTainted", true);
        if (session.dealWaitTicks > 0) envelope.addProperty("dealWaitTicks", session.dealWaitTicks);
        if (!session.pendingAdvancements.isEmpty())
            envelope.add("pendingAdvancements", JSON.toJsonTree(session.pendingAdvancements));
        return JSON.toJson(envelope);
    }

    public static TableSession restore(String encoded) {
        try {
            return restoreEnvelope(StrictJson.parseObject(encoded, Integer.MAX_VALUE));
        } catch (MahjongVariant.UnknownName | FreePlayProfile.UnknownProfile missing) {
            throw missing;
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid table session save", invalid);
        }
    }

    private static TableSession restoreEnvelope(JsonObject envelope) {
        var taint = envelope.remove("debugTainted");
        if (taint != null && (!taint.isJsonPrimitive() || !taint.getAsJsonPrimitive().isBoolean()))
            throw new IllegalArgumentException("Invalid table debug taint");
        var dealWait = envelope.remove("dealWaitTicks");
        int dealWaitTicks = 0;
        if (dealWait != null) {
            if (!dealWait.isJsonPrimitive() || !dealWait.getAsJsonPrimitive().isNumber())
                throw new IllegalArgumentException("Invalid deal wait ticks");
            dealWaitTicks = dealWait.getAsBigDecimal().intValueExact();
            if (dealWaitTicks < 0 || dealWaitTicks > TableSession.DEAL_TICKS)
                throw new IllegalArgumentException("Invalid deal wait ticks");
        }
        var pendingElement = envelope.remove("pendingAdvancements");
        var pending = new ArrayList<AdvancementFacts.Event>();
        if (pendingElement != null) {
            if (!pendingElement.isJsonArray())
                throw new IllegalArgumentException("Invalid pending advancements");
            for (var item : pendingElement.getAsJsonArray()) {
                if (item.isJsonNull()) throw new IllegalArgumentException("Invalid pending advancement");
                StrictJson.requireFields(item, AdvancementFacts.Event.class);
                pending.add(JSON.fromJson(item, AdvancementFacts.Event.class));
            }
        }
        if (!envelope.keySet().equals(Set.of("format", "variant", "state", "replays"))
            || !envelope.get("format").toString().equals(Integer.toString(FORMAT))
            || !envelope.get("state").isJsonObject() || !envelope.get("replays").isJsonObject())
            throw new IllegalArgumentException("Unsupported table session save");
        var name = envelope.get("variant");
        if (!name.isJsonPrimitive() || !name.getAsJsonPrimitive().isString())
            throw new IllegalArgumentException("Invalid table variant name");
        var state = envelope.getAsJsonObject("state");
        checkStateSize(state);
        MahjongVariant variant = MahjongVariant.valueOf(name.getAsString());
        var session = restoreState(envelope, state, variant);
        session.debugTainted = taint != null && taint.getAsBoolean();
        if (dealWait == null && session instanceof RiichiSession riichi && riichi.game() != null && riichi.game().age < 0) {
            if (!session.manual())
                dealWaitTicks = riichi.game().age <= -TableSession.DEAL_TICKS ? TableSession.DEAL_TICKS : -riichi.game().age;
            riichi.game().age = 0;
        }
        if (dealWaitTicks > 0 && (session.lobby() || session.manual()))
            throw new IllegalArgumentException("Invalid deal wait ticks");
        session.dealWaitTicks = dealWaitTicks;
        if (!pending.isEmpty()) {
            if (session.lobby()) throw new IllegalArgumentException("Invalid pending advancements");
            if (!session.debugTainted) session.pendingAdvancements.addAll(pending);
        }
        return session;
    }

    private static void checkStateSize(JsonObject state) {
        if (JSON.toJson(state).length() > MAX_CHARS) throw new IllegalArgumentException("Table session exceeds its size limit");
    }

    private static TableSession restoreState(JsonObject envelope, JsonObject state, MahjongVariant variant) {
        var definition = VariantDefinitions.get(variant);
        try {
            restoreHistory(state, definition, envelope.getAsJsonObject("replays"));
            TableSession session = definition.restoreTable(state);
            if (session.variant() != variant) throw new IllegalArgumentException("Table variant does not match its state");
            return session;
        } catch (MahjongVariant.UnknownName missing) {
            throw new IllegalArgumentException("Invalid variant in table session state", missing);
        }
    }

    /** Upgrades older Riichi saves that predate Washizu series state or initial wall recording. */
    static void restoreLegacyFields(JsonElement value) {
        var state = value.getAsJsonObject();
        if (!state.has("washizuSeries")) state.add("washizuSeries", JsonNull.INSTANCE);
        if (!state.has("game") || !state.get("game").isJsonObject()) return;
        var game = state.getAsJsonObject("game");
        if (game.has("wall") && game.get("wall").isJsonObject() && !game.getAsJsonObject("wall").has("initialTiles"))
            game.getAsJsonObject("wall").add("initialTiles", JsonNull.INSTANCE);
        if (game.has("recorder") && game.get("recorder").isJsonObject() && !game.getAsJsonObject("recorder").has("wall"))
            game.getAsJsonObject("recorder").add("wall", JsonNull.INSTANCE);
    }

    private static void restoreHistory(JsonObject state, VariantDefinition definition, JsonObject histories) {
        if (!definition.keepsRecords()) {
            if (histories.size() != 0) throw new IllegalArgumentException("Unreferenced table replay history");
            return;
        }
        var used = new HashSet<String>();
        var pending = new JsonArray();
        for (var reference : state.getAsJsonArray("archiveQueue")) pending.add(resolve(reference, histories, used));
        state.add("archiveQueue", pending);
        var activeState = definition.activeReplayState(state);
        if (!activeState.isJsonNull()) {
            var active = activeState.getAsJsonObject();
            var reference = active.get("replay");
            if (!reference.isJsonNull()) active.add("replay", resolve(reference, histories, used));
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
}
