package top.skyeyefast.mchjong.network;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Requests missing bundles from one advertised snapshot. */
public record PresetRequestPayload(UUID snapshot, int kinds) implements MahjongPayload {
    private static final int ALL_KINDS = (1 << Kind.values().length) - 1;
    public static final ResourceLocation TYPE = MahjongContent.id("preset_request");

    public static PresetRequestPayload decode(FriendlyByteBuf buffer) {
        return new PresetRequestPayload(buffer.readUUID(), buffer.readUnsignedByte());
    }

    @Override public void write(FriendlyByteBuf buffer) {
        buffer.writeUUID(snapshot);
        buffer.writeByte(kinds);
    }

    public boolean valid() { return kinds != 0 && (kinds & ~ALL_KINDS) == 0; }
    @Override public ResourceLocation id() { return TYPE; }
}
