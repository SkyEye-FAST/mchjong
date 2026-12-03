package top.skyeyefast.mchjong.network;

import net.minecraft.network.FriendlyByteBuf;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.VariantApi;

public final class TablePayloadCodecs {
    static final int VARIANT_LIMIT = 64;

    private TablePayloadCodecs() {}

    static MahjongVariant readVariant(FriendlyByteBuf buffer) {
        return MahjongVariant.valueOf(buffer.readUtf(VARIANT_LIMIT));
    }

    static void writeVariant(FriendlyByteBuf buffer, MahjongVariant variant) {
        buffer.writeUtf(variant.name(), VARIANT_LIMIT);
    }

    @VariantApi
    public static TimeControl readClock(FriendlyByteBuf buffer) {
        return new TimeControl(buffer.readVarInt(), buffer.readVarInt());
    }

    @VariantApi
    public static void writeClock(FriendlyByteBuf buffer, TimeControl control) {
        buffer.writeVarInt(control.reserveSeconds());
        buffer.writeVarInt(control.moveSeconds());
    }

    @VariantApi
    public static boolean readBoolean(FriendlyByteBuf buffer) {
        return switch (buffer.readUnsignedByte()) {
            case 0 -> false;
            case 1 -> true;
            default -> throw new IllegalArgumentException("Invalid table payload boolean");
        };
    }

    static <T> T requireEnd(FriendlyByteBuf buffer, T payload) {
        if (buffer.isReadable()) throw new IllegalArgumentException("Trailing bytes in table payload");
        return payload;
    }
}
