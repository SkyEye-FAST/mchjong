package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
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
                        TileFacePreset preset, TileAppearance appearance, boolean holeWall, boolean tileBag,
                        DyeColor cloth, java.util.function.IntUnaryOperator artwork, boolean finished) {
        Presentation(long revision, long decision, int hand, TableBoardState board, TableResultState result, TableRoomView room,
                     TileFacePreset preset, TileMaterial material, DyeColor back, Identifier backPreset,
                     DyeColor cloth, java.util.function.IntUnaryOperator artwork, boolean finished) {
            this(revision, decision, hand, board, result, room, preset, TileAppearance.uniform(material, back, backPreset), false, false,
                cloth, artwork, finished);
        }
        TileMaterial material() { return appearance.opaque().material(); }
        DyeColor back() { return appearance.opaque().back(); }
        Identifier backPreset() { return appearance.opaque().backPreset(); }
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
    protected void renderCollapsedHud(GuiGraphicsExtractor g, Presentation p, TableBoard board, int mx, int my,
                                      int layoutWidth, int layoutHeight, float scale, List<ScreenRectangle> bounds) {
        TableHud.render(font, g, p.board(), p.room(), p.result().seats().stream().map(TableResultState.Seat::status).toList(),
            layoutWidth, layoutHeight, immersive(), TableHud.exclusions(this, null, null, board),
            p.preset(), p.material(), p.back(), p.backPreset(), mx, my, p.artwork(),
            TablePointDisplay.active(pos), bounds);
    }
    protected void renderOverlay(GuiGraphicsExtractor g, Presentation p, int mx, int my, int layoutWidth, int layoutHeight, float scale) {}
    protected final boolean overWidget(double x, double y) {
        return children().stream().filter(net.minecraft.client.gui.components.AbstractWidget.class::isInstance)
            .map(net.minecraft.client.gui.components.AbstractWidget.class::cast)
            .anyMatch(widget -> widget.isVisible() && x >= widget.getX() && x < widget.getRight() && y >= widget.getY() && y < widget.getBottom());
    }
    Screen afterDrawer() {
        if (!resultCleared()) return this;
        return ClientVariantDefinitions.get(table().clientState().variant()).tableScreen(pos, immersive());
    }
    public void receivedView() { pending = false; rebuild(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g) {}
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
        boolean compact = !framed && immersive() && p.result().washizu() != null && RiichiHud.compactToolbar();
        TableToolbar.build(this, pos, p.room(), w, immersive(), framed, compact, this::toggleView).forEach(this::addRenderableWidget);
        var pages = new java.util.ArrayList<TableResults.Page>();
        pages.add(TableResults.Page.HAND); pages.add(TableResults.Page.POINTS);
        if (p.result().washizu() != null) pages.add(TableResults.Page.STAKES);
        if (standings) pages.add(TableResults.Page.MATCH);
        if (!p.result().payments().isEmpty()) pages.add(TableResults.Page.PAYMENTS);
        var frame = new ResultFrame(w, h, s, TableToolbar.left(w, immersive(), framed, compact)).fitTabs(font, pages);
        // Beside the button back to the table, a winning hand can be opened in the calculator.
        var calculatorLabel = Component.translatable("calculator.mchjong.open");
        var table = table();
        var drawer = table != null && table.manualPayments() && p.room().viewerSeat() >= 0
            ? TableToolbar.drawer(pos, p.room().viewerSeat(), 0, h - Math.round(48 * s), s, () -> {}) : null;
        var footer = frame.buttons(framed && !p.result().wins().isEmpty() ? Math.round((font.width(calculatorLabel) + 20) * s) : 0,
            drawer == null ? 0 : drawer.getWidth());
        var calculator = footer.calculator();
        if (drawer != null) {
            if (framed) {
                drawer.setWidth(footer.drawer().width());
                drawer.setPosition(footer.drawer().left(), footer.drawer().top());
            } else drawer.setX(w - Math.round(10 * s) - drawer.getWidth());
            addRenderableWidget(drawer);
        }
        if (shown) {
            var tableButton = expanded ? footer.table() : new ScreenRectangle(Math.round(10 * s), h - Math.round(48 * s), Math.round(100 * s), Math.round(20 * s));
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
                }).shortCaption(Component.translatable("calculator.mchjong.open.short")).textScale(s));
            if (expanded) {
                int tabWidth = frame.tabWidth(font, pages, s);
                for (int i = 0; i < pages.size(); i++) { var tab = pages.get(i);
                    addRenderableWidget(new MahjongButton(frame.tabX(i, tabWidth), frame.tabTop(), tabWidth, frame.tabHeight(),
                        ResultFrame.tabLabel(tab), ignored -> {
                            settlement.select(tab, () -> sendAcknowledge(p, true)); rebuild(); })
                        .shortCaption(ResultFrame.shortTabLabel(tab)).selected(tab == settlement.page()).textScale(s));
                }
                var body = frame.body();
                results = addRenderableWidget(new TableResults(font, p.result(), p.preset(), p.appearance(),
                    body.left(), body.top(), body.width(), body.height(), winner, settlement.page(), settlement.pageStarted(), s)
                    .readout(settlement.readout()).artwork(p.artwork())
                    .participantIds(seat -> seat < p.room().seats().size() ? p.room().seats().get(seat).participant().id() : null));
            }
        }
        if (results != null) camera.releasePointHold();
        var primary = framed ? footer.primary()
            : new ScreenRectangle((w - Math.min(Math.round(260 * s), w - Math.round(24 * s))) / 2, h - Math.round(26 * s), Math.min(Math.round(260 * s), w - Math.round(24 * s)), Math.round(20 * s));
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
    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partial = g.partialTicks();
        framePartial = partial;
        var p = snapshot(); if (p == null) return;
        if (revision != p.revision() || revealUntil != 0 && Util.getMillis() >= revealUntil && p.room().exitVote() == null) rebuild();
        var c = canvas(); int mx = (int) c.localX(mouseX), my = (int) c.localY(mouseY);
        float s = TableCanvas.interfaceScale(immersive());
        c.begin(g);
        try {
            TableBoard board = null;
            informationBounds.clear();
            if (immersive()) {
                g.fill(0, 0, c.width(), c.height(), MahjongUi.INPUT);
                board = new TableBoard(p.board(), 20, c.width() - 20, 68, c.height() - 112, c.height(), true).table(pos).holeWall(p.holeWall())
                    .tileBag(p.tileBag());
                board.render(g, p.board(), p.preset(), -2, p.appearance(), p.cloth(), null, 0, p.artwork(), false);
            }
            if (results == null) renderCollapsedHud(g, p, board, mx, my, c.width(), c.height(), s, informationBounds);
            if (results != null) new ResultFrame(c.width(), c.height(), s).paint(g, settlement.page());
            g.nextStratum();
            TableExitControls.renderVote(g, font, p.room(), c.width(), c.height(), s);
            MahjongUi.withMouse(g, mx, my, () -> super.extractRenderState(g));
            c.fixWidgetTooltip(g, this, mouseX, mouseY, mx, my, 1);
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
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (super.keyPressed(event)) return true;
        if (TableKeyMappings.matches(TableKeyMappings.TOGGLE_VIEW, event) && canToggleView()) {
            toggleView();
            return true;
        }
        return false;
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double x = event.x(), y = event.y(); int button = event.button();
        if (!canvas().contains(x, y)) {
            if (TableKeyMappings.matchesMouse(TableKeyMappings.TOGGLE_VIEW, event) && canToggleView()) {
                toggleView();
                return true;
            }
            return false;
        }
        double lx = canvas().localX(x), ly = canvas().localY(y);
        if (super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(lx, ly, event.buttonInfo()), doubleClick)) return true;
        if (TableKeyMappings.matchesMouse(TableKeyMappings.TOGGLE_VIEW, event) && canToggleView()) {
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
    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double x = event.x(), y = event.y(); int button = event.button();
        if (button == 0) camera.releasePointHold();
        if (camera.releaseDrag(button, () -> {})) return true;
        return super.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(canvas().localX(x), canvas().localY(y), event.buttonInfo()));
    }
    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        double x = event.x(), y = event.y(); int button = event.button();
        return camera.drag(button, dx, dy, MahjongUi.shiftDown()) || super.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(canvas().localX(x), canvas().localY(y), event.buttonInfo()), dx / canvas().scale(), dy / canvas().scale());
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!canvas().contains(x, y)) return false;
        if (super.mouseScrolled(canvas().localX(x), canvas().localY(y), horizontal, vertical)) return true;
        return camera.scroll(vertical, MahjongUi.shiftDown());
    }
}
