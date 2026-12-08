package top.skyeyefast.mchjong.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.StrictJson;

/** Client-local room rule templates persisted per mahjong variant. */
final class RuleTemplates {
    static final int MAX_TEMPLATES = 24;
    static final int MAX_NAME_LENGTH = 32;
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls().setPrettyPrinting().create();

    private RuleTemplates() {}

    static List<String> list(MahjongVariant variant) {
        return List.copyOf(readAll(variant).keySet());
    }

    static String normalizeName(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        return trimmed.length() > MAX_NAME_LENGTH ? trimmed.substring(0, MAX_NAME_LENGTH).trim() : trimmed;
    }

    static <T> boolean save(MahjongVariant variant, String rawName, T rules) {
        String name = normalizeName(rawName);
        if (name.isEmpty() || rules == null) return false;
        var entries = readAll(variant);
        if (!entries.containsKey(name) && entries.size() >= MAX_TEMPLATES) return false;
        var tree = JSON.toJsonTree(rules);
        if (!tree.isJsonObject()) return false;
        entries.put(name, tree.getAsJsonObject());
        return writeAll(variant, entries);
    }

    static <T> T load(MahjongVariant variant, String name, Class<T> type) {
        var entries = readAll(variant);
        JsonObject object = entries.get(name);
        if (object == null) return null;
        try {
            return StrictJson.decode(JSON.toJson(object), type, 262_144);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    static boolean delete(MahjongVariant variant, String name) {
        var entries = readAll(variant);
        if (entries.remove(name) == null) return false;
        return writeAll(variant, entries);
    }

    private static Path fileFor(MahjongVariant variant) {
        String key = variant.key().replaceAll("[^a-zA-Z0-9._-]", "_");
        return Minecraft.getInstance().gameDirectory.toPath()
            .resolve("config").resolve("mchjong").resolve("rule-templates")
            .resolve(key + ".json");
    }

    private static Map<String, JsonObject> readAll(MahjongVariant variant) {
        Path path = fileFor(variant);
        var result = new LinkedHashMap<String, JsonObject>();
        if (!Files.isRegularFile(path)) return result;
        try {
            String raw = Files.readString(path, StandardCharsets.UTF_8);
            JsonElement parsed = JsonParser.parseString(raw);
            if (!parsed.isJsonObject()) return result;
            JsonElement templates = parsed.getAsJsonObject().get("templates");
            if (templates == null || !templates.isJsonObject()) return result;
            for (var entry : templates.getAsJsonObject().entrySet()) {
                String name = normalizeName(entry.getKey());
                if (!name.isEmpty() && entry.getValue().isJsonObject() && result.size() < MAX_TEMPLATES) {
                    result.put(name, entry.getValue().getAsJsonObject());
                }
            }
        } catch (IOException | RuntimeException ignored) {
            return new LinkedHashMap<>();
        }
        return result;
    }

    private static boolean writeAll(MahjongVariant variant, Map<String, JsonObject> entries) {
        Path path = fileFor(variant);
        try {
            Files.createDirectories(path.getParent());
            var root = new JsonObject();
            var templates = new JsonObject();
            entries.forEach(templates::add);
            root.add("templates", templates);
            Path temp = Files.createTempFile(path.getParent(), path.getFileName().toString(), ".tmp");
            try {
                Files.writeString(temp, JSON.toJson(root), StandardCharsets.UTF_8);
                try {
                    Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException fallback) {
                    Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
                }
                return true;
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException failure) {
            return false;
        }
    }
}
