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
import top.skyeyefast.mchjong.engine.McrSession;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.item.McrDeck;
import top.skyeyefast.mchjong.network.McrTablePayloads;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

final class McrClientDefinition implements ClientVariantDefinition {
    record Snapshot(McrSession.View view, McrDeck deck, DyeColor cloth, TimeControl timeControl)
        implements ClientTableState.Snapshot {}

    static Snapshot state(MahjongTableBlockEntity table) {
        return table == null || table.clientState() == null ? null : table.clientState().snapshot(Snapshot.class);
    }

    static McrSession.View view(MahjongTableBlockEntity table) {
        var state = state(table);
        return state == null ? null : state.view();
    }

    @Override public MahjongVariant variant() { return MahjongVariant.MCR; }
    @Override public void receive(TableViewPayload payload) {
        ClientMcrNetworking.receive(payload, (McrTablePayloads.View) payload.body());
    }

    @Override public Screen tableScreen(BlockPos pos, boolean immersive) { return new McrTableScreen(pos, immersive); }
    @Override public Screen lobbyScreen(BlockPos pos) { return new McrLobbyScreen(pos); }
    @Override public boolean lobbyShowing(Screen root, BlockPos pos) {
        return root instanceof McrLobbyScreen lobby && lobby.tablePos().equals(pos);
    }

    @Override public List<RoomLobby.Option> rulesOptions(Screen parent, MahjongTableBlockEntity table, TableRoomView room) {
        return List.of(new RoomLobby.Option(Component.translatable("rules.mchjong.title"), Component.literal("›"), null, true, null,
            () -> Minecraft.getInstance().setScreen(new McrRulesScreen(parent))));
    }

    @Override public MahjongTableRenderer.WorldRender extractWorldRender(MahjongTableBlockEntity table) {
        var state = state(table);
        if (state == null || state.view() == null || state.deck() == null) return null;
        var game = state.view().game();
        var pieces = McrTableScene.build(game);
        var animation = TableAnimation.of(table);
        var pos = table.getBlockPos();
        boolean automatic = table.automatic();
        long now = Util.getMillis();
        return (pose, buffers, collector, light) -> {
            var active = Minecraft.getInstance().screen instanceof McrTableScreen screen
                && screen.tablePos().equals(pos) ? screen : null;
            McrSceneRenderer.render(pieces, state.deck(), pose, buffers, light,
                piece -> active == null ? 0 : active.highlight(piece),
                piece -> active != null && active.selected(piece), animation, now,
                piece -> active == null ? Vec3.ZERO : active.handlingOffset(piece));
            if (automatic) TableIndicator.render(game, pose, buffers, light);
            TableDice.renderWorld(game, pose, collector, light);
        };
    }

    @Override public TileDimensions tileDimensions() { return TileDimensions.LARGE; }
    @Override public MeldLayout meldLayout(Meld meld, int owner, boolean reveal) {
        return MeldLayout.chinese(meld, owner, reveal, tileDimensions());
    }

    @Override public Component replayTitle(ReplayMatch.Header match) { return Component.translatable("mcr.mchjong.title"); }
    @Override public Component replayRoundLabel(ReplayMatch match, int index) {
        return Component.translatable("mcr.mchjong.indicator_round", Component.translatable("wind.mchjong."
            + new String[]{"east", "south", "west", "north"}[index / 4] + ".short"), index + 1);
    }
    @Override public ReplayPresentation replay(ReplayMatch match, int index) { return ReplayPresentation.mcr(match, index); }

    @Override public Component pattern(String id) {
        return Component.translatable("mcr.mchjong.fan." + id);
    }
    @Override public Component bestWin(MatchSummary.BestWin best) { return Component.translatable("mcr.mchjong.total_fan", best.fan()); }
    @Override public String ruleHelpAwardPrefix(String entry) { return entry.startsWith("mcr_fan_") ? "mcr.mchjong.fan." : null; }
}
