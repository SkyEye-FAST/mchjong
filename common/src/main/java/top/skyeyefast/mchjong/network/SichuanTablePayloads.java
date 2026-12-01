package top.skyeyefast.mchjong.network;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import top.skyeyefast.mchjong.client.ClientSichuanNetworking;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.SichuanCodec;
import top.skyeyefast.mchjong.engine.SichuanRoomSettings;
import top.skyeyefast.mchjong.engine.SichuanRules;
import top.skyeyefast.mchjong.engine.SichuanSession;
import top.skyeyefast.mchjong.engine.TableSession;

public final class SichuanTablePayloads implements TablePayloadVariants.Variant {
    public record View(String view, SichuanRoomSettings settings) implements TableViewPayload.Body {
        public View {
            Objects.requireNonNull(view);
            Objects.requireNonNull(settings);
        }

        @Override public MahjongVariant variant() { return MahjongVariant.SICHUAN; }
    }

    public record Rules(SichuanRules baseRules) implements TableRulesPayload.Proposal {
        public Rules { Objects.requireNonNull(baseRules); }

        @Override public MahjongVariant variant() { return MahjongVariant.SICHUAN; }
        @Override public SichuanRules resolve() { return baseRules; }
    }

    @Override public View project(TableSession current, UUID viewer) {
        var session = (SichuanSession) current;
        var view = session.view(viewer);
        return new View(view == null ? "" : SichuanCodec.encodeSessionView(view), session.roomSettings());
    }

    @Override public View readView(RegistryFriendlyByteBuf buffer) {
        var view = buffer.readUtf(TableNetworking.VIEW_LIMIT);
        var settings = new SichuanRoomSettings(readBaseRules(buffer), TablePayloadCodecs.readClock(buffer),
            TablePayloadCodecs.readBoolean(buffer));
        return new View(view, settings);
    }

    @Override public void writeView(RegistryFriendlyByteBuf buffer, TableViewPayload.Body body) {
        var view = (View) body;
        buffer.writeUtf(view.view(), TableNetworking.VIEW_LIMIT);
        writeBaseRules(buffer, view.settings().rules());
        TablePayloadCodecs.writeClock(buffer, view.settings().timeControl());
        buffer.writeBoolean(view.settings().rulesEditable());
    }

    @Override public void receive(TableViewPayload payload) {
        ClientSichuanNetworking.receive(payload, (View) payload.body());
    }

    @Override public Rules readRules(RegistryFriendlyByteBuf buffer) { return new Rules(readBaseRules(buffer)); }

    @Override public void writeRules(RegistryFriendlyByteBuf buffer, TableRulesPayload.Proposal proposal) {
        writeBaseRules(buffer, ((Rules) proposal).baseRules());
    }

    private static SichuanRules readBaseRules(RegistryFriendlyByteBuf buffer) {
        return new SichuanRules(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
            buffer.readVarInt(), buffer.readVarInt(), TablePayloadCodecs.readBoolean(buffer), TablePayloadCodecs.readBoolean(buffer),
            buffer.readVarInt(), TablePayloadCodecs.readBoolean(buffer), TablePayloadCodecs.readBoolean(buffer),
            TablePayloadCodecs.readBoolean(buffer), TablePayloadCodecs.readBoolean(buffer));
    }

    private static void writeBaseRules(RegistryFriendlyByteBuf buffer, SichuanRules rules) {
        buffer.writeVarInt(rules.fanCap()); buffer.writeVarInt(rules.selfDrawBonus());
        buffer.writeVarInt(rules.concealedKongPayment()); buffer.writeVarInt(rules.discardKongPayment());
        buffer.writeVarInt(rules.addedKongPayment()); buffer.writeVarInt(rules.activeFlowerPigPenalty());
        buffer.writeBoolean(rules.transferKongOnShoot()); buffer.writeBoolean(rules.refundKongWhenNotReady());
        buffer.writeVarInt(rules.matchHands());
        buffer.writeBoolean(rules.separateKongFan()); buffer.writeBoolean(rules.selectFirstDiscard());
        buffer.writeBoolean(rules.addedKongAfterKongIsShoot());
        buffer.writeBoolean(rules.eastWestLongWall());
    }
}
