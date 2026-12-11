package top.skyeyefast.mchjong.network;

import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.ZungJungCodec;
import top.skyeyefast.mchjong.engine.ZungJungDefinition;
import top.skyeyefast.mchjong.engine.ZungJungSession;
import top.skyeyefast.mchjong.engine.ZungJungView;

public final class ZungJungTablePayloads implements TablePayloadVariants.Variant {
    public record View(String view, TimeControl timeControl) implements TableViewPayload.Body {
        public View {
            Objects.requireNonNull(view);
            Objects.requireNonNull(timeControl);
        }

        @Override public MahjongVariant variant() { return ZungJungDefinition.ZUNG_JUNG; }
    }

    public static Component roundCaption(ZungJungView view) {
        return roundCaption(view.handNumber());
    }

    /** Zung Jung has no prevailing wind, so the label counts hands without naming a round wind. */
    public static Component roundCaption(int handNumber) {
        return Component.translatable("zung_jung.mchjong.indicator_round", handNumber);
    }

    @Override public Component roundCaption(TableSession current) {
        var view = ((ZungJungSession) current).view(null);
        return view == null ? null : roundCaption(view.game());
    }

    @Override public View project(TableSession current, TablePayloadVariants.Projection projection) {
        var session = (ZungJungSession) current;
        var view = session.view(projection.viewer());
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
