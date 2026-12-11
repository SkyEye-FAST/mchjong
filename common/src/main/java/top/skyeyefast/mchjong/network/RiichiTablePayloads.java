package top.skyeyefast.mchjong.network;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.config.YakuSets;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiRoomSettings;
import top.skyeyefast.mchjong.engine.RiichiRuleOption;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.SpectatorHandVisibility;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.YakuSelection;
import top.skyeyefast.mchjong.text.RoundCaptions;
import top.skyeyefast.mchjong.world.BotServiceState;

/** Shared table view and rules codecs for Riichi mahjong. */
public final class RiichiTablePayloads implements TablePayloadVariants.Variant {
    private static final int SETTINGS_LIMIT = 262144;
    private static final int BOT_SERVICE_LIMIT = 2048;
    private static final BotServiceState DEFAULT_BOT_SERVICE = new BotServiceState(null, List.of(), false, false);

    public record View(String view, int redOptions, RiichiRoomSettings settings, BotServiceState botService)
        implements TableViewPayload.Body {
        public View {
            Objects.requireNonNull(view);
            Objects.requireNonNull(settings);
            Objects.requireNonNull(botService);
            if ((redOptions & ~63) != 0) throw new IllegalArgumentException("Invalid red-five capabilities");
        }

        @Override public MahjongVariant variant() { return MahjongVariant.RIICHI; }
    }

    /** A rules proposal references server-owned awards by ID, never by client-supplied definitions. */
    public record Rules(RiichiPreset preset, Map<RiichiRuleOption, Integer> settings, YakuSelectionRequest selection)
        implements TableRulesPayload.Proposal {
        public Rules {
            settings = new RiichiRules(preset, settings, YakuSelection.defaults(MahjongVariant.RIICHI)).settings();
            Objects.requireNonNull(selection);
        }

        public Rules(RiichiRules rules) {
            this(rules.preset(), rules.settings(), YakuSelectionRequest.of(rules.yakuSelection()));
        }

        public RiichiRules rules(YakuSelection selection) {
            try { return new RiichiRules(preset, settings, selection); }
            catch (IllegalArgumentException invalid) { return null; }
        }

        @Override public MahjongVariant variant() { return MahjongVariant.RIICHI; }

        @Override public RiichiRules resolve() {
            var resolved = selection.resolve(variant(), id -> YakuSets.find(id, variant()));
            return resolved == null ? null : rules(resolved);
        }
    }

    public static View project(RiichiSession session, UUID viewer, SpectatorHandVisibility spectatorVisibility,
                               int redOptions, BotServiceState botService) {
        var snapshot = viewer == null ? session.spectatorView(spectatorVisibility) : session.view(viewer);
        return new View(snapshot == null ? "" : TableNetworking.JSON.toJson(snapshot), redOptions,
            session.roomSettings(), botService);
    }

    @Override public View project(TableSession current, UUID viewer) {
        return project((RiichiSession) current, viewer, SpectatorHandVisibility.HIDDEN, 0, DEFAULT_BOT_SERVICE);
    }

    @Override public Component roundCaption(TableSession current) {
        var view = ((RiichiSession) current).view(null);
        return view == null ? null : RoundCaptions.riichi(view);
    }

    @Override public View readView(RegistryFriendlyByteBuf buffer) {
        var view = buffer.readUtf(TableNetworking.VIEW_LIMIT);
        int redOptions = buffer.readUnsignedByte();
        var settings = TableViewPayload.readJson(buffer, SETTINGS_LIMIT, RiichiRoomSettings.class);
        var botService = TableViewPayload.readJson(buffer, BOT_SERVICE_LIMIT, BotServiceState.class);
        return new View(view, redOptions, settings, botService);
    }

    @Override public void writeView(RegistryFriendlyByteBuf buffer, TableViewPayload.Body body) {
        var view = (View) body;
        buffer.writeUtf(view.view(), TableNetworking.VIEW_LIMIT);
        buffer.writeByte(view.redOptions());
        buffer.writeUtf(TableNetworking.JSON.toJson(view.settings()), SETTINGS_LIMIT);
        buffer.writeUtf(TableNetworking.JSON.toJson(view.botService()), BOT_SERVICE_LIMIT);
    }

    @Override public Rules readRules(RegistryFriendlyByteBuf buffer) {
        var preset = buffer.readEnum(RiichiPreset.class);
        var values = new EnumMap<RiichiRuleOption, Integer>(RiichiRuleOption.class);
        for (var option : RiichiRuleOption.values()) values.put(option, buffer.readVarInt());
        return new Rules(preset, values, YakuSelectionRequest.read(buffer));
    }

    @Override public void writeRules(RegistryFriendlyByteBuf buffer, TableRulesPayload.Proposal proposal) {
        var rules = (Rules) proposal;
        buffer.writeEnum(rules.preset());
        for (var option : RiichiRuleOption.values()) buffer.writeVarInt(rules.settings().get(option));
        rules.selection().write(buffer);
    }
}
