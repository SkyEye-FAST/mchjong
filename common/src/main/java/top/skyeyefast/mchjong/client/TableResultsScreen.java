package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.engine.RoomAction;
import top.skyeyefast.mchjong.engine.SettlementTiming;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.network.NextHandPayload;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Settlement stays on the same table canvas, with shared receipt, points and standings tabs. */
public abstract class TableResultsScreen extends Screen {
    record Presentation(long revision, long decision, int hand, TableBoardState board, TableResultState result, TableRoomView room,
                        TileFacePreset preset, TileAppearance appearance, boolean holeWall,
                        DyeColor cloth, java.util.function.IntUnaryOperator artwork, boolean finished) {
        Presentation(long revision, long decision, int hand, TableBoardState board, TableResultState result, TableRoomView room,
                     TileFacePreset preset, TileMaterial material, DyeColor back, ResourceLocation backPreset,
                     DyeColor cloth, java.util.function.IntUnaryOperator artwork, boolean finished) {
            this(revision, decision, hand, board, result, room, preset, TileAppearance.uniform(material, back, backPreset), false,
                cloth, artwork, finished);
        }
        TileMaterial material() { return appearance.opaque().material(); }
        DyeColor back() { return appearance.opaque().back(); }
        ResourceLocation backPreset() { return appearance.opaque().backPreset(); }
    }
    private final BlockPos pos;
    private final TableViewController camera = new TableViewController();
    protected boolean pending;
    private long revision = -1;
    private long revealUntil;
    private boolean expanded = true;
    protected SettlementPresentation settlement;
    private int hand;
    private TableResults results;
    private int winner;
    protected float framePartial;
    private double tooltipMouseX, tooltipMouseY;
    private final List<ScreenRectangle> informationBounds = new ArrayList<>();
    TableResultsScreen(BlockPos pos, boolean immersive, Component title) {
        super(title); this.pos = pos.immutable(); camera.immersive(immersive);
    }
    public BlockPos tablePos() { return pos; }
    public boolean immersive() { return camera.immersive(); }
    public void resetView() { camera.reset(); }
    protected MahjongTableBlockEntity table() {
        return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity t ? t : null;
    }
    protected abstract Presentation snapshot();
    protected abstract boolean resultCleared();
    protected ResultReadout createReadout(Presentation p, long now) { return new ResultReadout(p.result(), now); }
    protected void tickReadout(Presentation p, long now) { settlement.readout().tick(now, false); }
    protected long initialRevealUntil(Presentation p, long now) { return 0; }
    /** Winning positions of the shown hand for the calculator, in the order of the result's wins. */
    protected List<top.skyeyefast.mchjong.engine.CalculatorInput> calculatorInputs() { return List.of(); }
    protected boolean useReturnToLobby(Presentation p) { return p.room().settlement() != null && p.room().settlement().standings(); }
    protected boolean canSkipSettlement(Presentation p) { return true; }
    protected void sendAcknowledge(Presentation p, boolean presented) {
        if (p.room().viewerSeat() < 0 || minecraft.getConnection() == null) return;
        if (!presented) pending = true;
        minecraft.getConnection().send(PayloadPackets.serverbound(new NextHandPayload(pos,
            p.room().tableId(), p.room().incarnation(), p.decision(), presented)));
    }
    protected void renderCollapsedHud(GuiGraphics g, Presentation p, TableBoard board, int mx, int my,
                                      int layoutWidth, int layoutHeight, float scale, List<ScreenRectangle> bounds) {
        TableHud.render(font, g, p.board(), p.room(), p.result().seats().stream().map(TableResultState.Seat::status).toList(),
            layoutWidth, layoutHeight, immersive(), TableHud.exclusions(this, null, null, board),
            p.preset(), p.material(), p.back(), p.backPreset(), mx, my, p.artwork(),
            TablePointDisplay.active(pos), bounds);
    }
    protected void renderOverlay(GuiGraphics g, Presentation p, int mx, int my, int layoutWidth, int layoutHeight, float scale) {}
    protected final boolean overWidget(double x, double y) {
        return children().stream().filter(net.minecraft.client.gui.components.AbstractWidget.class::isInstance)
            .map(net.minecraft.client.gui.components.AbstractWidget.class::cast)
            .anyMatch(widget -> widget.visible && x >= widget.getX() && x < widget.getRight() && y >= widget.getY() && y < widget.getBottom());
    }
    Screen afterDrawer() {
        if (!resultCleared()) return this;
        return ClientVariantDefinitions.get(table().clientState().variant()).tableScreen(pos, immersive());
    }
    public void receivedView() { pending = false; rebuild(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int x, int y, float partial) {}
    @Override public void removed() { camera.clearInput(); }
    @Override public void tick() {
        camera.tick();
        var p = snapshot();
        if (p == null || settlement == null || p.room().exitVote() != null) return;
        long now = Util.getMillis();
        tickReadout(p, now);
        boolean revealed = revealUntil != 0 && now >= revealUntil;
        if (revealed) {
            revealUntil = 0;
            expanded = true;
            settlement.showDraw(now);
        }
        if (settlement.tick(p.room().settlement(), revealUntil != 0, () -> sendAcknowledge(p, true)) || revealed) rebuild();
    }
    private TableCanvas canvas() { return camera.canvas(width, height); }
    @Override protected void init() { rebuild(); }
    private void toggleView() { camera.toggle(); rebuild(); }
    protected final void rebuild() {
        if (results != null) winner = results.selectedWinner();
        results = null; clearWidgets();
        var p = snapshot(); if (p == null) return;
        if (revision != p.revision()) pending = false;
        revision = p.revision();
        long now = Util.getMillis();
        if (settlement == null || hand != p.hand()) {
            var readout = createReadout(p, now);
            if (!TableSettings.get().animations || p.room().settlement() != null && p.room().settlement().standings())
                readout.finish(now);
            settlement = new SettlementPresentation(readout, p.result().wins().isEmpty(), now);
            hand = p.hand();
            revealUntil = initialRevealUntil(p, now);
            expanded = revealUntil == 0;
            winner = 0;
        } else if (revealUntil != 0 && now >= revealUntil && p.room().exitVote() == null) {
            revealUntil = 0;
            expanded = true;
            settlement.showDraw(now);
        }
        var timing = p.room().settlement();
        settlement.tick(timing, revealUntil != 0, () -> sendAcknowledge(p, true));
        boolean standings = timing != null && timing.standings();
        int w = canvas().width(), h = canvas().height();
        float s = TableCanvas.interfaceScale(immersive());
        if (p.room().exitVote() != null) {
            camera.releasePointHold();
            TableExitControls.voteButtons(pos, p.room(), w, h, s).forEach(this::addRenderableWidget); return;
        }
        boolean shown = TableSettings.get().show(TableSettings.Information.RESULTS);
        boolean framed = shown && expanded;
        TableToolbar.build(this, pos, p.room(), w, immersive(), framed, this::toggleView).forEach(this::addRenderableWidget);
        var frame = new ResultFrame(w, h, s, TableToolbar.left(w, immersive(), framed));
        // Beside the button back to the table, a winning hand can be opened in the calculator.
        var calculatorLabel = Component.translatable("calculator.mchjong.open");
        int calculatorX = frame.tableButton().right() + Math.round(6 * s);
        var calculator = framed && !p.result().wins().isEmpty() ? new net.minecraft.client.gui.navigation.ScreenRectangle(
            calculatorX, frame.footer(), Math.min(Math.round((font.width(calculatorLabel) + 20) * s),
                frame.primary().left() - Math.round(6 * s) - calculatorX), frame.footerHeight()) : null;
        var table = table();
        if (table != null && table.manualPayments() && p.room().viewerSeat() >= 0) {
            // The bottom-right corner stays clear of the status panel, results tabs and confirmation button.
            var drawer = TableToolbar.drawer(pos, p.room().viewerSeat(), 0, h - Math.round(48 * s), s, () -> {});
            drawer.setX((framed ? frame.right() : w - Math.round(10 * s)) - drawer.getWidth());
            if (framed) {
                // An expanded settlement fills that corner, so the drawer joins its foot between the two buttons.
                int from = calculator != null ? calculator.right() : frame.tableButton().right(), to = frame.primary().left();
                if (drawer.getWidth() <= to - from - Math.round(12 * s)) drawer.setPosition((from + to - drawer.getWidth()) / 2, frame.footer());
            }
            addRenderableWidget(drawer);
        }
        if (shown) {
            var tableButton = expanded ? frame.tableButton() : new net.minecraft.client.gui.navigation.ScreenRectangle(Math.round(10 * s), h - Math.round(48 * s), Math.round(100 * s), Math.round(20 * s));
            addRenderableWidget(new MahjongButton(tableButton.left(), tableButton.top(), tableButton.width(), tableButton.height(),
                Component.translatable(expanded ? "ui.mchjong.view_table" : "ui.mchjong.view_results"), ignored -> {
                    if (revealUntil != 0) {
                        revealUntil = 0;
                        settlement.showDraw(Util.getMillis());
                    }
                    expanded = !expanded; rebuild();
                }).textScale(s));
            if (calculator != null) addRenderableWidget(new MahjongButton(calculator.left(), calculator.top(), calculator.width(),
                calculator.height(), calculatorLabel, ignored -> {
                    var inputs = calculatorInputs();
                    if (inputs.isEmpty()) return;
                    int index = results == null ? 0 : results.selectedWinner();
                    CalculatorScreen.open(this, inputs.get(index < inputs.size() ? index : 0));
                }).textScale(s));
            if (expanded) {
                var pages = new java.util.ArrayList<TableResults.Page>();
                pages.add(TableResults.Page.HAND); pages.add(TableResults.Page.POINTS);
                if (p.result().washizu() != null) pages.add(TableResults.Page.STAKES);
                if (standings) pages.add(TableResults.Page.MATCH);
                if (!p.result().payments().isEmpty()) pages.add(TableResults.Page.PAYMENTS);
                int tabWidth = frame.tabWidth(font, pages, s);
                for (int i = 0; i < pages.size(); i++) { var tab = pages.get(i);
                    addRenderableWidget(new MahjongButton(frame.tabX(i, tabWidth), frame.tabTop(), tabWidth, frame.tabHeight(),
                        ResultFrame.tabLabel(tab), ignored -> {
                            settlement.select(tab, () -> sendAcknowledge(p, true)); rebuild(); }).selected(tab == settlement.page()).textScale(s));
                }
                var body = frame.body();
                results = addRenderableWidget(new TableResults(font, p.result(), p.preset(), p.appearance(),
                    body.left(), body.top(), body.width(), body.height(), winner, settlement.page(), settlement.pageStarted(), s)
                    .readout(settlement.readout()).artwork(p.artwork())
                    .participantIds(seat -> seat < p.room().seats().size() ? p.room().seats().get(seat).participant().id() : null));
            }
        }
        if (results != null) camera.releasePointHold();
        var primary = framed ? frame.primary()
            : new net.minecraft.client.gui.navigation.ScreenRectangle((w - Math.min(Math.round(260 * s), w - Math.round(24 * s))) / 2, h - Math.round(26 * s), Math.min(Math.round(260 * s), w - Math.round(24 * s)), Math.round(20 * s));
        if (useReturnToLobby(p)) {
            int action = p.room().actions().indexOf(new RoomAction(RoomAction.Type.RETURN_TO_LOBBY));
            if (action >= 0) addRenderableWidget(new MahjongButton(primary.left(), primary.top(), primary.width(), primary.height(),
                Component.translatable("action.mchjong.return_to_lobby"), ignored -> {
                    if (pending) return; pending = true; RoomLobbyControls.send(pos, p.room(), action); rebuild(); }).primary().textScale(s)).active = !pending;
        } else if (timing != null && p.room().viewerSeat() >= 0) {
            boolean skipped = (timing.skipped() & 1 << p.room().viewerSeat()) != 0;
            var button = new MahjongButton(primary.left(), primary.top(), primary.width(), primary.height(),
                SettlementPresentation.action(timing, p.finished(), skipped), ignored -> {
                    if (pending) return;
                    if (revealUntil != 0) {
                        revealUntil = 0;
                        expanded = true;
                        settlement.showDraw(Util.getMillis());
                    }
                    settlement.skip(() -> sendAcknowledge(p, true), () -> sendAcknowledge(p, false));
                    rebuild();
                }).primary().textScale(s);
            if (timing.stage() != SettlementTiming.Stage.PRESENTATION)
                button.setTooltip(Tooltip.create(Component.translatable("action.mchjong.skip_settlement")));
            button.active = !pending && !skipped && canSkipSettlement(p);
            addRenderableWidget(button);
        }
    }
    @Override public void setTooltipForNextRenderPass(List<net.minecraft.util.FormattedCharSequence> tooltip,
                                                   net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner positioner,
                                                   boolean override) {
        super.setTooltipForNextRenderPass(tooltip, canvas().tooltipPositioner(positioner, this, tooltipMouseX, tooltipMouseY, 1, override), override);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        framePartial = partial;
        var p = snapshot(); if (p == null) return;
        if (revision != p.revision() || revealUntil != 0 && Util.getMillis() >= revealUntil && p.room().exitVote() == null) rebuild();
        var c = canvas(); int mx = (int) c.localX(mouseX), my = (int) c.localY(mouseY);
        tooltipMouseX = mx; tooltipMouseY = my;
        float s = TableCanvas.interfaceScale(immersive());
        c.begin(g);
        try {
            TableBoard board = null;
            informationBounds.clear();
            if (immersive()) {
                g.fill(0, 0, c.width(), c.height(), MahjongUi.INPUT);
                board = new TableBoard(p.board(), 20, c.width() - 20, 68, c.height() - 112, c.height(), true).table(pos).holeWall(p.holeWall());
                board.render(g, p.board(), p.preset(), -2, p.appearance(), p.cloth(), null, 0, p.artwork(), false);
            }
            if (results == null) renderCollapsedHud(g, p, board, mx, my, c.width(), c.height(), s, informationBounds);
            if (results != null) new ResultFrame(c.width(), c.height(), s).paint(g, settlement.page());
            g.pose().pushPose(); g.pose().translate(0, 0, 600);
            TableExitControls.renderVote(g, font, p.room(), c.width(), c.height(), s);
            super.render(g, mx, my, partial);
            g.pose().popPose();
            if (results == null) renderOverlay(g, p, mx, my, c.width(), c.height(), s);
        } finally { c.end(g); }
    }
    private boolean overInformation(double x, double y) {
        return informationBounds.stream().anyMatch(r -> x >= r.left() && x < r.right() && y >= r.top() && y < r.bottom());
    }
    private boolean canToggleView() {
        var p = snapshot();
        return p != null && p.room().exitVote() == null;
    }
    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (super.keyPressed(keyCode, scanCode, modifiers)) return true;
        if (TableKeyMappings.TOGGLE_VIEW.matches(keyCode, scanCode) && canToggleView()) {
            toggleView();
            return true;
        }
        return false;
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (!canvas().contains(x, y)) {
            if (TableKeyMappings.matchesMouse(TableKeyMappings.TOGGLE_VIEW, button) && canToggleView()) {
                toggleView();
                return true;
            }
            return false;
        }
        double lx = canvas().localX(x), ly = canvas().localY(y);
        if (super.mouseClicked(lx, ly, button)) return true;
        if (TableKeyMappings.matchesMouse(TableKeyMappings.TOGGLE_VIEW, button) && canToggleView()) {
            toggleView();
            return true;
        }
        if (button == 1 && camera.cameraEnabled()) { camera.startDrag(); return true; }
        if (button == 0 && results == null && !overInformation(lx, ly)) {
            var p = snapshot();
            if (p != null && p.room().exitVote() == null) {
                camera.holdPoints(pos);
                return true;
            }
        }
        return false;
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0) camera.releasePointHold();
        if (camera.releaseDrag(button, () -> {})) return true;
        return super.mouseReleased(canvas().localX(x), canvas().localY(y), button);
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return camera.drag(button, dx, dy, hasShiftDown()) || super.mouseDragged(canvas().localX(x), canvas().localY(y), button, dx / canvas().scale(), dy / canvas().scale());
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!canvas().contains(x, y)) return false;
        if (super.mouseScrolled(canvas().localX(x), canvas().localY(y), horizontal, vertical)) return true;
        return camera.scroll(vertical, hasShiftDown());
    }
}
