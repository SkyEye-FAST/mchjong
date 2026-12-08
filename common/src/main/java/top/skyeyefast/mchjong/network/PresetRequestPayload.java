package top.skyeyefast.mchjong.network;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Requests missing bundles from one advertised snapshot. */
public record PresetRequestPayload(UUID snapshot, int kinds) implements CustomPacketPayload {
    private static final int ALL_KINDS = (1 << Kind.values().length) - 1;
    public static final Type<PresetRequestPayload> TYPE = new Type<>(MahjongContent.id("preset_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PresetRequestPayload> CODEC = new StreamCodec<>() {
        @Override public PresetRequestPayload decode(RegistryFriendlyByteBuf buffer) {
            return TablePayloadCodecs.requireEnd(buffer, new PresetRequestPayload(buffer.readUUID(), buffer.readUnsignedByte()));
        }

        @Override public void encode(RegistryFriendlyByteBuf buffer, PresetRequestPayload value) {
            buffer.writeUUID(value.snapshot());
            buffer.writeByte(value.kinds());
        }
    };

    public boolean valid() { return kinds != 0 && (kinds & ~ALL_KINDS) == 0; }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
