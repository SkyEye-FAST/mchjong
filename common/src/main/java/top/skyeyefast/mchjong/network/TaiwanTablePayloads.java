package top.skyeyefast.mchjong.network;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.config.YakuSets;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TaiwanCodec;
import top.skyeyefast.mchjong.engine.TaiwanGameState;
import top.skyeyefast.mchjong.engine.TaiwanRoomSettings;
import top.skyeyefast.mchjong.engine.TaiwanSession;
import top.skyeyefast.mchjong.engine.TaiwanView;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.YakuSelection;
import top.skyeyefast.mchjong.text.RoundCaptions;

public final class TaiwanTablePayloads implements TablePayloadVariants.Variant {
    private static final int PROPOSAL_BYTES_LIMIT = 16384;

    public record View(String view, TaiwanRoomSettings settings, boolean flowers) implements TableViewPayload.Body {
        public View {
            Objects.requireNonNull(view);
            Objects.requireNonNull(settings);
        }

        @Override public MahjongVariant variant() { return MahjongVariant.TAIWAN; }
    }

    public static Component roundCaption(TaiwanView view) {
        return roundCaption(view.roundWind() - Tile.EAST, view.dealer(), view.continuation());
    }

    public static Component roundCaption(int windIndex, int dealer, int continuation) {
        return Component.translatable("taiwan.mchjong.round", RoundCaptions.shortWind(windIndex), dealer + 1, continuation);
    }

    @Override public Component roundCaption(TableSession current) {
        var view = ((TaiwanSession) current).view(null);
        return view.game() == null ? null : roundCaption(view.game());
    }

    public record Rules(TaiwanGameState.Rules baseRules, YakuSelectionRequest selection) implements TableRulesPayload.Proposal {
        public Rules {
            Objects.requireNonNull(baseRules);
            if (!baseRules.yakuSelection().isDefault()) throw new IllegalArgumentException("Client-supplied award definitions");
            if (TaiwanCodec.encodeRules(baseRules).getBytes(StandardCharsets.UTF_8).length > PROPOSAL_BYTES_LIMIT)
                throw new IllegalArgumentException("Taiwan base rules exceed proposal limit");
            Objects.requireNonNull(selection);
        }

        public Rules(TaiwanGameState.Rules rules) {
            this(rules.withYakuSelection(YakuSelection.defaults(MahjongVariant.TAIWAN)), YakuSelectionRequest.of(rules.yakuSelection()));
        }

        public TaiwanGameState.Rules rules(YakuSelection selection) { return baseRules.withYakuSelection(selection); }

        @Override public MahjongVariant variant() { return MahjongVariant.TAIWAN; }

        @Override public TaiwanGameState.Rules resolve() {
            var resolved = selection.resolve(variant(), id -> YakuSets.find(id, variant()));
            return resolved == null ? null : rules(resolved);
        }
    }

    @Override public View project(TableSession current, TablePayloadVariants.Projection projection) {
        var session = (TaiwanSession) current;
        var view = session.matchView(projection.viewer());
        return new View(view == null ? "" : TaiwanCodec.encodeSessionView(view), session.roomSettings(), session.usesFlowers());
    }

    @Override public View readView(RegistryFriendlyByteBuf buffer) {
        var view = buffer.readUtf(TableNetworking.VIEW_LIMIT);
        var settings = new TaiwanRoomSettings(TaiwanCodec.decodeRules(buffer.readUtf(TaiwanCodec.MAX_RULES_CHARS)),
            TablePayloadCodecs.readClock(buffer), TablePayloadCodecs.readBoolean(buffer));
        return new View(view, settings, TablePayloadCodecs.readBoolean(buffer));
    }

    @Override public void writeView(RegistryFriendlyByteBuf buffer, TableViewPayload.Body body) {
        var view = (View) body;
        buffer.writeUtf(view.view(), TableNetworking.VIEW_LIMIT);
        buffer.writeUtf(TaiwanCodec.encodeRules(view.settings().rules()), TaiwanCodec.MAX_RULES_CHARS);
        TablePayloadCodecs.writeClock(buffer, view.settings().timeControl());
        buffer.writeBoolean(view.settings().rulesEditable());
        buffer.writeBoolean(view.flowers());
    }

    @Override public Rules readRules(RegistryFriendlyByteBuf buffer) {
        return new Rules(TaiwanCodec.decodeRules(buffer.readUtf(TaiwanCodec.MAX_RULES_CHARS)), YakuSelectionRequest.read(buffer));
    }

    @Override public void writeRules(RegistryFriendlyByteBuf buffer, TableRulesPayload.Proposal proposal) {
        var rules = (Rules) proposal;
        buffer.writeUtf(TaiwanCodec.encodeRules(rules.baseRules()), TaiwanCodec.MAX_RULES_CHARS);
        rules.selection().write(buffer);
    }
}
