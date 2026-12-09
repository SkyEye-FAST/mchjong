package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TaiwanCodec;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.TaiwanReplay;
import top.skyeyefast.mchjong.engine.TaiwanRoomSettings;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.item.ChineseDeck;
import top.skyeyefast.mchjong.network.TaiwanTablePayloads;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

final class TaiwanClientDefinition implements ChineseClientDefinition {
    record Snapshot(TaiwanTableControls controls, ChineseTableModel model, ChineseDeck deck, DyeColor cloth, TaiwanRoomSettings settings)
        implements ChineseClientDefinition.Snapshot {
        @Override public TimeControl timeControl() { return settings.timeControl(); }
    }

    private static Snapshot state(MahjongTableBlockEntity table) {
        return table == null || table.clientState() == null ? null : table.clientState().snapshot(Snapshot.class);
    }

    static TaiwanRoomSettings settings(MahjongTableBlockEntity table) {
        var state = state(table);
        return state == null ? null : state.settings();
    }

    @Override public MahjongVariant variant() { return MahjongVariant.TAIWAN; }
    @Override public Snapshot decode(TableViewPayload payload) {
        var body = (TaiwanTablePayloads.View) payload.body();
        var view = body.view().isEmpty() ? null : TaiwanCodec.decodeSessionView(body.view());
        var room = payload.room();
        if ((room.lifecycle() == TableSession.Lifecycle.LOBBY) != (view == null)
            || view != null && (!view.tableId().equals(room.tableId()) || !view.incarnation().equals(room.incarnation())
                || view.game().recipient() != room.viewerSeat() || !view.game().rules().equals(body.settings().rules()))) return null;
        var composition = body.flowers() ? ChineseDeck.Composition.WITH_FLOWERS : ChineseDeck.Composition.WITHOUT_FLOWERS;
        return new Snapshot(view == null ? null : new TaiwanTableControls(view),
            view == null ? null : TaiwanTableAdapter.model(view), ChineseClientDefinition.deck(payload, composition),
            payload.cloth(), body.settings());
    }

    @Override public Consumer<Boolean> rulesRefresh(Screen screen, BlockPos pos) {
        var rules = TableChildScreen.find(screen, TaiwanRulesScreen.class);
        return rules != null && rules.tablePos().equals(pos) ? rules::receivedView : null;
    }

    @Override public List<RoomLobby.Option> rulesOptions(Screen parent, MahjongTableBlockEntity table, TableRoomView room) {
        return List.of(new RoomLobby.Option(Component.translatable("rules.mchjong.title"), presetSubtitle(parent, table), null, true, null,
            () -> Minecraft.getInstance().gui.setScreen(new TaiwanRulesScreen(parent, table.getBlockPos()))));
    }

    @Override public Component presetSubtitle(Screen parent, MahjongTableBlockEntity table) {
        return Component.translatable(settings(table).presetKey());
    }

    @Override public TileDimensions tileDimensions() { return TileDimensions.TAIWAN; }
    @Override public MeldLayout meldLayout(Meld meld, int owner, boolean reveal) {
        return MeldLayout.chinese(meld, owner, !meld.tiles().contains(Tile.HIDDEN), tileDimensions());
    }
    @Override public int concealedHandSize() { return 16; }

    @Override public Component replayTitle(ReplayMatch.Header match) { return Component.translatable("taiwan.mchjong.title"); }
    @Override public Component replayRoundLabel(ReplayMatch match, int index) {
        var hand = match.payload(TaiwanReplay.class).hands().get(index).recording();
        return Component.translatable("taiwan.mchjong.round", Component.translatable("wind.mchjong."
            + new String[]{"east", "south", "west", "north"}[hand.roundWind() - Tile.EAST] + ".short"),
            hand.opening().dealer() + 1, hand.continuation());
    }
    @Override public ReplayPresentation replay(ReplayMatch match, int index) { return TaiwanTableAdapter.replay(match, index); }
    @Override public boolean replayHasNextWallTile(int remaining) { return remaining != 0; }
    @Override public boolean hidesOtherReplayHands() { return true; }

    @Override public Component discardWin() { return Component.translatable("profile.mchjong.discard_win.taiwan"); }
    @Override public Component pattern(String id) {
        String prefix = "mchjong:taiwan/";
        return id.startsWith(prefix) ? Component.translatable("taiwan.mchjong.pattern." + id.substring(prefix.length()))
            : Component.literal(id);
    }
    @Override public Component bestWin(MatchSummary.BestWin best) { return Component.translatable("taiwan.mchjong.tai", best.tai()); }
    @Override public String ruleHelpAwardPrefix(String entry) { return entry.equals("taiwan_tai") ? "taiwan.mchjong.pattern." : null; }
}
