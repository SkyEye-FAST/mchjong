package top.skyeyefast.mchjong.network;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Identifies the available bundles in category order. */
public record PresetManifestPayload(UUID snapshot, List<String> hashes) implements MahjongPayload {
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
    public static final ResourceLocation TYPE = MahjongContent.id("preset_manifest");

    public static PresetManifestPayload decode(FriendlyByteBuf buffer) {
        return new PresetManifestPayload(buffer.readUUID(),
            List.of(buffer.readUtf(64), buffer.readUtf(64), buffer.readUtf(64), buffer.readUtf(64)));
    }

    @Override public void write(FriendlyByteBuf buffer) {
        buffer.writeUUID(snapshot);
        for (String hash : hashes) buffer.writeUtf(hash, 64);
    }

    public PresetManifestPayload {
        hashes = List.copyOf(hashes);
        if (hashes.size() != Kind.values().length || hashes.stream().anyMatch(hash -> !hash.isEmpty() && !HASH.matcher(hash).matches()))
            throw new IllegalArgumentException("Invalid preset manifest hashes");
    }

    public String hash(Kind kind) { return hashes.get(kind.ordinal()); }
    @Override public ResourceLocation id() { return TYPE; }
}
