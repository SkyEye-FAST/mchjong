package top.skyeyefast.mchjong.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.VariantApi;

public final class TablePayloadCodecs {
    static final int VARIANT_LIMIT = 64;

    private TablePayloadCodecs() {}

    static MahjongVariant readVariant(RegistryFriendlyByteBuf buffer) {
        return MahjongVariant.valueOf(buffer.readUtf(VARIANT_LIMIT));
    }

    static void writeVariant(RegistryFriendlyByteBuf buffer, MahjongVariant variant) {
        buffer.writeUtf(variant.name(), VARIANT_LIMIT);
    }

    @VariantApi
    public static TimeControl readClock(RegistryFriendlyByteBuf buffer) {
        return new TimeControl(buffer.readVarInt(), buffer.readVarInt());
    }

    @VariantApi
    public static void writeClock(RegistryFriendlyByteBuf buffer, TimeControl control) {
        buffer.writeVarInt(control.reserveSeconds());
        buffer.writeVarInt(control.moveSeconds());
    }

    @VariantApi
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

    static <T extends Enum<T>> T readEnum(RegistryFriendlyByteBuf buffer, Class<T> type) {
        T[] values = type.getEnumConstants();
        int ordinal = buffer.readVarInt();
        if (ordinal < 0 || ordinal >= values.length) {
            throw new IllegalArgumentException("Invalid " + type.getSimpleName() + " ordinal: " + ordinal);
        }
        return values[ordinal];
    }

    static void writeEnum(RegistryFriendlyByteBuf buffer, Enum<?> value) {
        buffer.writeVarInt(value.ordinal());
    }
}
