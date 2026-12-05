package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public final class StrictJson {
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls().create();

    private StrictJson() {}

    @VariantApi
    public static <T> T decode(String json, Class<T> type, int limit) {
        if (json == null || json.isEmpty() || json.length() > limit) throw new IllegalArgumentException("Invalid document size");
        try {
            validateDocument(json);
            try (var reader = new JsonReader(new StringReader(json))) {
                reader.setStrictness(Strictness.LEGACY_STRICT);
                JsonElement tree = JSON.getAdapter(JsonElement.class).read(reader);
                if (tree == null || !tree.isJsonObject() || reader.peek() != JsonToken.END_DOCUMENT)
                    throw new JsonParseException("Expected one JSON object");
                requireFields(tree, type);
                return JSON.fromJson(tree, type);
            }
        } catch (IOException | RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid JSON document", invalid);
        }
    }

    private static void validateDocument(String json) throws IOException {
        try (var reader = new JsonReader(new StringReader(json))) {
            reader.setStrictness(Strictness.LEGACY_STRICT);
            if (reader.peek() != JsonToken.BEGIN_OBJECT) throw new JsonParseException("Expected JSON object");
            var names = new ArrayDeque<Set<String>>();
            while (reader.peek() != JsonToken.END_DOCUMENT) {
                switch (reader.peek()) {
                    case BEGIN_OBJECT, BEGIN_ARRAY -> {
                        if (names.size() >= 32) throw new JsonParseException("JSON document nested too deeply");
                        if (reader.peek() == JsonToken.BEGIN_OBJECT) reader.beginObject(); else reader.beginArray();
                        names.push(new HashSet<>());
                    }
                    case END_OBJECT, END_ARRAY -> {
                        if (reader.peek() == JsonToken.END_OBJECT) reader.endObject(); else reader.endArray();
                        names.pop();
                    }
                    case NAME -> { if (!names.element().add(reader.nextName())) throw new JsonParseException("Duplicate JSON field"); }
                    case STRING, NUMBER -> reader.nextString();
                    case BOOLEAN -> reader.nextBoolean();
                    case NULL -> reader.nextNull();
                    default -> throw new JsonParseException("Unexpected JSON token");
                }
            }
        }
    }

    @VariantApi
    public static void requireFields(JsonElement value, Type type) {
        if ((type == SichuanSession.State.class || type == HongKongSession.State.class || type == ZungJungSession.State.class)
            && value.isJsonObject()) TableSessionCodec.restoreSettlementFields(value, (Class<?>) type);
        if (value.isJsonNull()) {
            if (type instanceof Class<?> field && field.isPrimitive()) throw new JsonParseException("Null primitive");
            return;
        }
        if (ReplayJson.requireFields(value, type, StrictJson::requireFields)) return;
        if (type instanceof ParameterizedType list && list.getRawType() == List.class) {
            for (var item : value.getAsJsonArray()) {
                if (item.isJsonNull()) throw new JsonParseException("Null list item");
                requireFields(item, list.getActualTypeArguments()[0]);
            }
        } else if (type instanceof Class<?> record && record.isRecord()) {
            var object = value.getAsJsonObject();
            var fields = record.getRecordComponents();
            var names = Arrays.stream(fields).map(java.lang.reflect.RecordComponent::getName).collect(Collectors.toSet());
            if (!object.keySet().equals(names)) throw new JsonParseException("Unexpected fields in " + record.getSimpleName());
            for (var field : fields) requireFields(object.get(field.getName()), field.getGenericType());
        } else if (type == int.class || type == Integer.class || type == long.class || type == Long.class) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new JsonParseException("Expected integer");
            if (type == long.class || type == Long.class) value.getAsBigDecimal().longValueExact();
            else value.getAsBigDecimal().intValueExact();
        } else if (type == double.class || type == Double.class) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber() || !Double.isFinite(value.getAsDouble()))
                throw new JsonParseException("Expected finite number");
        } else if (type == boolean.class || type == Boolean.class) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) throw new JsonParseException("Expected boolean");
        } else if (type == String.class || type == UUID.class || type instanceof Class<?> field && field.isEnum()) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new JsonParseException("Expected string");
            if (type == UUID.class && !UUID.fromString(value.getAsString()).toString().equalsIgnoreCase(value.getAsString()))
                throw new JsonParseException("Expected canonical UUID");
        }
    }
}
