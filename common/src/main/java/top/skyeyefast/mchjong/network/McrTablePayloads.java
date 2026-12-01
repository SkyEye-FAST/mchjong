package top.skyeyefast.mchjong.network;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import top.skyeyefast.mchjong.client.ClientMcrNetworking;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.McrCodec;
import top.skyeyefast.mchjong.engine.McrSession;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TimeControl;

public final class McrTablePayloads implements TablePayloadVariants.Variant {
    public record View(String view, TimeControl timeControl) implements TableViewPayload.Body {
        public View {
            Objects.requireNonNull(view);
            Objects.requireNonNull(timeControl);
        }

        @Override public MahjongVariant variant() { return MahjongVariant.MCR; }
    }

    @Override public View project(TableSession current, UUID viewer) {
        var session = (McrSession) current;
        var view = session.view(viewer);
        return new View(view == null ? "" : McrCodec.encodeSessionView(view), session.timeControl());
    }

    @Override public View readView(RegistryFriendlyByteBuf buffer) {
        return new View(buffer.readUtf(TableNetworking.VIEW_LIMIT), TablePayloadCodecs.readClock(buffer));
    }

    @Override public void writeView(RegistryFriendlyByteBuf buffer, TableViewPayload.Body body) {
        var view = (View) body;
        buffer.writeUtf(view.view(), TableNetworking.VIEW_LIMIT);
        TablePayloadCodecs.writeClock(buffer, view.timeControl());
    }

    @Override public void receive(TableViewPayload payload) {
        ClientMcrNetworking.receive(payload, (View) payload.body());
    }
}
