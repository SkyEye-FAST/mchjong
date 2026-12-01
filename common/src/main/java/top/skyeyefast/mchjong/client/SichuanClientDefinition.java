package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.SichuanCodec;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.SichuanReplay;
import top.skyeyefast.mchjong.engine.SichuanRoomSettings;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.item.ChineseDeck;
import top.skyeyefast.mchjong.network.SichuanTablePayloads;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

final class SichuanClientDefinition implements ChineseClientDefinition {
    record Snapshot(SichuanTableControls controls, ChineseTableModel model, ChineseDeck deck, DyeColor cloth, SichuanRoomSettings settings)
        implements ChineseClientDefinition.Snapshot {
        @Override public TimeControl timeControl() { return settings.timeControl(); }
    }

    private static Snapshot state(MahjongTableBlockEntity table) {
        return table == null || table.clientState() == null ? null : table.clientState().snapshot(Snapshot.class);
    }

    static SichuanRoomSettings settings(MahjongTableBlockEntity table) {
        var state = state(table);
        return state == null ? null : state.settings();
    }

    @Override public MahjongVariant variant() { return MahjongVariant.SICHUAN; }
    @Override public Snapshot decode(TableViewPayload payload) {
        var body = (SichuanTablePayloads.View) payload.body();
        var view = body.view().isEmpty() ? null : SichuanCodec.decodeSessionView(body.view());
        var room = payload.room();
        if ((room.lifecycle() == TableSession.Lifecycle.LOBBY) != (view == null)
            || view != null && (!view.tableId().equals(room.tableId()) || !view.incarnation().equals(room.incarnation())
                || view.game().viewerSeat() != room.viewerSeat() || !view.game().rules().equals(body.settings().rules()))) return null;
        var composition = ChineseDeck.Composition.SUITED_ONLY;
        return new Snapshot(view == null ? null : new SichuanTableControls(view),
            view == null ? null : SichuanTableAdapter.model(view.game()), ChineseClientDefinition.deck(payload, composition),
            payload.cloth(), body.settings());
    }

    @Override public Consumer<Boolean> rulesRefresh(Screen screen, BlockPos pos) {
        var rules = TableChildScreen.find(screen, SichuanRulesScreen.class);
        return rules != null && rules.tablePos().equals(pos) ? rules::receivedView : null;
    }
    @Override public String confirmedKey() { return "sichuan.mchjong.confirmed"; }

    @Override public List<RoomLobby.Option> rulesOptions(Screen parent, MahjongTableBlockEntity table, TableRoomView room) {
        var settings = settings(table);
        return List.of(new RoomLobby.Option(Component.translatable("rules.mchjong.title"), Component.translatable(settings.presetKey()), null, true, null,
            () -> Minecraft.getInstance().setScreen(new SichuanRulesScreen(parent, table.getBlockPos(), room, settings))));
    }

    @Override public Component presetSubtitle(Screen parent, MahjongTableBlockEntity table) {
        return Component.translatable(settings(table).presetKey());
    }

    @Override public TileDimensions tileDimensions() { return TileDimensions.LARGE; }
    @Override public MeldLayout meldLayout(Meld meld, int owner, boolean reveal) {
        return MeldLayout.nativeMeld(meld, owner, tileDimensions(), reveal);
    }
    @Override public TableSettings.Information seatBadge() { return TableSettings.Information.STATUS; }

    @Override public Component replayTitle(ReplayMatch.Header match) { return Component.translatable("sichuan.mchjong.title"); }
    @Override public Component replayRoundLabel(ReplayMatch match, int index) {
        return Component.translatable("sichuan.mchjong.indicator_round", index + 1,
            match.payload(SichuanReplay.class).rules().matchHands());
    }
    @Override public ReplayPresentation replay(ReplayMatch match, int index) { return SichuanTableAdapter.replay(match, index); }

    @Override public Component pattern(String id) {
        return Component.translatable("sichuan.mchjong.fan." + id);
    }
    @Override public Component bestWin(MatchSummary.BestWin best) { return Component.translatable("sichuan.mchjong.fan_value", best.fan(), best.fanValue()); }
    @Override public String ruleHelpAwardPrefix(String entry) { return entry.equals("sichuan_fan") ? "sichuan.mchjong.fan." : null; }
}
