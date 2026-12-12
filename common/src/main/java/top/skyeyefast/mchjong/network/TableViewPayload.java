package top.skyeyefast.mchjong.network;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.item.DeckAdmission;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.WorldSettings;

/** The public table appearance, room settings and recipient-safe match projection. */
@VariantApi
public record TableViewPayload(BlockPos pos, TableRoomView room, DeckAdmission.Appearance deck, DyeColor cloth,
                               boolean open, boolean controlReply, boolean leaveDecision, WorldSettings.Policy world,
                               Body body) implements CustomPacketPayload {
    public interface Body {
        MahjongVariant variant();
    }

    private static final int ROOM_LIMIT = 8192;
    private static final int POLICY_LIMIT = 8192;
    private static final int RESOURCE_ID_LIMIT = 32767;
    private static final Body UNKNOWN_VARIANT = () -> null;
    private static final TableViewPayload IGNORED =
        new TableViewPayload(BlockPos.ZERO, null, null, null, false, false, false, null, UNKNOWN_VARIANT);

    public TableViewPayload {
        pos = Objects.requireNonNull(pos).immutable();
        if (body != UNKNOWN_VARIANT) {
            Objects.requireNonNull(room);
            Objects.requireNonNull(cloth);
            Objects.requireNonNull(world);
            if (room.variant() != body.variant()) throw new IllegalArgumentException("Table view variant does not match its room");
        }
    }

    public MahjongVariant variant() { return body.variant(); }
    boolean ignored() { return this == IGNORED; }

    public static final Type<TableViewPayload> TYPE = new Type<>(MahjongContent.id("table_view"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TableViewPayload> CODEC = new StreamCodec<>() {
        @Override public TableViewPayload decode(RegistryFriendlyByteBuf buffer) {
            var pos = buffer.readBlockPos();
            TablePayloadVariants.Variant variant;
            try {
                variant = TablePayloadVariants.get(TablePayloadCodecs.readVariant(buffer));
            } catch (MahjongVariant.UnknownName missing) {
                // A view can arrive before the variant handshake. Its body has no local codec.
                buffer.skipBytes(buffer.readableBytes());
                return IGNORED;
            }
            var room = readJson(buffer, ROOM_LIMIT, TableRoomView.class);
            var deck = readDeck(buffer);
            var cloth = TablePayloadCodecs.readEnum(buffer, DyeColor.class);
            boolean open = TablePayloadCodecs.readBoolean(buffer);
            boolean controlReply = TablePayloadCodecs.readBoolean(buffer);
            boolean leaveDecision = TablePayloadCodecs.readBoolean(buffer);
            var world = readJson(buffer, POLICY_LIMIT, WorldSettings.Policy.class);
            var body = variant.readView(buffer);
            return TablePayloadCodecs.requireEnd(buffer, new TableViewPayload(pos, room, deck, cloth, open, controlReply, leaveDecision, world, body));
        }

        @Override public void encode(RegistryFriendlyByteBuf buffer, TableViewPayload value) {
            if (value.ignored()) throw new IllegalArgumentException("Cannot send an ignored table view");
            buffer.writeBlockPos(value.pos());
            TablePayloadCodecs.writeVariant(buffer, value.variant());
            buffer.writeUtf(TableNetworking.JSON.toJson(value.room()), ROOM_LIMIT);
            writeDeck(buffer, value.deck());
            TablePayloadCodecs.writeEnum(buffer, value.cloth());
            buffer.writeBoolean(value.open());
            buffer.writeBoolean(value.controlReply());
            buffer.writeBoolean(value.leaveDecision());
            buffer.writeUtf(TableNetworking.JSON.toJson(value.world()), POLICY_LIMIT);
            TablePayloadVariants.get(value.variant()).writeView(buffer, value.body());
        }
    };

    static <T> T readJson(RegistryFriendlyByteBuf buffer, int limit, Class<T> type) {
        try (var reader = new JsonReader(new StringReader(buffer.readUtf(limit)))) {
            var value = TableNetworking.JSON.getAdapter(type).read(reader);
            if (value == null || reader.peek() != JsonToken.END_DOCUMENT)
                throw new IllegalArgumentException("Expected one table view JSON object");
            return value;
        } catch (IOException invalid) {
            throw new IllegalArgumentException("Invalid table view JSON", invalid);
        }
    }

    private static DeckAdmission.Appearance readDeck(RegistryFriendlyByteBuf buffer) {
        if (!TablePayloadCodecs.readBoolean(buffer)) return null;
        var material = TablePayloadCodecs.readEnum(buffer, TileMaterial.class);
        var back = TablePayloadCodecs.readBoolean(buffer) ? TablePayloadCodecs.readEnum(buffer, DyeColor.class) : null;
        var face = new TileFacePreset(Identifier.parse(buffer.readUtf(RESOURCE_ID_LIMIT)));
        var backPreset = Identifier.parse(buffer.readUtf(RESOURCE_ID_LIMIT));
        return new DeckAdmission.Appearance(material, back, face, backPreset);
    }

    private static void writeDeck(RegistryFriendlyByteBuf buffer, DeckAdmission.Appearance deck) {
        buffer.writeBoolean(deck != null);
        if (deck == null) return;
        TablePayloadCodecs.writeEnum(buffer, deck.material());
        buffer.writeBoolean(deck.back() != null);
        if (deck.back() != null) TablePayloadCodecs.writeEnum(buffer, deck.back());
        buffer.writeUtf(deck.face().id().toString(), RESOURCE_ID_LIMIT);
        buffer.writeUtf(deck.backPreset().toString(), RESOURCE_ID_LIMIT);
    }

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
