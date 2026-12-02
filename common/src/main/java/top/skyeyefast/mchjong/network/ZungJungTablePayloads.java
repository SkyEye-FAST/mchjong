package top.skyeyefast.mchjong.network;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.ZungJungCodec;
import top.skyeyefast.mchjong.engine.ZungJungDefinition;
import top.skyeyefast.mchjong.engine.ZungJungSession;

public final class ZungJungTablePayloads implements TablePayloadVariants.Variant {
    public record View(String view, TimeControl timeControl) implements TableViewPayload.Body {
        public View {
            Objects.requireNonNull(view);
            Objects.requireNonNull(timeControl);
        }

        @Override public MahjongVariant variant() { return ZungJungDefinition.ZUNG_JUNG; }
    }

    @Override public View project(TableSession current, UUID viewer) {
        var session = (ZungJungSession) current;
        var view = session.view(viewer);
        return new View(view == null ? "" : ZungJungCodec.encodeSessionView(view), session.timeControl());
    }

    @Override public View readView(RegistryFriendlyByteBuf buffer) {
        return new View(buffer.readUtf(TableNetworking.VIEW_LIMIT), TablePayloadCodecs.readClock(buffer));
    }

    @Override public void writeView(RegistryFriendlyByteBuf buffer, TableViewPayload.Body body) {
        var view = (View) body;
        buffer.writeUtf(view.view(), TableNetworking.VIEW_LIMIT);
        TablePayloadCodecs.writeClock(buffer, view.timeControl());
    }

}
