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
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.engine.RoomAction;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Settlement stays on the same table canvas, with shared receipt, points and standings tabs. */
abstract class TableResultsScreen extends Screen {
    record Presentation(long revision, TableBoardState board, TableResultState result, TableRoomView room,
                        TileFacePreset preset, TileMaterial material, DyeColor back, ResourceLocation backPreset,
                        DyeColor cloth, java.util.function.IntUnaryOperator artwork, boolean finished) {}
    private final BlockPos pos;
    private final TableViewController camera = new TableViewController();
    protected boolean pending;
    private long revision = -1;
    private final long started = Util.getMillis();
    private boolean expanded = true;
    private TableResults.Page page = TableResults.Page.HAND;
    private TableResults results;
    private int winner;
    private ResultReadout readout;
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
    Screen afterDrawer() {
        if (!resultCleared()) return this;
        return ClientVariantDefinitions.get(table().clientState().variant()).tableScreen(pos, immersive());
    }
    /** Adds the button that confirms the next hand within {@code bounds}. */
    protected abstract void nextHandButton(net.minecraft.client.gui.navigation.ScreenRectangle bounds, float scale);
    protected Component progressText() { return Component.empty(); }
    public void receivedView() { pending = false; rebuild(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int x, int y, float partial) {}
    @Override public void removed() { camera.clearInput(); }
    @Override public void tick() { camera.tick(); if (readout != null) readout.tick(Util.getMillis(), false); }
    private TableCanvas canvas() { return camera.canvas(width, height); }
    @Override protected void init() { rebuild(); }
    private void toggleView() { camera.toggle(); rebuild(); }
    protected final void rebuild() {
        if (results != null) winner = results.selectedWinner();
        results = null; clearWidgets();
        var p = snapshot(); if (p == null) return;
        if (revision != p.revision()) pending = false;
        revision = p.revision();
        int w = canvas().width(), h = canvas().height();
        float s = TableCanvas.interfaceScale(immersive());
        if (p.room().exitVote() != null) {
            camera.releasePointHold();
            TableExitControls.voteButtons(pos, p.room(), w, h, s).forEach(this::addRenderableWidget); return;
        }
        TableToolbar.build(this, pos, p.room(), w, immersive(), this::toggleView).forEach(this::addRenderableWidget);
        boolean shown = TableSettings.get().show(TableSettings.Information.RESULTS);
        var frame = new ResultFrame(w, h, s, TableToolbar.left(w, immersive()));
        if (p.room().manual() && p.room().viewerSeat() >= 0) {
            // The bottom-right corner stays clear of the status panel, results tabs and confirmation button.
            var drawer = TableToolbar.drawer(pos, p.room().viewerSeat(), 0, h - Math.round(48 * s), s, () -> {});
            drawer.setX(w - Math.round(10 * s) - drawer.getWidth());
            if (shown && expanded) {
                // An expanded settlement fills that corner, so the drawer joins its foot between the two buttons.
                int from = frame.tableButton().right(), to = frame.primary().left();
                if (drawer.getWidth() <= to - from - Math.round(12 * s)) drawer.setPosition((from + to - drawer.getWidth()) / 2, frame.footer());
            }
            addRenderableWidget(drawer);
        }
        if (shown) {
            var tableButton = expanded ? frame.tableButton() : new net.minecraft.client.gui.navigation.ScreenRectangle(Math.round(10 * s), h - Math.round(48 * s), Math.round(100 * s), Math.round(20 * s));
            addRenderableWidget(new MahjongButton(tableButton.left(), tableButton.top(), tableButton.width(), tableButton.height(),
                Component.translatable(expanded ? "ui.mchjong.view_table" : "ui.mchjong.view_results"), ignored -> {
                    if (readout != null) readout.finish(Util.getMillis()); expanded = !expanded; rebuild(); }).textScale(s));
            if (expanded) {
                var pages = new java.util.ArrayList<TableResults.Page>();
                pages.add(TableResults.Page.HAND); pages.add(TableResults.Page.POINTS);
                if (p.finished()) pages.add(TableResults.Page.MATCH);
                if (!p.result().payments().isEmpty()) pages.add(TableResults.Page.PAYMENTS);
                int tabWidth = frame.tabWidth(font, pages, s);
                for (int i = 0; i < pages.size(); i++) { var tab = pages.get(i);
                    addRenderableWidget(new MahjongButton(frame.tabX(i, tabWidth), frame.top(), tabWidth, frame.tabHeight(),
                        ResultFrame.tabLabel(tab), ignored -> {
                            if (readout != null) readout.finish(Util.getMillis()); page = tab; rebuild(); }).selected(tab == page).textScale(s));
                }
                if (readout == null) { readout = new ResultReadout(p.result(), started); if (!TableSettings.get().animations) readout.finish(started); }
                var body = frame.body();
                results = addRenderableWidget(new TableResults(font, p.result(), p.preset(), p.material(), p.back(), p.backPreset(),
                    body.left(), body.top(), body.width(), body.height(), winner, page, started, s).readout(readout).artwork(p.artwork()));
            }
        }
        if (results != null) camera.releasePointHold();
        var primary = shown && expanded ? frame.primary()
            : new net.minecraft.client.gui.navigation.ScreenRectangle((w - Math.min(Math.round(260 * s), w - Math.round(24 * s))) / 2, h - Math.round(26 * s), Math.min(Math.round(260 * s), w - Math.round(24 * s)), Math.round(20 * s));
        if (p.finished()) {
            int action = p.room().actions().indexOf(new RoomAction(RoomAction.Type.RETURN_TO_LOBBY));
            if (action >= 0) addRenderableWidget(new MahjongButton(primary.left(), primary.top(), primary.width(), primary.height(),
                Component.translatable("action.mchjong.return_to_lobby"), ignored -> {
                    if (pending) return; pending = true; RoomLobbyControls.send(pos, p.room(), action); rebuild(); }).primary().textScale(s)).active = !pending;
        } else nextHandButton(primary, s);
    }
    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        var p = snapshot(); if (p == null) return;
        if (revision != p.revision()) rebuild();
        var c = canvas(); int mx = (int) c.localX(mouseX), my = (int) c.localY(mouseY);
        float s = TableCanvas.interfaceScale(immersive());
        c.begin(g);
        try {
            TableBoard board = null;
            informationBounds.clear();
            if (immersive()) {
                g.fill(0, 0, c.width(), c.height(), MahjongUi.INPUT);
                board = new TableBoard(p.board(), 20, c.width() - 20, 68, c.height() - 112, c.height(), true).table(pos);
                board.render(g, p.board(), p.preset(), -2, p.material(), p.back(), p.backPreset(), p.cloth(), null, 0, p.artwork(), false);
            }
            if (results == null || !immersive()) {
                TableHud.render(font, g, p.board(), p.room(), p.result().seats().stream().map(TableResultState.Seat::status).toList(),
                    c.width(), c.height(), immersive(), TableHud.exclusions(this, null, null, board),
                    p.preset(), p.material(), p.back(), p.backPreset(), mx, my, p.artwork(),
                    TablePointDisplay.active(pos), informationBounds);
            }
            if (results != null) new ResultFrame(c.width(), c.height(), s).paint(g);
            g.pose().pushPose(); g.pose().translate(0, 0, 600);
            TableExitControls.renderVote(g, font, p.room(), c.width(), c.height(), s);
            TableHud.text(font, g, progressText(), c.width() / 4, c.height() - Math.round(38 * s), c.width() / 2, MahjongUi.ACCENT, s);
            super.render(g, mx, my, partial);
            g.pose().popPose();
        } finally { c.end(g); }
    }
    private boolean overInformation(double x, double y) {
        return informationBounds.stream().anyMatch(r -> x >= r.left() && x < r.right() && y >= r.top() && y < r.bottom());
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (!canvas().contains(x, y)) return false;
        double lx = canvas().localX(x), ly = canvas().localY(y);
        if (super.mouseClicked(lx, ly, button)) return true;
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
