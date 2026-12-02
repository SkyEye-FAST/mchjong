package top.skyeyefast.mchjong.hongkong.network;

import static top.skyeyefast.mchjong.hongkong.engine.HongKongDefinition.HONG_KONG;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.hongkong.engine.HongKongCodec;
import top.skyeyefast.mchjong.hongkong.engine.HongKongRules;
import top.skyeyefast.mchjong.hongkong.engine.HongKongSession;
import top.skyeyefast.mchjong.network.TableNetworking;
import top.skyeyefast.mchjong.network.TablePayloadCodecs;
import top.skyeyefast.mchjong.network.TablePayloadVariants;
import top.skyeyefast.mchjong.network.TableRulesPayload;
import top.skyeyefast.mchjong.network.TableViewPayload;

public final class HongKongTablePayloads implements TablePayloadVariants.Variant {
    public record View(String view, HongKongRules rules, TimeControl timeControl) implements TableViewPayload.Body {
        public View {
            Objects.requireNonNull(view);
            Objects.requireNonNull(rules);
            Objects.requireNonNull(timeControl);
        }

        @Override public MahjongVariant variant() { return HONG_KONG; }
    }

    public record Rules(boolean flowers) implements TableRulesPayload.Proposal {
        @Override public MahjongVariant variant() { return HONG_KONG; }
        @Override public HongKongRules resolve() { return new HongKongRules(flowers); }
    }

    @Override public View project(TableSession current, UUID viewer) {
        var session = (HongKongSession) current;
        var view = session.view(viewer);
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
