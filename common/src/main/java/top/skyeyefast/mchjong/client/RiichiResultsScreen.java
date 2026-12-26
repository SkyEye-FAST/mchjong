package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.RiichiAction;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.SettlementTiming;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.TableActionPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Presents and confirms the settlement of a Riichi mahjong hand. */
final class RiichiResultsScreen extends TableResultsScreen {
    private final RiichiHud information = new RiichiHud();
    private RiichiView resultView;
    private TableResultState result;
    private List<List<Integer>> drawWaits = List.of();
    private Component informationTooltip;

    RiichiResultsScreen(BlockPos pos, boolean immersive) {
        super(pos, immersive, Component.translatable("ui.mchjong.title"));
    }

    private RiichiView view() {
        return RiichiClientDefinition.view(table());
    }

    @Override protected boolean resultCleared() {
        var view = view();
        return view != null && !TableResults.available(view);
    }

    @Override protected Presentation snapshot() {
        var table = table();
        var view = RiichiClientDefinition.view(table);
        if (table == null || view == null || !TableResults.available(view) || table.clientRoom() == null) return null;
        if (view != resultView) {
            result = TableResultState.riichi(view);
            drawWaits = view.exhaustiveDraw() ? view.seats().stream().map(seat ->
                RiichiDrawReveal.waits(seat.exposed(), seat.hand(), seat.melds(), view.rules().sanma())).toList() : List.of();
            resultView = view;
        }
        var equipment = table.equipment();
        return new Presentation(view.revision(), view.decision(), view.handNumber(), TableBoardState.live(view), result,
            table.clientRoom(), equipment.preset(), TileAppearance.of(equipment, view.rules()), view.rules().holeWall(),
            RiichiTableScene.bagTable(view),
            equipment.hasCloth() ? equipment.clothColor() : null, TileMesh::face,
            view.phase() == RiichiView.Phase.MATCH_END);
    }

    @Override protected List<top.skyeyefast.mchjong.engine.CalculatorInput> calculatorInputs() {
        var view = view();
        return view == null ? List.of() : top.skyeyefast.mchjong.engine.CalculatorImports.fromLive(view);
    }

    @Override protected ResultReadout createReadout(Presentation p, long now) {
        var readout = RiichiAudio.result(tablePos(), resultView);
        return readout != null ? readout : super.createReadout(p, now);
    }

    @Override protected void tickReadout(Presentation p, long now) {
        if (RiichiAudio.result(tablePos(), resultView) != settlement.readout()) super.tickReadout(p, now);
    }

    @Override protected long initialRevealUntil(Presentation p, long now) {
        return resultView != null && resultView.exhaustiveDraw() ? now + SettlementTiming.DRAW_REVEAL_TICKS * 50L : 0;
    }

    @Override protected boolean useReturnToLobby(Presentation p) { return false; }

    @Override protected boolean canSkipSettlement(Presentation p) {
        return findAction(resultView, RiichiAction.Type.SKIP_SETTLEMENT) >= 0;
    }

    @Override protected void sendAcknowledge(Presentation p, boolean presented) {
        if (resultView == null || minecraft.getConnection() == null
            || !p.room().tableId().equals(resultView.tableId())) return;
        int index = findAction(resultView, presented ? RiichiAction.Type.SETTLEMENT_DONE : RiichiAction.Type.SKIP_SETTLEMENT);
        if (index < 0) return;
        if (!presented) pending = true;
        minecraft.getConnection().send(PayloadPackets.serverbound(
            new TableActionPayload(tablePos(), resultView.tableId(), p.room().incarnation(), resultView.decision(), index)));
    }

    private static int findAction(RiichiView view, RiichiAction.Type type) {
        for (int index = 0; index < view.actions().size(); index++)
            if (view.actions().get(index).type() == type) return index;
        return -1;
    }

    @Override protected void renderCollapsedHud(GuiGraphics g, Presentation p, TableBoard board, int mx, int my,
                                                int layoutWidth, int layoutHeight, float scale, List<ScreenRectangle> bounds) {
        var table = table();
        var view = resultView;
        if (table == null || view == null) return;
        information.render(font, g, view, p.room(), table.clientBotService(), layoutWidth, layoutHeight,
            p.preset(), p.appearance(), board, TablePointDisplay.active(tablePos()));
        bounds.addAll(information.bounds());
        if (view.exhaustiveDraw()) renderDrawWaits(g, table, view, board, layoutWidth, layoutHeight, scale);
        informationTooltip = information.tooltip(mx, my);
    }

    @Override protected void renderOverlay(GuiGraphics g, Presentation p, int mx, int my,
                                           int layoutWidth, int layoutHeight, float scale) {
        if (informationTooltip == null || overWidget(mx, my)) return;
        g.pose().pushPose();
        g.pose().scale(scale, scale, 1);
        g.renderTooltip(font, font.split(informationTooltip, Math.min(320, (int) (layoutWidth / scale) - 24)),
            (screenWidth, screenHeight, x, y, w, h) -> DefaultTooltipPositioner.INSTANCE
                .positionTooltip((int) (layoutWidth / scale), (int) (layoutHeight / scale), x, y, w, h),
            (int) (mx / scale), (int) (my / scale));
        g.pose().popPose();
    }

    private void renderDrawWaits(GuiGraphics graphics, MahjongTableBlockEntity table, RiichiView view,
                                 TableBoard board, int layoutWidth, int layoutHeight, float scale) {
        if (drawWaits.stream().allMatch(List::isEmpty)) return;
        int viewer = view.viewerSeat();
        boolean immersive = immersive();
        var animation = RiichiAnimation.of(table);
        animation.accept(view, RiichiAnimation.dealTicks(table), Util.getMillis());
        var frames = TableSettings.get().animations ? animation.sample(Util.getMillis()) : animation.settled();
        var projection = immersive ? null : SeatedTableProjection.capture(tablePos(), width, height, framePartial);
        var own = immersive ? new ScreenRectangle(0, layoutHeight - 24, layoutWidth, 0)
            : RiichiTableScreen.seatedHandBounds(viewer, frames, projection, layoutWidth, layoutHeight, piece -> false);
        var occupied = TableHud.exclusions(this, own.height() > 0 ? own : null, null, board);
        occupied.addAll(information.bounds());
        var revealed = new ScreenRectangle[drawWaits.size()];
        for (int seat = 0; seat < revealed.length; seat++) {
            if (board != null && TableSettings.get().showRiver) {
                var river = board.riverArea(seat);
                occupied.add(new ScreenRectangle(river.x(), river.y(), river.width(), river.height()));
            }
            if (!view.seats().get(seat).exposed()) continue;
            revealed[seat] = seat == viewer && !immersive ? own
                : immersive ? board.exposedHand(seat)
                : RiichiTableScreen.seatedHandBounds(seat, frames, projection, layoutWidth, layoutHeight, piece -> false);
            if ((immersive || seat != viewer) && revealed[seat] != null && revealed[seat].height() > 0) occupied.add(revealed[seat]);
        }
        var equipment = table.equipment();
        for (int seat = 0; seat < drawWaits.size(); seat++) {
            var bounds = revealed[seat];
            if (drawWaits.get(seat).isEmpty() || bounds == null || bounds.height() == 0) continue;
            int center = bounds.left() + bounds.width() / 2;
            RiichiDrawReveal.render(graphics, drawWaits.get(seat), center, bounds.top(),
                layoutWidth, layoutHeight, scale, occupied, equipment.preset(), equipment.material(),
                equipment.back(), equipment.backPreset());
        }
    }
}
