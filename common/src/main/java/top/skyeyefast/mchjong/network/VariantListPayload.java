package top.skyeyefast.mchjong.network;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.world.MahjongContent;

/** The server's required mahjong variants, encoded independently of the client registry. */
public record VariantListPayload(List<String> names) implements MahjongPayload {
    public static final ResourceLocation TYPE = MahjongContent.id("variant_list");

    public VariantListPayload {
        names = List.copyOf(names);
        if (names.stream().anyMatch(name -> !name.matches("[A-Z][A-Z0-9_]*"))
            || new java.util.HashSet<>(names).size() != names.size())
            throw new IllegalArgumentException("Invalid variant names");
    }

    public static void send(ServerPlayer player) {
        var payload = new VariantListPayload(MahjongVariant.values().stream().map(MahjongVariant::name).toList());
        player.connection.send(PayloadPackets.clientbound(payload));
    }

    public static VariantListPayload decode(FriendlyByteBuf buffer) {
        int count = buffer.readVarInt();
        if (count < 0 || count > buffer.readableBytes()) throw new IllegalArgumentException("Invalid variant count");
        var names = new java.util.ArrayList<String>();
        for (int i = 0; i < count; i++) names.add(buffer.readUtf(TablePayloadCodecs.VARIANT_LIMIT));
        return TablePayloadCodecs.requireEnd(buffer, new VariantListPayload(names));
    }

    @Override public void write(FriendlyByteBuf buffer) {
        buffer.writeCollection(names, (b, name) -> b.writeUtf(name, TablePayloadCodecs.VARIANT_LIMIT));
    }

    @Override public ResourceLocation id() { return TYPE; }
}
