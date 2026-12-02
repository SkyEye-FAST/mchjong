package top.skyeyefast.mchjong.hongkong.client;

import static top.skyeyefast.mchjong.hongkong.engine.HongKongDefinition.HONG_KONG;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.client.ChineseClientDefinition;
import top.skyeyefast.mchjong.client.ChineseTableModel;
import top.skyeyefast.mchjong.client.MeldLayout;
import top.skyeyefast.mchjong.client.ReplayPresentation;
import top.skyeyefast.mchjong.client.RoomLobby;
import top.skyeyefast.mchjong.client.TableChildScreen;
import top.skyeyefast.mchjong.client.TileDimensions;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.hongkong.engine.HongKongCodec;
import top.skyeyefast.mchjong.hongkong.engine.HongKongRules;
import top.skyeyefast.mchjong.hongkong.network.HongKongTablePayloads;
import top.skyeyefast.mchjong.item.ChineseDeck;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

final class HongKongClientDefinition implements ChineseClientDefinition {
    record Snapshot(HongKongTableControls controls, ChineseTableModel model, ChineseDeck deck, DyeColor cloth,
                    HongKongRules rules, TimeControl timeControl) implements ChineseClientDefinition.Snapshot {}

    @Override public MahjongVariant variant() { return HONG_KONG; }

    @Override public Snapshot decode(TableViewPayload payload) {
        var body = (HongKongTablePayloads.View) payload.body();
        var view = body.view().isEmpty() ? null : HongKongCodec.decodeSessionView(body.view());
        var room = payload.room();
        if ((room.lifecycle() == TableSession.Lifecycle.LOBBY) != (view == null)
            || view != null && (!view.tableId().equals(room.tableId()) || !view.incarnation().equals(room.incarnation())
                || view.game().viewerSeat() != room.viewerSeat() || !view.game().rules().equals(body.rules()))) return null;
        var composition = body.rules().flowers() ? ChineseDeck.Composition.WITH_FLOWERS : ChineseDeck.Composition.WITHOUT_FLOWERS;
        return new Snapshot(view == null ? null : new HongKongTableControls(view),
            view == null ? null : HongKongTableAdapter.model(view.game()), ChineseClientDefinition.deck(payload, composition),
            payload.cloth(), body.rules(), body.timeControl());
    }

    @Override public List<RoomLobby.Option> rulesOptions(Screen parent, MahjongTableBlockEntity table, TableRoomView room) {
        return List.of(new RoomLobby.Option(Component.translatable("rules.mchjong.title"), Component.literal("›"), null, true, null,
            () -> Minecraft.getInstance().setScreen(new HongKongRulesScreen(this, parent, table.getBlockPos()))));
    }

    @Override public Consumer<Boolean> rulesRefresh(Screen screen, BlockPos pos) {
        var rules = TableChildScreen.find(screen, HongKongRulesScreen.class);
        return rules != null && rules.tablePos().equals(pos) ? rules::receivedView : null;
    }

    @Override public TileDimensions tileDimensions() { return TileDimensions.LARGE; }
    @Override public MeldLayout meldLayout(Meld meld, int owner, boolean reveal) {
        return MeldLayout.chinese(meld, owner, true, tileDimensions());
    }

    @Override public Component replayTitle(ReplayMatch.Header match) { return Component.translatable("hong_kong.mchjong.title"); }
    @Override public Component replayRoundLabel(ReplayMatch match, int index) { return HongKongTableAdapter.round(index + 1); }
    @Override public ReplayPresentation replay(ReplayMatch match, int index) { return HongKongTableAdapter.replay(match, index); }
    @Override public boolean replayHasNextWallTile(int remaining) { return remaining > 0; }

    @Override public Component statisticsName(int players) { return Component.translatable("hong_kong.mchjong.title"); }
    @Override public Component discardWin() { return Component.translatable("hong_kong.mchjong.discard_win"); }
    @Override public Component pattern(String id) { return HongKongTableAdapter.pattern(id); }
    @Override public Component bestWin(MatchSummary.BestWin best) { return HongKongTableAdapter.faan(best.fan()); }
    @Override public String ruleHelpAwardPrefix(String entry) { return null; }
}
