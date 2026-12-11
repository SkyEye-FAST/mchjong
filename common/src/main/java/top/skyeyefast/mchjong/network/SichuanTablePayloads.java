package top.skyeyefast.mchjong.network;

import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.SichuanCodec;
import top.skyeyefast.mchjong.engine.SichuanRoomSettings;
import top.skyeyefast.mchjong.engine.SichuanRules;
import top.skyeyefast.mchjong.engine.SichuanSession;
import top.skyeyefast.mchjong.engine.SichuanView;
import top.skyeyefast.mchjong.engine.TableSession;

public final class SichuanTablePayloads implements TablePayloadVariants.Variant {
    public record View(String view, SichuanRoomSettings settings) implements TableViewPayload.Body {
        public View {
            Objects.requireNonNull(view);
            Objects.requireNonNull(settings);
        }

        @Override public MahjongVariant variant() { return MahjongVariant.SICHUAN; }
    }

    public static Component roundCaption(SichuanView view) {
        return roundCaption(view.handNumber(), view.rules().matchHands());
    }

    public static Component roundCaption(int handNumber, int matchHands) {
        return Component.translatable("sichuan.mchjong.indicator_round", handNumber, matchHands);
    }

    @Override public Component roundCaption(TableSession current) {
        var view = ((SichuanSession) current).view(null);
        return view == null ? null : roundCaption(view.game());
    }

    public record Rules(SichuanRules baseRules) implements TableRulesPayload.Proposal {
        public Rules { Objects.requireNonNull(baseRules); }

        @Override public MahjongVariant variant() { return MahjongVariant.SICHUAN; }
        @Override public SichuanRules resolve() { return baseRules; }
    }

    @Override public View project(TableSession current, TablePayloadVariants.Projection projection) {
        var session = (SichuanSession) current;
        var view = session.view(projection.viewer());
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

    @Override public Rules readRules(RegistryFriendlyByteBuf buffer) { return new Rules(readBaseRules(buffer)); }

    @Override public void writeRules(RegistryFriendlyByteBuf buffer, TableRulesPayload.Proposal proposal) {
        writeBaseRules(buffer, ((Rules) proposal).baseRules());
    }

    static SichuanRules readBaseRules(RegistryFriendlyByteBuf buffer) {
        return new SichuanRules(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
            buffer.readVarInt(), buffer.readVarInt(), TablePayloadCodecs.readBoolean(buffer), TablePayloadCodecs.readBoolean(buffer),
            buffer.readVarInt(), TablePayloadCodecs.readBoolean(buffer), TablePayloadCodecs.readBoolean(buffer),
            TablePayloadCodecs.readBoolean(buffer), TablePayloadCodecs.readBoolean(buffer));
    }

    static void writeBaseRules(RegistryFriendlyByteBuf buffer, SichuanRules rules) {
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
