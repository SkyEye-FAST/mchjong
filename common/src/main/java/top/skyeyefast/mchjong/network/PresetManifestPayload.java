package top.skyeyefast.mchjong.network;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Identifies the available bundles in category order. */
public record PresetManifestPayload(UUID snapshot, List<String> hashes) implements CustomPacketPayload {
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
    public static final Type<PresetManifestPayload> TYPE = new Type<>(MahjongContent.id("preset_manifest"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PresetManifestPayload> CODEC = new StreamCodec<>() {
        @Override public PresetManifestPayload decode(RegistryFriendlyByteBuf buffer) {
            return TablePayloadCodecs.requireEnd(buffer, new PresetManifestPayload(buffer.readUUID(),
                List.of(buffer.readUtf(64), buffer.readUtf(64), buffer.readUtf(64), buffer.readUtf(64))));
        }

        @Override public void encode(RegistryFriendlyByteBuf buffer, PresetManifestPayload value) {
            buffer.writeUUID(value.snapshot());
            for (String hash : value.hashes()) buffer.writeUtf(hash, 64);
        }
    };

    public PresetManifestPayload {
        hashes = List.copyOf(hashes);
        if (hashes.size() != Kind.values().length || hashes.stream().anyMatch(hash -> !hash.isEmpty() && !HASH.matcher(hash).matches()))
            throw new IllegalArgumentException("Invalid preset manifest hashes");
    }

    public String hash(Kind kind) { return hashes.get(kind.ordinal()); }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
