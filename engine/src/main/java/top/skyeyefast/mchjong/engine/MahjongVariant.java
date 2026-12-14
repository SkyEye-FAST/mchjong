package top.skyeyefast.mchjong.engine;

import com.google.gson.JsonSyntaxException;
import com.google.gson.TypeAdapter;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Canonical identity of a mahjong variant. */
@JsonAdapter(MahjongVariant.NameAdapter.class)
@VariantApi
public final class MahjongVariant {
    public static final int MAX_NAME_LENGTH = 64;
    private static final String NAME_PATTERN = "[A-Z][A-Z0-9_]*";
    private static final Map<String, MahjongVariant> DECLARED = new HashMap<>();

    public static final MahjongVariant RIICHI = declare("RIICHI");
    public static final MahjongVariant MCR = declare("MCR");
    public static final MahjongVariant SICHUAN = declare("SICHUAN");
    public static final MahjongVariant TAIWAN = declare("TAIWAN");

    private final String name;
    private final String key;

    private MahjongVariant(String name) {
        this.name = name;
        this.key = name.toLowerCase(Locale.ROOT);
    }

    /** Whether a name can be declared and sent to clients. */
    public static boolean isValidName(String name) {
        return name != null && name.length() <= MAX_NAME_LENGTH && name.matches(NAME_PATTERN);
    }

    /** Declares an identity for an engine definition to register. */
    public static synchronized MahjongVariant declare(String name) {
        if (!isValidName(name)) throw new IllegalArgumentException("Invalid variant name: " + name);
        return DECLARED.computeIfAbsent(name, MahjongVariant::new);
    }

    public String name() { return name; }
    public String key() { return key; }
    @Override public String toString() { return name; }

    /** Returns the registered identities in engine definition order. */
    public static List<MahjongVariant> values() { return VariantDefinitions.variants(); }

    /** Resolves an exact persisted name among the registered definitions. */
    public static MahjongVariant valueOf(String name) {
        for (var variant : values()) if (variant.name.equals(name)) return variant;
        // Older saves can contain undeclared names longer than the network limit.
        if (name == null || !name.matches(NAME_PATTERN))
            throw new IllegalArgumentException("Invalid mahjong variant name: " + name);
        throw new UnknownName(name);
    }

    /** A well-formed name with no registered engine definition. */
    public static final class UnknownName extends IllegalArgumentException {
        private final String variantName;

        private UnknownName(String variantName) {
            super("Unknown mahjong variant: " + variantName);
            this.variantName = variantName;
        }

        public String variantName() { return variantName; }

        /** Finds the missing name through codec or storage exception wrappers. */
        public static boolean caused(Throwable failure) {
            for (var cause = failure; cause != null; cause = cause.getCause())
                if (cause instanceof UnknownName) return true;
            return false;
        }
    }

    static final class NameAdapter extends TypeAdapter<MahjongVariant> {
        @Override public void write(JsonWriter out, MahjongVariant variant) throws IOException {
            out.value(variant.name());
        }

        @Override public MahjongVariant read(JsonReader in) throws IOException {
            if (in.peek() != JsonToken.STRING) throw new JsonSyntaxException("Expected a mahjong variant name");
            try {
                return valueOf(in.nextString());
            } catch (IllegalArgumentException invalid) {
                throw new JsonSyntaxException(invalid);
            }
        }
    }
}
