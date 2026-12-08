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
        final Map<String, JsonObject> entries;
        try {
            entries = readAllStrict(variant);
        } catch (IOException failure) {
            return false;
        }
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
        final Map<String, JsonObject> entries;
        try {
            entries = readAllStrict(variant);
        } catch (IOException failure) {
            return false;
        }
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
        try {
            return readAll(variant, false);
        } catch (IOException ignored) {
            return new LinkedHashMap<>();
        }
    }

    private static Map<String, JsonObject> readAllStrict(MahjongVariant variant) throws IOException {
        return readAll(variant, true);
    }

    private static Map<String, JsonObject> readAll(MahjongVariant variant, boolean strict) throws IOException {
        Path path = fileFor(variant);
        var result = new LinkedHashMap<String, JsonObject>();
        if (!Files.exists(path)) return result;
        if (!Files.isRegularFile(path)) throw new IOException("Rule templates path is not a regular file: " + path);
        try {
            String raw = Files.readString(path, StandardCharsets.UTF_8);
            JsonElement parsed = JsonParser.parseString(raw);
            if (!parsed.isJsonObject()) throw new IOException("Invalid rule templates root: " + path);
            JsonElement templates = parsed.getAsJsonObject().get("templates");
            if (templates == null || !templates.isJsonObject())
                throw new IOException("Missing rule templates map: " + path);
            for (var entry : templates.getAsJsonObject().entrySet()) {
                String name = normalizeName(entry.getKey());
                if (name.isEmpty() || !entry.getValue().isJsonObject()) {
                    if (strict) throw new IOException("Invalid rule template entry in " + path);
                    continue;
                }
                if (result.containsKey(name)) {
                    if (strict) throw new IOException("Duplicate normalized rule template name in " + path);
                    continue;
                }
                if (result.size() >= MAX_TEMPLATES) {
                    if (strict) throw new IOException("Rule template limit exceeded in " + path);
                    continue;
                }
                result.put(name, entry.getValue().getAsJsonObject());
            }
        } catch (RuntimeException failure) {
            throw new IOException("Invalid rule templates file: " + path, failure);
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
