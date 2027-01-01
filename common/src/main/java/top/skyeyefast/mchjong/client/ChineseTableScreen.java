package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.network.TableActionPayload;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Seated world interaction and the fixed immersive canvas share server-issued Chinese mahjong decisions. */
public final class ChineseTableScreen extends Screen implements TableScreen {
    private final ChineseClientDefinition definition;
    private final BlockPos pos;
    private long shownRevision = -1, decision = -1, lastClickAt;
    private int selected = Tile.ABSENT, hovered = Tile.ABSENT, lastClicked = Tile.ABSENT;
    private int handDragTile = Tile.ABSENT;
    private long handDragDecision = -1;
    private double handDragStartX, handDragStartY, handDragX, handDragY;
    private boolean handDragMoved;
    private boolean pending;
    private final TableViewController presentation = new TableViewController();
    private float framePartial;
    private TableHand hand;
    private TableBoard board;
    private TableTurnClock turnClock;
    private final List<AbstractWidget> decisionControls = new ArrayList<>();
    private final List<ScreenRectangle> informationBounds = new ArrayList<>();
    private int actionTop, actionHeight;
    private final TableHandling.Drag handlingDrag = new TableHandling.Drag();
    private long handlingDecision = -1;
    private final TableDice dice = new TableDice(() -> {
        var current = controls();
        if (current == null) return;
        int index = actionTypes().indexOf("PICK_UP_DICE");
        if (index >= 0) send(current, index);
    });
    private final TableAutomation automation = new TableAutomation(this, this::automationOptions, this::rebuild);
    private final WaitHints hints = new WaitHints();
    private final top.skyeyefast.mchjong.engine.TenpaiHints tenpai = new top.skyeyefast.mchjong.engine.TenpaiHints();
    private final TableCalculatorButton calculator = new TableCalculatorButton(input -> CalculatorScreen.open(this, input,
        () -> { var current = controls(); return current == null ? null : importHand(game(current)); },
        () -> importPoints(controls())));

    private List<TableAutomation.Toggle> automationOptions() {
        var current = controls();
        if (current == null || current.ended()) return List.of();
        var options = new ArrayList<>(TableAutomation.common(pos, table().clientRoom(), current.decision()));
        options.add(new TableAutomation.Toggle("ui.mchjong.auto_sort", handOrder().autoSort(), true, this::toggleAutoSort));
        return List.copyOf(options);
    }
    public void receivedControlReply() { automation.receivedControlReply(); }

    ChineseTableScreen(ChineseClientDefinition definition, BlockPos pos, boolean immersive) {
        super(Component.translatable(definition.key() + ".mchjong.title"));
        this.definition = definition;
        this.pos = pos.immutable();
        presentation.immersive(immersive);
    }
    @Override public BlockPos tablePos() { return pos; }
    boolean belongsTo(ChineseClientDefinition definition) { return this.definition == definition; }
    static ChineseTableScreen active(Screen screen, ChineseClientDefinition definition) {
        return TableChildScreen.root(screen) instanceof ChineseTableScreen table && table.belongsTo(definition) ? table : null;
    }
    @Override public Component getNarrationMessage() {
        var message = super.getNarrationMessage();
        var current = controls();
        var room = current == null ? null : table().clientRoom();
        return room == null ? message : current.narration(message, room);
    }
    @Override public boolean immersive() { return presentation.immersive(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g) {}
    @Override public void removed() { cancelHandDrag(); presentation.clearInput(); }
    private TableCanvas canvas() { return presentation.canvas(width, height); }
    private int uiWidth() { return canvas().width(); }
    private int uiHeight() { return canvas().height(); }
    private float contentScale() { return TableCanvas.interfaceScale(immersive()); }
    private double canvasX(double x) { return canvas().localX(x); }
    private double canvasY(double y) { return canvas().localY(y); }
    private MahjongTableBlockEntity table() {
        return minecraft != null && minecraft.level != null
            && minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table ? table : null;
    }

    private boolean hasElectronicScorer() {
        var current = table();
        return current != null && current.hasElectronicScorer();
    }
    private ChineseClientDefinition.Snapshot state() { return definition.snapshot(table()); }
    private ChineseHandOrder handOrder() { return ChineseHandOrder.of(table()); }
    private ChineseTableModel orderedModel() {
        var snapshot = state();
        var current = controls();
        var room = table() == null ? null : table().clientRoom();
        if (snapshot == null || snapshot.model() == null) return null;
        return current == null || room == null ? snapshot.model()
            : handOrder().apply(snapshot.model(), room.tableId(), room.incarnation(), current.handNumber());
    }
    private void toggleAutoSort() {
        var snapshot = state();
        var current = controls();
        var room = table() == null ? null : table().clientRoom();
        if (snapshot == null || snapshot.model() == null || current == null || room == null) return;
        handOrder().toggleAutoSort(snapshot.model(), room.tableId(), room.incarnation(), current.handNumber());
        var model = orderedModel();
        var animation = TableAnimation.of(table());
        animation.reorder(model == null ? null : model.board(), model == null ? List.of() : animation.world(model), Util.getMillis());
        cancelHandDrag();
        rebuild();
    }
    private void cancelHandDrag() { handDragTile = Tile.ABSENT; handDragDecision = -1; handDragMoved = false; }
    private boolean canHandDrag(int tile) {
        var current = controls();
        var model = orderedModel();
        if (tile < 0 || current == null || model == null || model.board() == null || current.ended()) return false;
        int viewer = model.board().viewerSeat();
        return viewer >= 0 && model.board().seats().get(viewer).hand().contains(tile);
    }
    private double handTileCenterX(int tile) {
        if (hand != null) return hand.centerX(tile);
        var model = orderedModel();
        if (model == null) return -1;
        var animation = TableAnimation.of(table());
        long now = Util.getMillis();
        for (var piece : animation.scene(model)) if (ownHand(piece) && piece.tile() == tile) {
            var pose = animation.worldPose(piece, now);
            var point = projection().project(new net.minecraft.world.phys.Vec3(pose.position().x, pose.position().y + .035, pose.position().z), .01);
            return point == null ? -1 : point.x();
        }
        return -1;
    }
    private ChineseTableControls controls() {
        var state = state();
        return state == null ? null : state.controls();
    }
    private List<String> actionTypes() { return state().model().handling().actions(); }
    public void receivedView() { pending = false; rebuild(); }
    @Override protected void init() { rebuild(); }

    private void rebuild() {
        int automationFocus = automation.focusedIndex(getFocused());
        boolean hintFocus = getFocused() == hints, calculatorFocus = getFocused() == calculator;
        clearWidgets();
        turnClock = null;
        decisionControls.clear();
        var controls = controls();
        if (controls == null || table().clientRoom() == null) return;
        var room = table().clientRoom();
        var tableBoard = orderedModel().board();
        int viewerSeat = tableBoard.viewerSeat();
        if (shownRevision != controls.revision()) pending = false;
        shownRevision = controls.revision();
        if (decision != controls.decision()) {
            handlingDrag.clear(); cancelHandDrag();
            decision = controls.decision(); selected = hovered = lastClicked = Tile.ABSENT;
        }
        if (handDragTile >= 0 && !canHandDrag(handDragTile)) cancelHandDrag();
        hand = null;
        board = immersive() ? new TableBoard(tableBoard, 20, 1260, 68, 620, 800, true).table(pos) : null;
        if (immersive()) {
            var player = tableBoard.seats().get(viewerSeat);
            var tiles = new ArrayList<>(player.hand());
            if (handOrder().autoSort() && player.drawn() >= 0 && tiles.remove(Integer.valueOf(player.drawn()))) tiles.add(player.drawn());
            hand = new TableHand(tiles, player.drawn(), player.melds(), player.norths(), viewerSeat, tableBoard.players(),
                TableCanvas.WIDTH, TableHand.LIVE_IMMERSIVE_BOTTOM, TableHand.IMMERSIVE_TILE_WIDTH, true,
                definition.variant(), player.exposed(), automation.immersiveHandClearance(uiWidth()));
        }
        if (room.exitVote() != null) {
            presentation.releasePointHold();
            TableExitControls.voteButtons(pos, room, uiWidth(), uiHeight(), contentScale()).forEach(this::addRenderableWidget);
            return;
        }
        turnClock = addRenderableWidget(new TableTurnClock());
        TableToolbar.build(this, pos, room, uiWidth(), immersive(), false, this::toggleView)
            .forEach(this::addRenderableWidget);
        addRenderableWidget(dice);
        // As at Riichi mahjong tables, seated payments use the results screen's drawer button.
        if (immersive() && viewerSeat >= 0 && table().manualPayments())
            addRenderableWidget(TableToolbar.immersiveDrawer(pos, viewerSeat, handlingDrag::clear));
        automation.build(uiWidth(), immersive() ? uiHeight() - 32 : uiHeight() - 17, immersive()).forEach(this::addRenderableWidget);
        automation.restoreFocus(automationFocus);
        var choices = controls.buttons(immersive(), selected);
        var grid = TableActionLayout.of(choices.size(), uiWidth(), uiHeight(), hand == null ? -1 : hand.top(),
            immersive(), automation.available() && !immersive() ? automation.width(uiWidth()) + 8 : 0);
        actionTop = grid.top(); actionHeight = grid.spanHeight();
        int passIndex = actionTypes().indexOf("PASS");
        for (int slot = 0; slot < choices.size(); slot++) {
            var action = choices.get(slot);
            var button = new ActionButton(grid.x(slot), grid.y(slot), grid.width(), grid.height(),
                action, action.index() == passIndex, () -> send(controls, action.index()));
            button.active = !pending && !controls.paused(); addRenderableWidget(button);
            decisionControls.add(button);
        }
        addRenderableWidget(hints);
        addRenderableWidget(calculator);
        if (hintFocus && hints.isVisible()) setFocused(hints);
        if (calculatorFocus && calculator.isVisible()) setFocused(calculator);
    }

    /** The variant's own view of the game, which the hints and the calculator read. */
    private static Object game(ChineseTableControls controls) {
        return switch (controls) {
            case McrTableControls c -> c.view().game();
            case SichuanTableControls c -> c.view().game();
            case TaiwanTableControls c -> c.view().game();
            case HongKongTableControls c -> c.view().game();
            case ZungJungTableControls c -> c.view().game();
            default -> null;
        };
    }

    private static top.skyeyefast.mchjong.engine.CalculatorInput importHand(Object game) {
        return switch (game) {
            case top.skyeyefast.mchjong.engine.McrView view -> top.skyeyefast.mchjong.engine.CalculatorImports.fromHand(view);
            case top.skyeyefast.mchjong.engine.SichuanView view -> top.skyeyefast.mchjong.engine.CalculatorImports.fromHand(view);
            case top.skyeyefast.mchjong.engine.TaiwanView view -> top.skyeyefast.mchjong.engine.CalculatorImports.fromHand(view);
            case top.skyeyefast.mchjong.engine.HongKongView view -> top.skyeyefast.mchjong.engine.CalculatorImports.fromHand(view);
            case top.skyeyefast.mchjong.engine.ZungJungView view -> top.skyeyefast.mchjong.engine.CalculatorImports.fromHand(view);
            case null, default -> null;
        };
    }

    /** Every seat's points in wind order; Taiwanese match totals come from the session view, not the game view. */
    private static List<Long> importPoints(ChineseTableControls controls) {
        return switch (controls) {
            case McrTableControls c -> top.skyeyefast.mchjong.engine.CalculatorImports.points(c.view().game());
            case SichuanTableControls c -> top.skyeyefast.mchjong.engine.CalculatorImports.points(c.view().game());
            case TaiwanTableControls c -> top.skyeyefast.mchjong.engine.CalculatorImports.points(c.view());
            case HongKongTableControls c -> top.skyeyefast.mchjong.engine.CalculatorImports.points(c.view().game());
            case ZungJungTableControls c -> top.skyeyefast.mchjong.engine.CalculatorImports.points(c.view().game());
            case null, default -> null;
        };
    }

    private java.util.List<top.skyeyefast.mchjong.engine.TenpaiHints.Wait> waits(ChineseTableControls controls) {
        return switch (controls) {
            case McrTableControls c -> tenpai.waits(c.view().game());
            case SichuanTableControls c -> tenpai.waits(c.view().game());
            case TaiwanTableControls c -> tenpai.waits(c.view().game());
            case HongKongTableControls c -> tenpai.waits(c.view().game());
            case ZungJungTableControls c -> tenpai.waits(c.view().game());
            default -> java.util.List.of();
        };
    }

    /** Places the wait display above the viewer's hand, clear of the controls beside it, as at Riichi mahjong tables. */
    private void updateHints(ChineseTableControls controls) {
        var room = table().clientRoom();
        float s = contentScale();
        int layoutWidth = uiWidth(), layoutHeight = uiHeight();
        int buttonTop = immersive() ? layoutHeight - Math.round(16 * s) : actionTop - Math.round(22 * s);
        // The calculator takes the outer end of the hint row; the wait display's button stands to its left.
        calculator.update(room, controls.ended() ? null : game(controls), ChineseTableScreen::importHand,
            layoutWidth - Math.round(10 * s), buttonTop + Math.round(16 * s), s);
        if (room == null || !room.convenienceHints() || room.exitVote() != null || pending || controls.ended()) {
            hints.clear();
            return;
        }
        var handBounds = privateHandBounds();
        int hintBottom = handBounds == null ? layoutHeight - 52 : handBounds.top();
        int hintCenter = hand != null ? hand.centerX() : handBounds != null ? handBounds.left() + handBounds.width() / 2 : layoutWidth / 2;
        int halfWidth = Math.min(hintCenter - 8, layoutWidth - 8 - hintCenter);
        for (var child : children()) if (child instanceof AbstractWidget widget && widget != hints && widget != dice
            && widget.isVisible() && widget.getY() < hintBottom && widget.getBottom() > hintBottom - Math.round(57 * s)) {
            if (widget.getX() > hintCenter) halfWidth = Math.min(halfWidth, widget.getX() - hintCenter - 4);
            else if (widget.getRight() < hintCenter) halfWidth = Math.min(halfWidth, hintCenter - widget.getRight() - 4);
        }
        hints.update(waits(controls), layoutWidth, buttonTop, hintCenter - halfWidth, hintCenter + halfWidth, hintBottom, 38, s);
        if (calculator.isVisible()) hints.setX(calculator.getX() - Math.round(4 * s) - hints.getWidth());
    }
    private void send(ChineseTableControls snapshot, int index) {
        var current = controls();
        if (pending || current == null || snapshot == null || current.paused() || minecraft.getConnection() == null
            || !snapshot.tableId().equals(current.tableId()) || !snapshot.incarnation().equals(current.incarnation())
            || snapshot.decision() != current.decision() || index < 0 || index >= actionTypes().size()
            || table().clientRoom().exitVote() != null) return;
        pending = true;
        minecraft.getConnection().send(PayloadPackets.serverbound(new TableActionPayload(pos, current.tableId(),
            current.incarnation(), current.decision(), index)));
        rebuild();
    }
    private void choose(int tile) {
        var current = controls();
        if (pending || current == null) return;
        current.chooseTile(tile, index -> discard(tile, index), this::select);
    }
    private void discard(int tile, int index) {
        if (index < 0) return;
        long now = Util.getMillis();
        if (TableSettings.get().discardMode == TableSettings.DiscardMode.SINGLE_CLICK
            || lastClicked == tile && now - lastClickAt <= 450) send(controls(), index);
        else {
            lastClicked = tile;
            lastClickAt = now;
            select(tile);
        }
    }
    private void select(int tile) {
        selected = tile;
        rebuild();
        setFocused(null);
    }
    private Component tileLabel(int tile) {
        var deck = state().deck();
        return deck.tile(tile).label(TableSettings.get().tileLabels == TableSettings.TileLabels.MPSZ, deck.preset());
    }
    public boolean selected(ChineseTableScene.Piece piece) { return !immersive() && ownHand(piece) && piece.tile() == selected; }
    private boolean ownHand(ChineseTableScene.Piece piece) {
        var state = state();
        return state != null && state.model() != null && piece.area() == ChineseTableScene.Area.HAND
            && piece.seat() == state.model().board().viewerSeat();
    }
    public int highlight(ChineseTableScene.Piece piece) {
        if (!immersive() && controls() != null && TableSettings.get().highlightTiles) {
            if (handlingDrag.active()) return handlingOffset(piece).lengthSqr() > 0 ? MahjongUi.POSITIVE : 0;
            if (TableHandling.context(state().model()).source(piece)) return MahjongUi.ACCENT;
        }
        if (immersive()) return 0;
        if (piece.area() != ChineseTableScene.Area.HAND)
            return !piece.back() && TableSettings.get().matches(piece.tile(), hovered) ? MahjongUi.POSITIVE : 0;
        if (!TableSettings.get().highlightTiles || !ownHand(piece)) return 0;
        int focus = hovered;
        return piece.tile() == selected ? MahjongUi.ACCENT : piece.tile() == focus ? MahjongUi.POSITIVE : 0;
    }
    private boolean overWidget(double x, double y) {
        return children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .anyMatch(widget -> widget.isVisible()
                && x >= widget.getX() && x < widget.getRight() && y >= widget.getY() && y < widget.getBottom());
    }
    private boolean overInformation(double x, double y) {
        return informationBounds.stream().anyMatch(r -> x >= r.left() && x < r.right() && y >= r.top() && y < r.bottom());
    }
    private SeatedTableProjection projection() { return SeatedTableProjection.capture(pos, width, height, framePartial); }
    public net.minecraft.world.phys.Vec3 handlingOffset(ChineseTableScene.Piece piece) {
        return handlingDrag.offset(piece);
    }
    private net.minecraft.world.phys.Vec3 tablePoint(double x, double y) {
        var pointer = projection().pointer(x, y);
        double distance = (top.skyeyefast.mchjong.world.TableGeometry.FELT_Y + .05 - pointer.origin().y) / pointer.ray().y;
        return distance > 0 && Double.isFinite(distance) ? pointer.origin().add(pointer.ray().scale(distance)) : null;
    }
    private boolean beginHandling(double x, double y) {
        if (immersive() || pending || controls() == null || controls().paused() || overWidget(x, y)) return false;
        var context = TableHandling.context(state().model());
        if (context.action() < 0) return false;
        var pointer = projection().pointer(x, y);
        double nearest = Double.POSITIVE_INFINITY;
        ChineseTableScene.Piece picked = null;
        var animation = TableAnimation.of(table());
        var scene = animation.scene(state().model());
        for (var piece : scene) {
            double distance = TilePicking.distanceSquared(piece, animation, Util.getMillis(), pointer.origin(), pointer.ray(), false);
            if (distance < nearest) { nearest = distance; picked = piece; }
        }
        if (picked == null) return false;
        var hit = picked;
        // A lone lower tile can hide behind the next full stack, so that neighbouring stack also starts the drag.
        if (!context.source(hit) && (hit.area() != ChineseTableScene.Area.WALL
            || scene.stream().noneMatch(piece -> context.source(piece)
                && piece.position().distanceToSqr(hit.position()) < .03))) return false;
        handlingDecision = controls().decision();
        handlingDrag.begin(context, tablePoint(x, y));
        setFocused(null);
        return true;
    }
    private int pick(double x, double y) {
        if (controls() == null || table().clientRoom().exitVote() != null || overWidget(x, y)) return Tile.ABSENT;
        if (hand != null) return hand.pick(x, y, selected);
        if (immersive()) return Tile.ABSENT;
        var pointer = projection().pointer(x, y);
        double closest = Double.POSITIVE_INFINITY; int tile = Tile.ABSENT;
        var animation = TableAnimation.of(table());
        for (var piece : animation.scene(orderedModel())) if (ownHand(piece)) {
            double distance = TilePicking.distanceSquared(piece, animation, Util.getMillis(), pointer.origin(), pointer.ray(), selected(piece));
            if (distance < closest) { closest = distance; tile = piece.tile(); }
        }
        return tile;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        framePartial = partialTick;
        var controls = controls();
        if (controls == null || state().deck() == null) return;
        if (controls.revision() != shownRevision) rebuild();
        if (turnClock != null) {
            var clock = controls.clock().after(table().clientViewAgeMillis());
            float s = contentScale(); int bottom = clockBottom();
            int clockLane = clock.active() ? 28 : 0;
            if (!immersive()) bottom = Math.max(bottom, RiichiHud.seatedContentTop() + actionHeight + clockLane);
            // Immersive, the actions sit on the hand and the clock stands above them; seated, the clock lane is below.
            int nextTop = immersive() ? bottom + 12 - Math.round(4 * s) - actionHeight : bottom - clockLane - actionHeight;
            for (var widget : decisionControls) widget.setY(widget.getY() + nextTop - actionTop);
            actionTop = nextTop;
            if (immersive()) {
                int gap = Math.round(4 * s);
                int actionsLeft = decisionControls.stream().mapToInt(AbstractWidget::getX).min().orElse(uiWidth() - Math.round(12 * s));
                int left = Math.max(TableActionLayout.immersiveLeft(), automation.immersiveRight());
                turnClock.updateImmersive(clock, actionsLeft, actionTop, bottom + 12 - gap, s, left);
            } else {
                turnClock.update(clock, uiWidth() - Math.round(16 * s), bottom, s);
            }
        }
        var transform = canvas();
        int mx = (int) Math.floor(transform.localX(mouseX)), my = (int) Math.floor(transform.localY(mouseY));
        transform.begin(g);
        try {
            dice.update(state().model(), hasElectronicScorer(),
                point -> immersive() ? null : projection().project(point, .01), !immersive(), pending);
            if (!immersive() && handlingDrag.active()) TableHandling.renderTarget(g,
                projection().project(TableHandling.context(state().model()).destination(), .01), width, mx, my);
            if (immersive()) {
                g.fill(0, 0, TableCanvas.WIDTH, TableCanvas.HEIGHT, MahjongUi.INPUT);
                var deck = state().deck(); var animation = TableAnimation.of(table()); long now = Util.getMillis();
                board.hovered(hovered).render(g, state().model().board(), deck.preset(), animation.riverSuppressed(now), deck.material(), deck.back(), deck.backPreset(),
                    state().cloth(), animation, now, tile -> TileMesh.artwork(deck.tile(tile)), hand != null);
            }
            hovered = handDragTile >= 0 && handDragMoved ? Tile.ABSENT
                : transform.contains(mouseX, mouseY) ? pick(mx, my) : Tile.ABSENT;
            float s = contentScale();
            informationBounds.clear();
            if (hand != null) {
                var deck = state().deck();
                int focus = hovered;
                int suppressed = handDragTile >= 0 && handDragMoved ? handDragTile : TableAnimation.of(table()).handSuppressed(Util.getMillis());
                hand.render(g, selected, focus, tile -> tile == selected ? MahjongUi.ACCENT : 0, suppressed,
                    deck.preset(), deck.material(), deck.back(), deck.backPreset(), TableAnimation.of(table()), board.drawSource(), Util.getMillis(), tile -> TileMesh.artwork(deck.tile(tile)));
            }
            if (board != null) {
                var deck = state().deck();
                TableAnimation.of(table()).render(g, board, hand, TableHand.LIVE_IMMERSIVE_BOTTOM, Util.getMillis(),
                    deck.preset(), deck.material(), deck.back(), deck.backPreset(), tile -> TileMesh.artwork(deck.tile(tile)));
            }
            updateHints(controls);
            if (table().clientRoom().exitVote() == null || immersive()) {
                var occupied = TableHud.exclusions(this, privateHandBounds(), hints.popupBounds(), board);
                renderSeats(g, controls, mx, my, occupied);
                controls.renderStatus(g, font, uiWidth(), uiHeight(), immersive(), occupied, table().clientRoom(), this::tileLabel);
            }
            g.nextStratum();
            g.pose().pushMatrix();
            TableExitControls.renderVote(g, font, table().clientRoom(), uiWidth(), uiHeight(), s);
            MahjongUi.withMouse(g, mx, my, () -> super.extractRenderState(g));
            transform.fixWidgetTooltip(g, this, mouseX, mouseY, mx, my, 1);
            if (!immersive() && table().clientRoom().exitVote() == null && (turnClock == null || !turnClock.isVisible())
                && state().model().handling().state() != null && TableHandling.context(state().model()).action() >= 0) {
                var help = Component.translatable(TableHandling.context(state().model()).help());
                g.pose().pushMatrix(); g.pose().scale(s, s);
                MahjongUi.text(g, font, help, 8, (int) (uiHeight() / s) - 11,
                    (int) (uiWidth() / s) - 16, MahjongUi.MUTED, false);
                g.pose().popMatrix();
            }
            if (hovered >= 0 && table().clientRoom().exitVote() == null) g.setTooltipForNextFrame(font, tileLabel(hovered), mouseX, mouseY);
            if (handDragTile >= 0 && handDragMoved) {
                var deck = state().deck();
                var dimensions = orderedModel().dimensions();
                int tileWidth = hand != null ? hand.tileWidth() : Math.max(20, Math.round(28 * s));
                int tileHeight = Math.round(tileWidth * dimensions.ratio());
                TileGui.tileArtwork(g, handDragTile, (int) handDragX - tileWidth / 2, (int) handDragY - tileHeight / 2,
                    tileWidth, false, false, false, false, Math.max(2, Math.round(tileWidth / 12f)),
                    deck.preset(), deck.material(), deck.back(), deck.backPreset(), tile -> TileMesh.artwork(deck.tile(tile)), dimensions);
            }
            hints.renderPopup(g, font, state().deck().preset());
            dice.renderTooltip(g, mx, my);
            g.pose().popMatrix();
        } finally { transform.end(g); }
    }
    private void renderSeats(GuiGraphicsExtractor g, ChineseTableControls controls, int mouseX, int mouseY, List<ScreenRectangle> occupied) {
        var deck = state().deck();
        TableHud.render(font, g, state().model().board(), table().clientRoom(), controls.seatLabels(),
            uiWidth(), uiHeight(), immersive(), occupied,
            deck.preset(), deck.material(), deck.back(), deck.backPreset(), mouseX, mouseY,
            tile -> TileMesh.artwork(deck.tile(tile)), TablePointDisplay.active(pos), informationBounds);
    }
    private record ProjectedBounds(double left, double right, double top, double bottom) {}

    private ProjectedBounds ownHandProjectedBounds() {
        var projection = projection();
        var animation = TableAnimation.of(table());
        long now = Util.getMillis();
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        for (var piece : animation.scene(orderedModel())) if (ownHand(piece)) {
            var pose = animation.worldPose(piece, now);
            var transform = new org.joml.Matrix4f().translation((float) pose.position().x,
                (float) pose.position().y, (float) pose.position().z)
                .rotateY((float) Math.toRadians(pose.yaw())).rotateX((float) Math.toRadians(pose.pitch()));
            for (int x = -1; x <= 1; x += 2) for (int y = -1; y <= 1; y += 2) for (int z = -1; z <= 1; z += 2) {
                var corner = transform.transformPosition(new org.joml.Vector3f(x * piece.dimensions().width() / 2,
                    y * piece.dimensions().height() / 2, z * piece.dimensions().depth() / 2));
                var point = projection.project(new net.minecraft.world.phys.Vec3(corner.x, corner.y + .035, corner.z), .01);
                if (point != null) {
                    left = Math.min(left, point.x()); right = Math.max(right, point.x());
                    top = Math.min(top, point.y()); bottom = Math.max(bottom, point.y());
                }
            }
        }
        return new ProjectedBounds(left, right, top, bottom);
    }

    private int clockBottom() {
        if (hand != null) return hand.top() - 12;
        var bounds = ownHandProjectedBounds();
        if (!Double.isFinite(bounds.top()) || bounds.top() >= height || bounds.bottom() <= 0
            || bounds.top() < 196 && bounds.bottom() + 90 <= height - 24)
            return height - 24;
        return Math.max(190, Math.min(height - 24, (int) bounds.top() - 6));
    }

    private net.minecraft.client.gui.navigation.ScreenRectangle privateHandBounds() {
        if (hand != null) return new net.minecraft.client.gui.navigation.ScreenRectangle(0, hand.top(), uiWidth(), uiHeight() - hand.top());
        var bounds = ownHandProjectedBounds();
        if (!Double.isFinite(bounds.top()) || bounds.top() >= height || bounds.bottom() <= 0
            || bounds.left() >= width || bounds.right() <= 0) return null;
        int x = (int) Math.max(0, bounds.left()), y = (int) Math.max(0, bounds.top());
        return new net.minecraft.client.gui.navigation.ScreenRectangle(x, y,
            (int) Math.min(width, Math.ceil(bounds.right())) - x, (int) Math.min(height, Math.ceil(bounds.bottom())) - y);
    }
    private void toggleView() { handlingDrag.clear(); cancelHandDrag(); presentation.toggle(); rebuild(); }
    @Override public void resetView() { presentation.reset(); }
    @Override public void tick() { presentation.tick(); }
    private void cancelSelection() { selected = lastClicked = Tile.ABSENT; rebuild(); }
    private boolean handleMouseShortcut(MouseButtonEvent event) {
        if (getFocused() instanceof net.minecraft.client.gui.components.EditBox) return false;
        if (table() != null && table().clientRoom() != null && table().clientRoom().exitVote() != null) return false;
        if (TableKeyMappings.matchesMouse(TableKeyMappings.TOGGLE_VIEW, event)) {
            toggleView();
            return true;
        }
        var current = controls();
        if (current != null && !pending && !current.paused() && TableKeyMappings.matchesMouse(TableKeyMappings.PASS, event)) {
            int pass = actionTypes().indexOf("PASS");
            if (pass >= 0) {
                send(current, pass);
                return true;
            }
        }
        String automationKey = TableKeyMappings.automationMouseKey(event);
        return automationKey != null && automation.trigger(automationKey);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x(), y = event.y(); int button = event.button();
        if (!canvas().contains(x, y)) return handleMouseShortcut(event);
        x = canvasX(x); y = canvasY(y);
        if (super.mouseClicked(new MouseButtonEvent(x, y, event.buttonInfo()), doubleClick)) return true;
        if (handleMouseShortcut(event)) return true;
        if (button == 1) {
            if (presentation.cameraEnabled()) presentation.startDrag();
            else cancelSelection();
            return true;
        }
        if (button == 0) {
            if (beginHandling(x, y)) return true;
            int tile = pick(x, y);
            if (tile >= 0) {
                if (canHandDrag(tile)) {
                    handDragTile = tile;
                    handDragDecision = controls().decision();
                    handDragStartX = handDragX = x;
                    handDragStartY = handDragY = y;
                    handDragMoved = false;
                } else choose(tile);
                return true;
            }
            if (!overInformation(x, y) && controls() != null && table() != null
                && table().clientRoom() != null && table().clientRoom().exitVote() == null) {
                presentation.holdPoints(pos);
                return true;
            }
        }
        return false;
    }
    @Override public boolean mouseReleased(MouseButtonEvent event) {
        double x = event.x(), y = event.y(); int button = event.button();
        if (button == 0) presentation.releasePointHold();
        if (button == 0 && handlingDrag.active()) {
            double localX = canvasX(x), localY = canvasY(y);
            int action = handlingDrag.release(overWidget(localX, localY) ? null : tablePoint(localX, localY));
            if (controls() != null && controls().decision() == handlingDecision && action >= 0) send(controls(), action);
            return true;
        }
        if (button == 0 && handDragTile >= 0) {
            double localX = canvasX(x), localY = canvasY(y);
            int tile = handDragTile;
            long snapshotDecision = handDragDecision;
            boolean moved = handDragMoved || Math.hypot(localX - handDragStartX, localY - handDragStartY) > 4;
            double startY = handDragStartY;
            cancelHandDrag();
            var current = controls();
            if (!moved) {
                choose(tile);
                return true;
            }
            if (current != null && current.decision() == snapshotDecision && table().clientRoom().exitVote() == null) {
                if (localY <= startY - (immersive() ? 96 : 48)) {
                    int action = current.tileAction(tile);
                    if (action >= 0 && !current.paused() && !pending) send(current, action);
                    return true;
                }
                if (!handOrder().autoSort()) {
                    int target = pick(localX, localY);
                    if (target >= 0 && target != tile) {
                        double centerX = handTileCenterX(target);
                        boolean after = centerX >= 0 && localX > centerX;
                        if (handOrder().move(tile, target, after)) {
                            var model = orderedModel();
                            var animation = TableAnimation.of(table());
                            animation.reorder(model.board(), animation.world(model), Util.getMillis());
                            rebuild();
                        }
                    }
                }
            }
            return true;
        }
        if (presentation.releaseDrag(button, this::cancelSelection)) return true;
        return super.mouseReleased(new MouseButtonEvent(canvasX(x), canvasY(y), event.buttonInfo()));
    }
    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        double x = event.x(), y = event.y(); int button = event.button();
        if (button == 0 && handlingDrag.active()) { handlingDrag.move(tablePoint(canvasX(x), canvasY(y))); return true; }
        if (button == 0 && handDragTile >= 0) {
            double localX = canvasX(x), localY = canvasY(y);
            handDragX = localX;
            handDragY = localY;
            handDragMoved |= Math.hypot(localX - handDragStartX, localY - handDragStartY) > 4;
            return true;
        }
        if (presentation.drag(button, dx, dy, MahjongUi.shiftDown())) return true;
        double scale = canvas().scale();
        return super.mouseDragged(new MouseButtonEvent(canvasX(x), canvasY(y), event.buttonInfo()), dx / scale, dy / scale);
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!canvas().contains(x, y)) return false;
        x = canvasX(x); y = canvasY(y);
        if (!overWidget(x, y) && presentation.scroll(vertical, MahjongUi.shiftDown())) return true;
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE && handlingDrag.active()) { handlingDrag.clear(); return true; }
        if (key == InputConstants.KEY_ESCAPE && handDragTile >= 0) { cancelHandDrag(); return true; }
        if (key == InputConstants.KEY_ESCAPE && selected >= 0) { cancelSelection(); return true; }
        if (getFocused() instanceof net.minecraft.client.gui.components.EditBox) return super.keyPressed(event);
        var current = controls();
        if (table() != null && table().clientRoom() != null && table().clientRoom().exitVote() != null)
            return super.keyPressed(event);
        if (TableKeyMappings.matches(TableKeyMappings.TOGGLE_VIEW, event)) {
            toggleView();
            return true;
        }
        if (current != null && !pending && !current.paused() && TableKeyMappings.matches(TableKeyMappings.PASS, event)) {
            int pass = actionTypes().indexOf("PASS");
            if (pass >= 0) {
                send(current, pass);
                return true;
            }
        }
        String automationKey = TableKeyMappings.automationKey(event);
        if (automationKey != null && automation.trigger(automationKey)) return true;
        var model = orderedModel();
        if (current != null && !current.ended() && model != null && model.board() != null
            && (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT)) {
            int viewer = model.board().viewerSeat();
            if (viewer >= 0 && viewer < model.board().seats().size()) {
                var handTiles = model.board().seats().get(viewer).hand();
                if (!handTiles.isEmpty() && handTiles.stream().noneMatch(t -> t < 0)) {
                    select(TableKeyMappings.cycleSelection(handTiles, selected, key == InputConstants.KEY_RIGHT ? 1 : -1));
                    return true;
                }
            }
        }
        if (current != null && !pending && !current.paused() && !current.ended() && getFocused() == null && selected >= 0
            && (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER)) {
            int tile = selected;
            current.chooseTile(tile, index -> {
                if (index >= 0) send(current, index);
            }, this::select);
            return true;
        }
        return super.keyPressed(event);
    }
    private final class ActionButton extends MahjongButton {
        private final ChineseTableControls.Button action;
        private final boolean passAction;
        /** The label with its tiles, offered while the caption or the tile icons are not fully shown. */
        private final net.minecraft.client.gui.components.Tooltip details;
        private final net.minecraft.client.gui.components.Tooltip shortcutTooltip;
        ActionButton(int x, int y, int w, int h, ChineseTableControls.Button action, boolean passAction, Runnable press) {
            super(x, y, w, h, action.label(), ignored -> press.run());
            this.action = action;
            this.passAction = passAction;
            if (action.primary()) primary();
            var label = passAction ? TableKeyMappings.withShortcut(getMessage(), TableKeyMappings.PASS) : getMessage().copy();
            for (int tile : action.tiles()) label = label.copy().append("\n").append(tileLabel(tile));
            details = net.minecraft.client.gui.components.Tooltip.create(label);
            shortcutTooltip = passAction && TableKeyMappings.keyHint(TableKeyMappings.PASS) != null
                ? net.minecraft.client.gui.components.Tooltip.create(TableKeyMappings.withShortcut(getMessage(), TableKeyMappings.PASS))
                : null;
        }
        @Override protected void extractContents(GuiGraphicsExtractor g) {
            renderSurface(g);
            float scale = contentScale();
            int icons = TableSettings.get().actionTiles ? action.tiles().size() * 10 : 0;
            int faceCenterY = MahjongUi.faceCenter(getY(), height, lifted()) + 4;
            int textWidth = (int) (width / scale) - icons - 8;
            g.pose().pushMatrix();
            // The caption is centered on the exact middle of the space left of the tile icons, as ordinary buttons center theirs.
            g.pose().translate(getX() + (width - icons * scale) / 2f, faceCenterY);
            g.pose().scale(scale, scale);
            MahjongUi.text(g, font, getMessage(), -textWidth / 2, -4, textWidth, style().caption(), true);
            setTooltip(font.width(getMessage()) <= textWidth && (icons > 0 || action.tiles().isEmpty())
                ? (passAction ? shortcutTooltip : null) : details);
            var deck = state().deck();
            int iconWidth = 9;
            int iconHeight = Math.round(iconWidth * TileDimensions.LARGE.ratio());
            g.pose().translate(0, -iconHeight / 2f);
            for (int i = 0; icons > 0 && i < action.tiles().size(); i++) TileGui.tileArtwork(g, action.tiles().get(i), textWidth / 2 + i * 10, 0, iconWidth,
                false, false, false, false, 0, deck.preset(), deck.material(), deck.back(), deck.backPreset(), tile -> TileMesh.artwork(deck.tile(tile)));
            g.pose().popMatrix();
        }
    }
}
