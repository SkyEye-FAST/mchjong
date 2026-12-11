package top.skyeyefast.mchjong.network;

import static top.skyeyefast.mchjong.engine.HongKongDefinition.HONG_KONG;

import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.HongKongCodec;
import top.skyeyefast.mchjong.engine.HongKongRules;
import top.skyeyefast.mchjong.engine.HongKongSession;
import top.skyeyefast.mchjong.engine.HongKongView;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.text.RoundCaptions;

public final class HongKongTablePayloads implements TablePayloadVariants.Variant {
    HongKongTablePayloads() {}

    public record View(String view, HongKongRules rules, TimeControl timeControl) implements TableViewPayload.Body {
        public View {
            Objects.requireNonNull(view);
            Objects.requireNonNull(rules);
            Objects.requireNonNull(timeControl);
        }

        @Override public MahjongVariant variant() { return HONG_KONG; }
    }

    public static Component roundCaption(HongKongView view) {
        return roundCaption(view.handNumber());
    }

    public static Component roundCaption(int handNumber) {
        return Component.translatable("hong_kong.mchjong.round",
            RoundCaptions.wind((handNumber - 1) / 4), (handNumber - 1) % 4 + 1);
    }

    @Override public Component roundCaption(TableSession current) {
        var view = ((HongKongSession) current).view(null);
        return view == null ? null : roundCaption(view.game());
    }

    public record Rules(boolean flowers) implements TableRulesPayload.Proposal {
        @Override public MahjongVariant variant() { return HONG_KONG; }
        @Override public HongKongRules resolve() { return new HongKongRules(flowers); }
    }

    @Override public View project(TableSession current, TablePayloadVariants.Projection projection) {
        var session = (HongKongSession) current;
        var view = session.view(projection.viewer());
        return new View(view == null ? "" : HongKongCodec.encodeSessionView(view), session.rules(), session.timeControl());
    }

    @Override public View readView(RegistryFriendlyByteBuf buffer) {
        return new View(buffer.readUtf(TableNetworking.VIEW_LIMIT), new HongKongRules(TablePayloadCodecs.readBoolean(buffer)),
            TablePayloadCodecs.readClock(buffer));
    }

    @Override public void writeView(RegistryFriendlyByteBuf buffer, TableViewPayload.Body body) {
        var view = (View) body;
        buffer.writeUtf(view.view(), TableNetworking.VIEW_LIMIT);
        buffer.writeBoolean(view.rules().flowers());
        TablePayloadCodecs.writeClock(buffer, view.timeControl());
    }

    @Override public Rules readRules(RegistryFriendlyByteBuf buffer) {
        return new Rules(TablePayloadCodecs.readBoolean(buffer));
    }

    @Override public void writeRules(RegistryFriendlyByteBuf buffer, TableRulesPayload.Proposal proposal) {
        buffer.writeBoolean(((Rules) proposal).flowers());
    }
}
