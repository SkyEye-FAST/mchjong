package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.SichuanSession;
import top.skyeyefast.mchjong.engine.SichuanReplay;
import top.skyeyefast.mchjong.engine.SichuanRoomSettings;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.item.SichuanDeck;
import top.skyeyefast.mchjong.network.SichuanTablePayloads;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

final class SichuanClientDefinition implements ClientVariantDefinition {
    record Snapshot(SichuanSession.View view, SichuanDeck deck, DyeColor cloth, SichuanRoomSettings settings)
        implements ClientTableState.Snapshot {
        @Override public TimeControl timeControl() { return settings.timeControl(); }
    }

    static Snapshot state(MahjongTableBlockEntity table) {
        return table == null || table.clientState() == null ? null : table.clientState().snapshot(Snapshot.class);
    }

    static SichuanSession.View view(MahjongTableBlockEntity table) {
        var state = state(table);
        return state == null ? null : state.view();
    }

    static SichuanRoomSettings settings(MahjongTableBlockEntity table) {
        var state = state(table);
        return state == null ? null : state.settings();
    }

    @Override public MahjongVariant variant() { return MahjongVariant.SICHUAN; }
    @Override public void receive(TableViewPayload payload) {
        ClientSichuanNetworking.receive(payload, (SichuanTablePayloads.View) payload.body());
    }

    @Override public Screen tableScreen(BlockPos pos, boolean immersive) { return new SichuanTableScreen(pos, immersive); }
    @Override public Screen lobbyScreen(BlockPos pos) { return new SichuanLobbyScreen(pos); }
    @Override public boolean lobbyShowing(Screen root, BlockPos pos) {
        return root instanceof SichuanLobbyScreen lobby && lobby.tablePos().equals(pos);
    }

    @Override public List<RoomLobby.Option> rulesOptions(Screen parent, MahjongTableBlockEntity table, TableRoomView room) {
        var settings = settings(table);
        return List.of(new RoomLobby.Option(Component.translatable("rules.mchjong.title"), Component.translatable(settings.presetKey()), null, true, null,
            () -> Minecraft.getInstance().setScreen(new SichuanRulesScreen(parent, table.getBlockPos(), room, settings))));
    }

    @Override public Component presetSubtitle(Screen parent, MahjongTableBlockEntity table) {
        return Component.translatable(settings(table).presetKey());
    }

    @Override public void renderWorld(MahjongTableBlockEntity table, PoseStack pose, MultiBufferSource buffers, int light) {
        var state = state(table);
        if (state == null || state.view() == null || state.deck() == null) return;
        var screen = SichuanTableScreen.active(Minecraft.getInstance().screen);
        var active = screen != null && screen.tablePos().equals(table.getBlockPos()) ? screen : null;
        var game = state.view().game();
        pose.pushPose();
        pose.translate(.5, 0, .5);
        SichuanSceneRenderer.render(SichuanTableScene.build(game), state.deck(), pose, buffers, light,
            piece -> active == null ? 0 : active.highlight(piece),
            piece -> active != null && active.selected(piece), TableAnimation.of(table), Util.getMillis(),
            piece -> active == null ? Vec3.ZERO : active.handlingOffset(piece));
        if (table.automatic()) TableIndicator.render(game, pose, buffers, light);
        TableDice.renderWorld(game, pose, buffers, light);
        pose.popPose();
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
    @Override public ReplayPresentation replay(ReplayMatch match, int index) { return ReplayPresentation.sichuan(match, index); }

    @Override public Component pattern(String id) {
        return Component.translatable("sichuan.mchjong.fan." + id);
    }
    @Override public Component bestWin(MatchSummary.BestWin best) { return Component.translatable("sichuan.mchjong.fan_value", best.fan(), best.fanValue()); }
    @Override public String ruleHelpAwardPrefix(String entry) { return entry.equals("sichuan_fan") ? "sichuan.mchjong.fan." : null; }
}
