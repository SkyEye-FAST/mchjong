package top.skyeyefast.mchjong.network;

import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.McrCodec;
import top.skyeyefast.mchjong.engine.McrSession;
import top.skyeyefast.mchjong.engine.McrView;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.text.RoundCaptions;

public final class McrTablePayloads implements TablePayloadVariants.Variant {
    public record View(String view, TimeControl timeControl) implements TableViewPayload.Body {
        public View {
            Objects.requireNonNull(view);
            Objects.requireNonNull(timeControl);
        }

        @Override public MahjongVariant variant() { return MahjongVariant.MCR; }
    }

    public static Component roundCaption(McrView view) {
        return roundCaption(view.roundWind() - Tile.EAST, view.handNumber());
    }

    public static Component roundCaption(int windIndex, int handNumber) {
        return Component.translatable("mcr.mchjong.indicator_round", RoundCaptions.shortWind(windIndex), handNumber);
    }

    @Override public Component roundCaption(TableSession current) {
        var view = ((McrSession) current).view(null);
        return view == null ? null : roundCaption(view.game());
    }

    @Override public View project(TableSession current, TablePayloadVariants.Projection projection) {
        var session = (McrSession) current;
        var view = session.view(projection.viewer());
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

}
