package top.skyeyefast.mchjong.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TimeControl;

public final class TablePayloadCodecs {
    private static final int VARIANT_LIMIT = 64;

    private TablePayloadCodecs() {}

    static MahjongVariant readVariant(RegistryFriendlyByteBuf buffer) {
        return MahjongVariant.valueOf(buffer.readUtf(VARIANT_LIMIT));
    }

    static void writeVariant(RegistryFriendlyByteBuf buffer, MahjongVariant variant) {
        buffer.writeUtf(variant.name(), VARIANT_LIMIT);
    }

    public static TimeControl readClock(RegistryFriendlyByteBuf buffer) {
        return new TimeControl(buffer.readVarInt(), buffer.readVarInt());
    }

    public static void writeClock(RegistryFriendlyByteBuf buffer, TimeControl control) {
        buffer.writeVarInt(control.reserveSeconds());
        buffer.writeVarInt(control.moveSeconds());
    }

    public static boolean readBoolean(RegistryFriendlyByteBuf buffer) {
        return switch (buffer.readUnsignedByte()) {
            case 0 -> false;
            case 1 -> true;
            default -> throw new IllegalArgumentException("Invalid table payload boolean");
        };
    }

    static <T> T requireEnd(RegistryFriendlyByteBuf buffer, T payload) {
        if (buffer.isReadable()) throw new IllegalArgumentException("Trailing bytes in table payload");
        return payload;
    }
}
