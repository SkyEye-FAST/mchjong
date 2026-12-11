package top.skyeyefast.mchjong.network;

import static top.skyeyefast.mchjong.engine.FreePlayDefinition.FREE_PLAY;

import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.FreePlayCodec;
import top.skyeyefast.mchjong.engine.FreePlayProfile;
import top.skyeyefast.mchjong.engine.FreePlayRules;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.FreePlayView;
import top.skyeyefast.mchjong.engine.HandCalculator.FixedRules;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TaiwanGameState;
import top.skyeyefast.mchjong.engine.ZungJungDefinition;
import top.skyeyefast.mchjong.text.RoundCaptions;

public final class FreePlayTablePayloads implements TablePayloadVariants.Variant {
    FreePlayTablePayloads() {}

    /** How the table markers are named for the variant whose equipment a free play table uses. */
    public enum MarkerFamily {
        /** A round wind and honba. */
        RIICHI,
        /** A prevailing wind and dealer repeats. */
        PREVAILING_WIND,
        /** Dealer repeats only: Sichuan mahjong has no wind tiles and Zung Jung mahjong no prevailing wind. */
        NO_WIND;

        public static MarkerFamily of(MahjongVariant variant) {
            if (variant == MahjongVariant.RIICHI) return RIICHI;
            return variant == MahjongVariant.SICHUAN || variant == ZungJungDefinition.ZUNG_JUNG ? NO_WIND : PREVAILING_WIND;
        }
    }

    /** Resolves calculator rules for a free play profile's active tile set, or null if unsupported. */
    public static Object calculatorRules(FreePlayProfile profile, int tileSet) {
        if (profile == null || tileSet < 0 || tileSet >= profile.tileSets().size()) return null;
        var rules = profile.tileSets().get(tileSet).rules();
        if (rules instanceof TaiwanGameState.Rules saved) return saved.restore();
        if (rules != null) return rules;
        if (profile.variant() == MahjongVariant.MCR) return FixedRules.MCR;
        if (profile.variant() == ZungJungDefinition.ZUNG_JUNG) return FixedRules.ZUNG_JUNG;
        return null;
    }

    /** The round wind and repeat count in the words of the profile's variant; empty when there is nothing to name. */
    public static Component roundCaption(MahjongVariant profileVariant, FreePlayView.Markers markers) {
        var wind = RoundCaptions.wind(markers.roundWind());
        int repeats = markers.repeatCount();
        return switch (MarkerFamily.of(profileVariant)) {
            case RIICHI -> Component.translatable("free_play.mchjong.round_caption.riichi", wind, repeats);
            case PREVAILING_WIND -> repeats == 0 ? Component.translatable("free_play.mchjong.round_caption.wind", wind)
                : Component.translatable("free_play.mchjong.round_caption.wind_repeat", wind, repeats);
            case NO_WIND -> repeats == 0 ? Component.empty()
                : Component.translatable("free_play.mchjong.round_caption.repeat", repeats);
        };
    }

    @Override public Component roundCaption(TableSession current) {
        var session = (FreePlaySession) current;
        var view = session.view(null);
        if (view == null) return null;
        var caption = roundCaption(session.profile().variant(), view.table().markers());
        return caption.getString().isEmpty() ? null : caption;
    }

    public record View(String view, FreePlayRules rules) implements TableViewPayload.Body {
        public View {
            Objects.requireNonNull(view);
            Objects.requireNonNull(rules);
            if (rules.profile().length() > FreePlayProfile.ID_LIMIT)
                throw new IllegalArgumentException("Free play profile id exceeds limit");
        }

        @Override public MahjongVariant variant() { return FREE_PLAY; }
    }

    public record Rules(String profile) implements TableRulesPayload.Proposal {
        public Rules {
            Objects.requireNonNull(profile);
            if (profile.isBlank() || profile.length() > FreePlayProfile.ID_LIMIT)
                throw new IllegalArgumentException("Invalid free play profile id");
        }

        @Override public MahjongVariant variant() { return FREE_PLAY; }
        @Override public FreePlayRules resolve() { return new FreePlayRules(profile); }
    }

    @Override public View project(TableSession current, TablePayloadVariants.Projection projection) {
        var session = (FreePlaySession) current;
        var view = session.view(projection.viewer());
        return new View(view == null ? "" : FreePlayCodec.encodeSessionView(view), session.rules());
    }

    @Override public View readView(RegistryFriendlyByteBuf buffer) {
        return new View(buffer.readUtf(TableNetworking.VIEW_LIMIT), new FreePlayRules(buffer.readUtf(FreePlayProfile.ID_LIMIT)));
    }

    @Override public void writeView(RegistryFriendlyByteBuf buffer, TableViewPayload.Body body) {
        var view = (View) body;
        buffer.writeUtf(view.view(), TableNetworking.VIEW_LIMIT);
        buffer.writeUtf(view.rules().profile(), FreePlayProfile.ID_LIMIT);
    }

    @Override public Rules readRules(RegistryFriendlyByteBuf buffer) {
        return new Rules(buffer.readUtf(FreePlayProfile.ID_LIMIT));
    }

    @Override public void writeRules(RegistryFriendlyByteBuf buffer, TableRulesPayload.Proposal proposal) {
        buffer.writeUtf(((Rules) proposal).profile(), FreePlayProfile.ID_LIMIT);
    }
}
