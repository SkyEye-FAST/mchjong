package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.TaiwanSession;
import top.skyeyefast.mchjong.engine.TaiwanReplay;
import top.skyeyefast.mchjong.engine.TaiwanRoomSettings;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.item.TaiwanDeck;
import top.skyeyefast.mchjong.network.TaiwanTablePayloads;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

final class TaiwanClientDefinition implements ClientVariantDefinition {
    record Snapshot(TaiwanSession.View view, TaiwanDeck deck, DyeColor cloth, TaiwanRoomSettings settings)
        implements ClientTableState.Snapshot {
        @Override public TimeControl timeControl() { return settings.timeControl(); }
    }

    static Snapshot state(MahjongTableBlockEntity table) {
        return table == null || table.clientState() == null ? null : table.clientState().snapshot(Snapshot.class);
    }

    static TaiwanSession.View view(MahjongTableBlockEntity table) {
        var state = state(table);
        return state == null ? null : state.view();
    }

    static TaiwanRoomSettings settings(MahjongTableBlockEntity table) {
        var state = state(table);
        return state == null ? null : state.settings();
    }

    @Override public MahjongVariant variant() { return MahjongVariant.TAIWAN; }
    @Override public void receive(TableViewPayload payload) {
        ClientTaiwanNetworking.receive(payload, (TaiwanTablePayloads.View) payload.body());
    }

    @Override public Screen tableScreen(BlockPos pos, boolean immersive) { return new TaiwanTableScreen(pos, immersive); }
    @Override public Screen lobbyScreen(BlockPos pos) { return new TaiwanLobbyScreen(pos); }
    @Override public boolean lobbyShowing(Screen root, BlockPos pos) {
        return root instanceof TaiwanLobbyScreen lobby && lobby.tablePos().equals(pos);
    }

    @Override public List<RoomLobby.Option> rulesOptions(Screen parent, MahjongTableBlockEntity table, TableRoomView room) {
        return List.of(new RoomLobby.Option(Component.translatable("rules.mchjong.title"), presetSubtitle(parent, table), null, true, null,
            () -> Minecraft.getInstance().setScreen(new TaiwanRulesScreen(parent, table.getBlockPos()))));
    }

    @Override public Component presetSubtitle(Screen parent, MahjongTableBlockEntity table) {
        return Component.translatable(settings(table).presetKey());
    }

    @Override public MahjongTableRenderer.WorldRender extractWorldRender(MahjongTableBlockEntity table) {
        var state = state(table);
        if (state == null || state.view() == null || state.deck() == null) return null;
        var game = state.view().game();
        var pieces = TaiwanTableScene.build(game);
        var animation = TableAnimation.of(table);
        var pos = table.getBlockPos();
        boolean automatic = table.automatic();
        long now = Util.getMillis();
        return (pose, buffers, collector, light) -> {
            var screen = TaiwanTableScreen.active(Minecraft.getInstance().screen);
            var active = screen != null && screen.tablePos().equals(pos) ? screen : null;
            TaiwanSceneRenderer.render(pieces, state.deck(), pose, buffers, light,
                piece -> active == null ? 0 : active.highlight(piece),
                piece -> active != null && active.selected(piece), animation, now,
                piece -> active == null ? Vec3.ZERO : active.handlingOffset(piece));
            if (automatic) TableIndicator.render(state.view(), pose, buffers, light);
            TableDice.renderWorld(game, pose, collector, light);
        };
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
    @Override public ReplayPresentation replay(ReplayMatch match, int index) { return ReplayPresentation.taiwan(match, index); }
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
