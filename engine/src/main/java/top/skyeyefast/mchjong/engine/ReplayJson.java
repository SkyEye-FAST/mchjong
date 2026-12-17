package top.skyeyefast.mchjong.engine;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import java.lang.reflect.Type;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

final class ReplayJson {
    private ReplayJson() {}

    private record MatchFields(UUID id, UUID tableId, long startedAt, long updatedAt,
                               List<ReplayMatch.Participant> participants, MahjongVariant variant,
                               boolean complete, JsonElement payload) {}

    private record HeaderFields(UUID id, long startedAt, long updatedAt, MahjongVariant variant,
                                JsonElement rules, int hands, boolean complete, List<String> names,
                                List<Double> finalScores, List<Integer> finalRanks, List<Long> taiwanScores) {}

    static String slot(VariantDefinition definition) {
        return definition.variant().key();
    }

    private static String slot(VariantDefinition definition, boolean header) {
        if (!header) return slot(definition);
        return definition.replayRulesType() == Void.class ? null : slot(definition) + "Rules";
    }

    private static VariantDefinition definition(JsonObject object) {
        var variant = object.get("variant");
        if (variant == null || !variant.isJsonPrimitive() || !variant.getAsJsonPrimitive().isString())
            throw new JsonParseException("Expected replay variant name");
        return VariantDefinitions.get(MahjongVariant.valueOf(variant.getAsString()));
    }

    private static String field(boolean header) { return header ? "rules" : "payload"; }

    private static JsonObject withSlot(JsonObject fields, VariantDefinition definition, boolean header) {
        var object = new JsonObject();
        String field = field(header);
        String active = slot(definition, header);
        for (var entry : fields.entrySet()) {
            if (!entry.getKey().equals(field)) object.add(entry.getKey(), entry.getValue());
            else if (active != null) object.add(active, entry.getValue());
        }
        return object;
    }

    private static JsonObject withField(JsonObject object, VariantDefinition definition, boolean header) {
        var fields = new JsonObject();
        String field = field(header);
        String active = slot(definition, header);
        for (var entry : object.entrySet()) {
            String key = entry.getKey();
            if (key.equals(field)) throw new JsonParseException("Unexpected replay field: " + key);
            if (key.equals(active)) fields.add(field, entry.getValue());
            else if (!entry.getValue().isJsonNull() || VariantDefinitions.all().stream().noneMatch(other -> key.equals(slot(other, header))))
                fields.add(key, entry.getValue());
        }
        if (active == null) fields.add(field, JsonNull.INSTANCE);
        else if (!fields.has(field) || fields.get(field).isJsonNull())
            throw new JsonParseException("Missing replay field: " + active);
        return fields;
    }

    static boolean requireFields(JsonElement value, Type type, BiConsumer<JsonElement, Type> requireFields) {
        if (type == ReplayHand.class && value.isJsonObject() && !value.getAsJsonObject().has("washizu"))
            value.getAsJsonObject().add("washizu", JsonNull.INSTANCE);
        if ((type == ReplayHand.Win.class || type == RiichiView.Win.class) && value.isJsonObject()
            && !value.getAsJsonObject().has("circumstances"))
            value.getAsJsonObject().add("circumstances", JsonNull.INSTANCE);
        if (type == RiichiView.Win.class && value.isJsonObject() && !value.getAsJsonObject().has("kanPao"))
            value.getAsJsonObject().add("kanPao", JsonNull.INSTANCE);
        if (type == SichuanReplayHand.Decision.class && value.isJsonObject() && value.getAsJsonObject().has("adjudication")) {
            var adjudication = value.getAsJsonObject().get("adjudication");
            if (!adjudication.isJsonPrimitive() || !adjudication.getAsJsonPrimitive().isBoolean())
                throw new JsonParseException("Invalid Sichuan replay adjudication");
            value.getAsJsonObject().remove("adjudication");
        }
        if (type != ReplayMatch.class && type != ReplayMatch.Header.class) return false;
        boolean header = type == ReplayMatch.Header.class;
        var object = value.getAsJsonObject();
        var definition = definition(object);
        var fields = withField(object, definition, header);
        requireFields.accept(fields, header ? HeaderFields.class : MatchFields.class);
        requireFields.accept(fields.get(field(header)), header ? definition.replayRulesType() : definition.replayType());
        return true;
    }

    public static final class MatchAdapter implements JsonSerializer<ReplayMatch>, JsonDeserializer<ReplayMatch> {
        @Override public JsonElement serialize(ReplayMatch match, Type type, JsonSerializationContext context) {
            var fields = new MatchFields(match.id(), match.tableId(), match.startedAt(), match.updatedAt(), match.participants(),
                match.variant(), match.complete(), context.serialize(match.payload()));
            return withSlot(context.serialize(fields).getAsJsonObject(), VariantDefinitions.get(match.variant()), false);
        }

        @Override public ReplayMatch deserialize(JsonElement value, Type type, JsonDeserializationContext context) {
            var object = value.getAsJsonObject();
            var definition = definition(object);
            MatchFields fields = context.deserialize(withField(object, definition, false), MatchFields.class);
            ReplayPayload payload = context.deserialize(fields.payload(), definition.replayType());
            return new ReplayMatch(fields.id(), fields.tableId(), fields.startedAt(), fields.updatedAt(), fields.participants(),
                fields.variant(), fields.complete(), payload);
        }
    }

    public static final class HeaderAdapter implements JsonSerializer<ReplayMatch.Header>, JsonDeserializer<ReplayMatch.Header> {
        @Override public JsonElement serialize(ReplayMatch.Header header, Type type, JsonSerializationContext context) {
            var fields = new HeaderFields(header.id(), header.startedAt(), header.updatedAt(), header.variant(),
                context.serialize(header.rules()), header.hands(), header.complete(), header.names(), header.finalScores(),
                header.finalRanks(), header.exactScores());
            return withSlot(context.serialize(fields).getAsJsonObject(), VariantDefinitions.get(header.variant()), true);
        }

        @Override public ReplayMatch.Header deserialize(JsonElement value, Type type, JsonDeserializationContext context) {
            var object = value.getAsJsonObject();
            var definition = definition(object);
            HeaderFields fields = context.deserialize(withField(object, definition, true), HeaderFields.class);
            Object rules = context.deserialize(fields.rules(), definition.replayRulesType());
            return new ReplayMatch.Header(fields.id(), fields.startedAt(), fields.updatedAt(), fields.variant(), rules,
                fields.hands(), fields.complete(), fields.names(), fields.finalScores(), fields.finalRanks(), fields.taiwanScores());
        }
    }
}
