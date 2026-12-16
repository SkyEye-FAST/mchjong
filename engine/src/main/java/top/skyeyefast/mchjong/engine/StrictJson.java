package top.skyeyefast.mchjong.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public final class StrictJson {
    private static final int MAX_DEPTH = 32;
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls().create();

    private StrictJson() {}

    @VariantApi
    public static <T> T decode(String json, Class<T> type, int limit) {
        return decode(json, type, limit, JSON);
    }

    static <T> T decode(String json, Class<T> type, int limit, Gson gson) {
        try {
            JsonObject tree = parseObject(json, limit);
            requireFields(tree, type);
            return gson.fromJson(tree, type);
        } catch (RuntimeException invalid) {
            throw new IllegalArgumentException("Invalid JSON document", invalid);
        }
    }

    static JsonObject parseObject(String json, int limit) {
        if (json == null || json.isEmpty() || json.length() > limit)
            throw new IllegalArgumentException("Invalid document size");
        try (var reader = new JsonReader(new StringReader(json))) {
            reader.setLenient(false);
            if (reader.peek() != JsonToken.BEGIN_OBJECT) throw new JsonParseException("Expected JSON object");
            JsonObject root = readObject(reader, 0);
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new JsonParseException("Expected one JSON object");
            return root;
        } catch (IOException | NumberFormatException invalid) {
            throw new IllegalArgumentException("Invalid JSON document", invalid);
        }
    }

    private static JsonObject readObject(JsonReader reader, int depth) throws IOException {
        if (depth >= MAX_DEPTH) throw new JsonParseException("JSON document nested too deeply");
        var object = new JsonObject();
        reader.beginObject();
        while (reader.hasNext()) {
            String name = reader.nextName();
            if (object.has(name)) throw new JsonParseException("Duplicate JSON field: " + name);
            object.add(name, readElement(reader, depth + 1));
        }
        reader.endObject();
        return object;
    }

    private static JsonArray readArray(JsonReader reader, int depth) throws IOException {
        if (depth >= MAX_DEPTH) throw new JsonParseException("JSON document nested too deeply");
        var array = new JsonArray();
        reader.beginArray();
        while (reader.hasNext()) array.add(readElement(reader, depth + 1));
        reader.endArray();
        return array;
    }

    private static JsonElement readElement(JsonReader reader, int depth) throws IOException {
        return switch (reader.peek()) {
            case BEGIN_OBJECT -> readObject(reader, depth);
            case BEGIN_ARRAY -> readArray(reader, depth);
            case STRING -> new JsonPrimitive(reader.nextString());
            case NUMBER -> {
                String raw = reader.nextString();
                if (raw.length() > 64) throw new JsonParseException("JSON number too long");
                var number = new BigDecimal(raw);
                if (Math.abs(number.scale()) > 350) throw new JsonParseException("JSON number scale out of range");
                yield new JsonPrimitive(number);
            }
            case BOOLEAN -> new JsonPrimitive(reader.nextBoolean());
            case NULL -> {
                reader.nextNull();
                yield JsonNull.INSTANCE;
            }
            default -> throw new JsonParseException("Unexpected JSON token");
        };
    }

    /** Rule options added after a document was saved take the saved preset's defaults. */
    private static void addMissingRiichiSettings(JsonObject rules) {
        if (!(rules.get("preset") instanceof JsonPrimitive name) || !(rules.get("settings") instanceof JsonObject settings)) return;
        var preset = Arrays.stream(RiichiPreset.values()).filter(value -> value.name().equals(name.getAsString())).findFirst();
        if (preset.isEmpty()) return;
        for (var option : RiichiRuleOption.values())
            if (!settings.has(option.name())) settings.addProperty(option.name(), option.defaultValue(preset.get()));
    }

    @VariantApi
    public static void requireFields(JsonElement value, Type type) {
        if (type == RiichiSession.State.class && value.isJsonObject()) TableSessionCodec.restoreLegacyFields(value);
        if (type == RiichiRules.class && value instanceof JsonObject rules) addMissingRiichiSettings(rules);
        if (type == McrGameState.class && value.isJsonObject() && !value.getAsJsonObject().has("openingSeed"))
            value.getAsJsonObject().addProperty("openingSeed", 0L);
        if (value.isJsonNull()) {
            if (type instanceof Class<?> field && field.isPrimitive()) throw new JsonParseException("Null primitive");
            return;
        }
        if (ReplayJson.requireFields(value, type, StrictJson::requireFields)) return;
        if (type instanceof ParameterizedType collection
            && (collection.getRawType() == List.class || collection.getRawType() == Set.class)) {
            if (!value.isJsonArray()) throw new JsonParseException("Expected a collection");
            var array = value.getAsJsonArray();
            if (collection.getRawType() == Set.class && new HashSet<>(array.asList()).size() != array.size())
                throw new JsonParseException("Duplicate set member");
            Type itemType = collection.getActualTypeArguments()[0];
            for (var item : array) {
                if (item.isJsonNull()) throw new JsonParseException("Null collection item");
                requireFields(item, itemType);
            }
        } else if (type instanceof ParameterizedType map && map.getRawType() == Map.class) {
            if (!value.isJsonObject()) throw new JsonParseException("Expected a map");
            Type keyType = map.getActualTypeArguments()[0];
            Type valueType = map.getActualTypeArguments()[1];
            for (var entry : value.getAsJsonObject().entrySet()) {
                validateMapKey(entry.getKey(), keyType);
                if (entry.getValue().isJsonNull()) throw new JsonParseException("Null map value");
                requireFields(entry.getValue(), valueType);
            }
        } else if (type instanceof Class<?> record && record.isRecord()) {
            if (!value.isJsonObject()) throw new JsonParseException("Expected object for " + record.getSimpleName());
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
        } else if (type == String.class) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new JsonParseException("Expected string");
        } else if (type == UUID.class) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || !UUID.fromString(value.getAsString()).toString().equalsIgnoreCase(value.getAsString()))
                throw new JsonParseException("Expected canonical UUID");
        } else if (type instanceof Class<?> field && field.isEnum()) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new JsonParseException("Expected string");
            String name = value.getAsString();
            if (Arrays.stream(field.getEnumConstants()).noneMatch(constant -> ((Enum<?>) constant).name().equals(name)))
                throw new JsonParseException("Unknown enum constant: " + name);
        }
    }

    private static void validateMapKey(String key, Type keyType) {
        if (keyType == UUID.class) {
            if (!UUID.fromString(key).toString().equalsIgnoreCase(key))
                throw new JsonParseException("Expected canonical UUID map key");
        } else if (keyType instanceof Class<?> enumType && enumType.isEnum()) {
            if (Arrays.stream(enumType.getEnumConstants()).noneMatch(constant -> ((Enum<?>) constant).name().equals(key)))
                throw new JsonParseException("Unknown enum map key: " + key);
        } else if (keyType == Integer.class) {
            try { Integer.parseInt(key); } catch (NumberFormatException invalid) { throw new JsonParseException("Invalid integer map key", invalid); }
        } else if (keyType == Long.class) {
            try { Long.parseLong(key); } catch (NumberFormatException invalid) { throw new JsonParseException("Invalid long map key", invalid); }
        } else if (keyType == Short.class) {
            try { Short.parseShort(key); } catch (NumberFormatException invalid) { throw new JsonParseException("Invalid short map key", invalid); }
        } else if (keyType == Byte.class) {
            try { Byte.parseByte(key); } catch (NumberFormatException invalid) { throw new JsonParseException("Invalid byte map key", invalid); }
        } else if (keyType == Double.class) {
            try {
                if (!Double.isFinite(Double.parseDouble(key))) throw new JsonParseException("Non-finite double map key");
            } catch (NumberFormatException invalid) { throw new JsonParseException("Invalid double map key", invalid); }
        } else if (keyType == Float.class) {
            try {
                if (!Float.isFinite(Float.parseFloat(key))) throw new JsonParseException("Non-finite float map key");
            } catch (NumberFormatException invalid) { throw new JsonParseException("Invalid float map key", invalid); }
        } else if (keyType == Boolean.class) {
            if (!"true".equals(key) && !"false".equals(key)) throw new JsonParseException("Invalid boolean map key");
        } else if (keyType != String.class) {
            throw new JsonParseException("Unsupported map key type");
        }
    }
}
