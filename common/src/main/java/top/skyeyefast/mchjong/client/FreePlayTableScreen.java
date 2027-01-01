package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import top.skyeyefast.mchjong.client.ChineseTableScene.Area;
import top.skyeyefast.mchjong.client.ChineseTableScene.Piece;
import top.skyeyefast.mchjong.engine.CalculatorImports;
import top.skyeyefast.mchjong.engine.FreePlayAction;
import top.skyeyefast.mchjong.engine.FreePlayProfile;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.FreePlayView;
import top.skyeyefast.mchjong.engine.FreePlayWallLayout;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.item.DeckAdmission;
import top.skyeyefast.mchjong.network.FreePlayActionPayload;
import top.skyeyefast.mchjong.network.FreePlayTablePayloads;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.text.CountedText;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Seated and immersive table screen for free play, sending physical actions and proposals to the server. */
public final class FreePlayTableScreen extends Screen implements TableScreen {
    private record ButtonSpec(Component label, List<Integer> tiles, boolean primary, boolean active, boolean selected,
                              Runnable action) {}

    private record PickHit(Piece piece, Component tooltip) {}

    private final BlockPos pos;
    private final TableViewController presentation = new TableViewController();
    private long shownRevision = -1;
    private boolean pending;
    private boolean flipMode;
    private final Set<Integer> selectedIndices = new LinkedHashSet<>();
    private int cursorIndex = -1;
    private int lastClickedIndex = -1;
    private long lastClickAt;
    private int handDragIndex = -1;
    private int handDragTile = Tile.ABSENT;
    private long handDragSequence = -1;
    private double handDragStartX, handDragStartY, handDragX, handDragY;
    private boolean handDragMoved;
    private float framePartial;
    private double tooltipMouseX, tooltipMouseY;
    private TableHand hand;
    private TableBoard board;
    private PickHit hoveredHit;
    private int hoveredImmersiveTile = Tile.ABSENT;
    private int hoveredImmersiveMeld = -1;
    private final List<ScreenRectangle> informationBounds = new ArrayList<>();
    private final List<AbstractWidget> decisionControls = new ArrayList<>();
    private int actionTop;

    private final TableDice dice = new TableDice(() -> sendAction(FreePlayAction.Type.PICK_UP_DICE));
    private final TableAutomation automation = new TableAutomation(this, this::automationOptions, this::rebuild);
    private final TableCalculatorButton calculator = new TableCalculatorButton(input -> {
        var view = currentTableView();
        if (view == null) return;
        java.util.function.Supplier<top.skyeyefast.mchjong.engine.CalculatorInput> currentSupplier = () -> {
            var live = currentTableView();
            return live == null ? null : FreePlayCalculator.importHand(live);
        };
        java.util.function.Supplier<List<Long>> pointsSupplier = () -> {
            var live = currentTableView();
            return live == null ? null : CalculatorImports.points(live);
        };
        if (input != null) {
            CalculatorScreen.open(this, input, currentSupplier, pointsSupplier);
        } else {
            CalculatorScreen.open(this, FreePlayCalculator.context(view), currentSupplier, pointsSupplier);
        }
    });

    FreePlayTableScreen(BlockPos pos, boolean immersive) {
        super(Component.translatable("variant.mchjong.free_play"));
        this.pos = pos.immutable();
        presentation.immersive(immersive);
    }

    static FreePlayTableScreen active(Screen screen) {
        return TableChildScreen.root(screen) instanceof FreePlayTableScreen table ? table : null;
    }

    @Override public BlockPos tablePos() { return pos; }
    @Override public boolean immersive() { return presentation.immersive(); }
    @Override public void resetView() { presentation.reset(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics graphics) {}
    @Override public void removed() { cancelHandDrag(); presentation.clearInput(); }
    @Override public void tick() { presentation.tick(); }

    void receivedView() {
        pending = false;
        rebuild();
    }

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

    private FreePlayClientDefinition.Snapshot snapshot() {
        return FreePlayClientDefinition.snapshotOf(table());
    }

    private FreePlaySession.View sessionView() {
        var snap = snapshot();
        return snap == null ? null : snap.view();
    }

    private FreePlayView currentTableView() {
        var view = sessionView();
        return view == null ? null : view.table();
    }

    private FreePlayHandOrder handOrder() { return FreePlayHandOrder.of(table()); }

    private List<FreePlayView.HandTile> orderedHand(FreePlaySession.View view) {
        return handOrder().ordered(view.table(), view.tableId(), view.incarnation());
    }

    private List<Piece> scenePieces(FreePlaySession.View view, FreePlayProfile profile) {
        var currentTable = table();
        return currentTable == null ? List.of() : FreePlayTableScene.pieces(currentTable, view, profile);
    }

    private List<TableAutomation.Toggle> automationOptions() {
        var view = sessionView();
        if (view == null || view.table().viewerSeat() < 0) return List.of();
        return List.of(new TableAutomation.Toggle("ui.mchjong.auto_sort", handOrder().autoSort(), true, this::toggleAutoSort));
    }

    private void toggleAutoSort() {
        var view = sessionView();
        var snap = snapshot();
        if (view == null || snap == null || snap.profile() == null) return;
        handOrder().toggleAutoSort(view.table(), view.tableId(), view.incarnation());
        animateReorder(view, snap.profile());
        cancelHandDrag();
        rebuild();
    }

    private void animateReorder(FreePlaySession.View view, FreePlayProfile profile) {
        var currentTable = table();
        if (currentTable == null) return;
        var pieces = scenePieces(view, profile);
        var boardState = FreePlayTableScene.boardState(view.table(), profile, handOrder(), view.tableId(), view.incarnation());
        TableAnimation.of(currentTable).reorder(boardState, TableAnimation.world(pieces), Util.getMillis());
    }

    private void cancelHandDrag() {
        handDragIndex = -1;
        handDragTile = Tile.ABSENT;
        handDragSequence = -1;
        handDragMoved = false;
    }

    @Override protected void init() { rebuild(); }

    private void reconcileSelection(FreePlaySession.View view) {
        var tableView = view.table();
        int viewer = tableView.viewerSeat();
        if (viewer < 0 || tableView.dealWaitTicks() > 0) {
            selectedIndices.clear();
            cursorIndex = -1;
            flipMode = false;
            return;
        }
        var validIndices = new LinkedHashSet<Integer>();
        for (var tile : tableView.seats().get(viewer).hand()) validIndices.add(tile.index());
        selectedIndices.retainAll(validIndices);
        if (!validIndices.contains(cursorIndex)) cursorIndex = -1;
        if (FreePlayTableScene.wallRemaining(tableView) == 0) flipMode = false;
    }

    private void rebuild() {
        int automationFocus = automation.focusedIndex(getFocused());
        boolean calculatorFocus = getFocused() == calculator;
        clearWidgets();
        decisionControls.clear();
        var snap = snapshot();
        var currentTable = table();
        if (snap == null || snap.view() == null || snap.profile() == null || currentTable == null
            || currentTable.clientRoom() == null) return;

        var sessionView = snap.view();
        var tableView = sessionView.table();
        var profile = snap.profile();
        var room = currentTable.clientRoom();
        int viewerSeat = tableView.viewerSeat();

        if (shownRevision != sessionView.revision()) pending = false;
        shownRevision = sessionView.revision();
        reconcileSelection(sessionView);
        if (handDragIndex >= 0 && findHandTile(sessionView, handDragIndex) == null) cancelHandDrag();

        var boardState = FreePlayTableScene.boardState(tableView, profile, handOrder(),
            sessionView.tableId(), sessionView.incarnation());
        board = immersive() ? new TableBoard(boardState, 20, 1260, 68, 620, 800, true).table(pos) : null;
        hand = null;
        if (immersive() && viewerSeat >= 0) {
            var player = boardState.seats().get(viewerSeat);
            var ordered = orderedHand(sessionView).stream().map(FreePlayView.HandTile::tile).toList();
            hand = new TableHand(ordered, Tile.ABSENT, player.meldLayouts(viewerSeat, viewerSeat, tableView.seatCount()), player.norths(), viewerSeat,
                TableCanvas.WIDTH, TableHand.LIVE_IMMERSIVE_BOTTOM, TableHand.IMMERSIVE_TILE_WIDTH, true,
                FreePlayTableScene.dimensions(profile), tableView.handSize(),
                ClientVariantDefinitions.get(profile.variant()).usesChinesePublicArea(),
                automation.immersiveHandClearance(uiWidth()));
        }

        if (room.exitVote() != null) {
            presentation.releasePointHold();
            TableExitControls.voteButtons(pos, room, uiWidth(), uiHeight(), contentScale()).forEach(this::addRenderableWidget);
            return;
        }

        TableToolbar.build(this, pos, room, uiWidth(), immersive(), false, this::toggleView)
            .forEach(this::addRenderableWidget);
        addRenderableWidget(dice);

        float scale = contentScale();
        var settings = TableSettings.get();
        int drawerBottom = 0;
        if (viewerSeat >= 0) {
            int seatedTop = settings.show(TableSettings.Information.SEAT_CARDS) ? RiichiHud.SEATED_CARD_BOTTOM + 4
                : RiichiHud.seatedContentTop();
            var drawerButton = immersive()
                ? TableToolbar.immersiveDrawer(pos, viewerSeat, this::cancelHandDrag)
                : TableToolbar.drawer(pos, viewerSeat, 8, seatedTop, scale, this::cancelHandDrag);
            addRenderableWidget(drawerButton);
            drawerBottom = drawerButton.getY() + drawerButton.getHeight();
        }

        int automationExtraTop = immersive() && !settings.show(TableSettings.Information.SEAT_CARDS) && cornerShown(profile)
            ? Math.round((4 + RiichiHud.cornerHeight(settings.show(TableSettings.Information.DORA),
                settings.show(TableSettings.Information.DEPOSITS))) * scale)
            : 0;
        int automationBottom = 0;
        for (var toggle : automation.build(uiWidth(), immersive() ? uiHeight() - 32 : uiHeight() - 17, immersive(), automationExtraTop)) {
            addRenderableWidget(toggle);
            automationBottom = Math.max(automationBottom, toggle.getY() + toggle.getHeight());
        }
        automation.restoreFocus(automationFocus);

        boolean canAct = viewerSeat >= 0 && !sessionView.paused() && tableView.dealWaitTicks() == 0;
        if (canAct) {
            buildSideControls(tableView, profile, drawerBottom, automationBottom);
            buildProposalControls(tableView);
            var specs = buildActionSpecs(sessionView, profile);
            var grid = TableActionLayout.of(specs.size(), uiWidth(), uiHeight(), hand == null ? -1 : hand.top(),
                immersive(), automation.available() && !immersive() ? automation.width(uiWidth()) + 8 : 0);
            actionTop = grid.top();
            for (int slot = 0; slot < specs.size(); slot++) {
                var spec = specs.get(slot);
                var button = new ActionButton(grid.x(slot), grid.y(slot), grid.width(), grid.height(), spec, profile);
                button.active = !pending && spec.active();
                addRenderableWidget(button);
                decisionControls.add(button);
            }
        } else {
            actionTop = uiHeight() - 24;
        }

        addRenderableWidget(calculator);
        if (calculatorFocus && calculator.visible) setFocused(calculator);
    }

    /**
     * Hand and table tools stand in a column on the left, the table markers in a column on the right: below the drawer
     * button and the seat cards when seated, below the automation toggles and the right seat (and drawer button, when
     * shown) when immersive.
     */
    private void buildSideControls(FreePlayView view, FreePlayProfile profile, int drawerBottom, int automationBottom) {
        var tools = new ArrayList<MahjongButton>();
        var own = view.seats().get(view.viewerSeat());
        if (own.revealed()) tools.add(sideButton("free_play.mchjong.action.hide_hand", true,
            () -> sendAction(FreePlayAction.Type.REVEAL, 0)));
        else if (own.handCount() > 0) tools.add(sideButton("free_play.mchjong.action.reveal_hand", true,
            () -> sendAction(FreePlayAction.Type.REVEAL, 1)));
        // Immersive view shows no walls, so a wall tile can only be chosen in the seated view.
        if (!immersive() && FreePlayTableScene.wallRemaining(view) > 0) {
            var flip = sideButton("free_play.mchjong.action.flip", true, () -> { flipMode = !flipMode; rebuild(); });
            if (flipMode) flip.selected(true);
            tools.add(flip);
        }
        if (view.proposal() == null && view.canUndo()) tools.add(sideButton("free_play.mchjong.action.undo", true,
            () -> sendAction(FreePlayAction.Type.PROPOSE, FreePlayAction.ProposalType.UNDO.ordinal())));
        if (view.proposal() == null && view.looseCount() < view.wall().size())
            tools.add(sideButton("free_play.mchjong.action.collect", true,
                () -> sendAction(FreePlayAction.Type.PROPOSE, FreePlayAction.ProposalType.COLLECT.ordinal())));

        var markers = new ArrayList<MahjongButton>();
        var family = FreePlayTablePayloads.MarkerFamily.of(profile.variant());
        int dealer = view.markers().dealer(), repeat = view.markers().repeatCount();
        markers.add(sideButton("free_play.mchjong.action.next_dealer", true,
            () -> sendAction(FreePlayAction.Type.SET_DEALER, (dealer + 1) % view.seatCount())));
        if (family != FreePlayTablePayloads.MarkerFamily.NO_WIND)
            markers.add(sideButton(family == FreePlayTablePayloads.MarkerFamily.RIICHI
                    ? "free_play.mchjong.action.next_round_wind.riichi" : "free_play.mchjong.action.next_round_wind", true,
                () -> sendAction(FreePlayAction.Type.NEXT_ROUND_WIND)));
        boolean honba = family == FreePlayTablePayloads.MarkerFamily.RIICHI;
        markers.add(sideButton(honba ? "free_play.mchjong.action.add_honba" : "free_play.mchjong.action.add_repeat",
            repeat < 99, () -> sendAction(FreePlayAction.Type.REPEAT_COUNT, 1)));
        markers.add(sideButton(honba ? "free_play.mchjong.action.remove_honba" : "free_play.mchjong.action.remove_repeat",
            repeat > 0, () -> sendAction(FreePlayAction.Type.REPEAT_COUNT, -1)));

        float s = contentScale();
        var settings = TableSettings.get();
        if (immersive()) {
            column(tools, Math.round(4 * s), automationBottom + Math.round(6 * s), false);
            int markerTop = (drawerBottom > 0 ? drawerBottom : settings.show(TableSettings.Information.SEAT_CARDS)
                ? TableCanvas.card(1).bottom() : Math.round(24 * s)) + Math.round(6 * s);
            column(markers, uiWidth() - Math.round(4 * s), markerTop, true);
        } else {
            int leftTop = settings.show(TableSettings.Information.SEAT_CARDS) ? RiichiHud.SEATED_CARD_BOTTOM
                : RiichiHud.seatedContentTop() - 4;
            int rightTop = settings.show(TableSettings.Information.SEAT_CARDS) ? RiichiHud.SEATED_CARD_BOTTOM + 4
                : 8 + Math.round(20 * s) + 4;
            column(tools, 8, Math.max(leftTop, drawerBottom) + 4, false);
            column(markers, uiWidth() - 8, rightTop, true);
        }
    }

    private MahjongButton sideButton(String key, boolean enabled, Runnable action) {
        var button = MahjongButton.create(Component.translatable(key), ignored -> action.run()).build();
        button.active = enabled && !pending;
        return button;
    }

    /** Stacks the buttons at one width, the widest caption's, from {@code edge}, which is the right edge if {@code right}. */
    private void column(List<MahjongButton> buttons, int edge, int top, boolean right) {
        if (buttons.isEmpty()) return;
        float s = contentScale();
        int caption = 0;
        for (var button : buttons) caption = Math.max(caption, font.width(button.getMessage()));
        int width = Math.round((caption + 12) * s), height = Math.round(16 * s), gap = Math.round(2 * s);
        int x = right ? edge - width : edge;
        for (int index = 0; index < buttons.size(); index++) {
            var button = buttons.get(index);
            button.setWidth(width);
            button.setHeight(height);
            button.setX(x);
            button.setY(top + index * (height + gap));
            button.textScale(s);
            addRenderableWidget(button);
        }
    }

    private void buildProposalControls(FreePlayView view) {
        var proposal = view.proposal();
        int viewer = view.viewerSeat();
        if (proposal == null || viewer < 0 || !proposal.requiredVoters().contains(viewer)
            || proposal.agreedVoters().contains(viewer)) return;
        float scale = contentScale();
        int logicalW = (int) (uiWidth() / scale);
        int logicalH = (int) (uiHeight() / scale);
        int span = Math.min(280, logicalW - 24);
        int left = (logicalW - span) / 2;
        int y = logicalH / 2 + 24;
        var agree = MahjongButton.create(Component.translatable("free_play.mchjong.proposal.agree"), ignored ->
            sendAction(FreePlayAction.Type.ANSWER, proposal.id(), 1))
            .bounds(left, y, (span - 4) / 2, 20).build().primary();
        var refuse = MahjongButton.create(Component.translatable("free_play.mchjong.proposal.refuse"), ignored ->
            sendAction(FreePlayAction.Type.ANSWER, proposal.id(), 0))
            .bounds(left + (span + 4) / 2, y, (span - 4) / 2, 20).build().danger();
        for (var button : List.of(agree, refuse)) {
            button.setX(Math.round(button.getX() * scale));
            button.setY(Math.round(button.getY() * scale));
            button.setWidth(Math.round(button.getWidth() * scale));
            button.setHeight(Math.round(button.getHeight() * scale));
            button.textScale(scale);
            button.active = !pending;
            addRenderableWidget(button);
        }
    }

    /**
     * The tile actions the server accepts from the viewer now. Wall draws are offered while no tile is selected, and the
     * actions for selected tiles replace them; only the first primary action keeps the gold fill.
     */
    private List<ButtonSpec> buildActionSpecs(FreePlaySession.View sessionView, FreePlayProfile profile) {
        var view = sessionView.table();
        int viewer = view.viewerSeat();
        var ownSeat = view.seats().get(viewer);
        var specs = new ArrayList<ButtonSpec>();

        int allSides = (1 << view.seatCount()) - 1;
        boolean allBuilt = view.builtSides() == allSides;
        boolean diceRolled = !view.dice().isEmpty() && view.dice().get(0) > 0;
        int remaining = FreePlayTableScene.wallRemaining(view);
        boolean seatAreasEmpty = view.seats().stream().allMatch(seat -> seat.handCount() == 0
            && seat.river().isEmpty() && seat.melds().isEmpty() && seat.flowers().isEmpty());
        // Blocks of four are taken while dealing by hand, before anyone has discarded or melded.
        boolean dealing = view.seats().stream().allMatch(seat -> seat.river().isEmpty()
            && seat.melds().isEmpty() && seat.flowers().isEmpty());

        if (view.looseCount() == view.wall().size()) specs.add(spec("action.mchjong.shuffle", List.of(), true,
            () -> sendAction(FreePlayAction.Type.SHUFFLE)));
        if (view.shuffled() && !allBuilt) {
            int side = (view.builtSides() & (1 << viewer)) == 0 ? viewer : firstUnbuiltSide(view);
            specs.add(spec("action.mchjong.build_wall", List.of(), true, () -> sendAction(FreePlayAction.Type.BUILD_WALL, side)));
        }
        if (view.diceHeld()) specs.add(spec("action.mchjong.roll_dice", List.of(), true,
            () -> sendAction(FreePlayAction.Type.ROLL_DICE)));
        // Seated, the dice on the table are picked up by clicking them.
        else if (allBuilt && immersive()) specs.add(spec("action.mchjong.pick_up_dice", List.of(), !diceRolled,
            () -> sendAction(FreePlayAction.Type.PICK_UP_DICE)));
        if (diceRolled && !view.opened()) specs.add(spec("free_play.mchjong.action.open_wall", List.of(), true,
            () -> openWallFromDice(view)));
        if (view.opened() && seatAreasEmpty && remaining >= view.seatCount() * view.handSize())
            specs.add(spec("free_play.mchjong.action.deal", List.of(), true, () -> sendAction(FreePlayAction.Type.DEAL)));

        var selectedTiles = selectedHandTiles(sessionView);
        if (selectedTiles.isEmpty()) {
            if (view.opened() && view.headSlot() >= 0) specs.add(spec("action.mchjong.draw", List.of(), true,
                () -> sendAction(FreePlayAction.Type.DRAW)));
            if (view.opened() && view.tailSlot() >= 0) specs.add(spec("free_play.mchjong.action.draw_replacement", List.of(),
                false, () -> sendAction(FreePlayAction.Type.DRAW_TAIL)));
            if (view.opened() && dealing && remaining >= 4) specs.add(spec("free_play.mchjong.action.take_block", List.of(),
                false, () -> sendAction(FreePlayAction.Type.TAKE_BLOCK)));
        } else if (selectedTiles.size() == 1) {
            var sel = selectedTiles.get(0);
            specs.add(spec("action.mchjong.discard", List.of(sel.tile()), true, () -> discardTile(sel.index(), false)));
            specs.add(spec("free_play.mchjong.action.discard_sideways", List.of(sel.tile()), false,
                () -> discardTile(sel.index(), true)));
            boolean nuki = profile.variant() == top.skyeyefast.mchjong.engine.MahjongVariant.RIICHI && profile.seats() == 3;
            if (nuki ? !Tile.isFlower(sel.tile()) && Tile.kind(sel.tile()) == Tile.NORTH : Tile.isFlower(sel.tile())) {
                specs.add(spec(nuki ? "action.mchjong.nuki" : "free_play.mchjong.action.flower", List.of(sel.tile()), false,
                    () -> sendActionAndClearSelection(FreePlayAction.Type.FLOWER, sel.index())));
            }
            if (sel.tile() >= 0 && !Tile.isFlower(sel.tile())) {
                int selectedKind = Tile.kind(sel.tile());
                for (int meldIndex = 0; meldIndex < ownSeat.melds().size(); meldIndex++) {
                    var meld = ownSeat.melds().get(meldIndex);
                    if (!matchesSelectedMeld(meld, selectedKind)) continue;
                    int targetMeld = meldIndex;
                    var meldIcons = meld.tiles().stream().map(FreePlayView.MeldTile::tile).filter(t -> t >= 0).toList();
                    specs.add(spec("free_play.mchjong.action.add_to_meld", meldIcons, false,
                        () -> sendActionAndClearSelection(FreePlayAction.Type.ADD_TO_MELD, sel.index(), targetMeld)));
                }
            }
        } else if (selectedTiles.size() <= 4) {
            var indices = selectedTiles.stream().map(FreePlayView.HandTile::index).toList();
            var icons = selectedTiles.stream().map(FreePlayView.HandTile::tile).toList();
            specs.add(spec("free_play.mchjong.action.meld", icons, true,
                () -> sendActionAndClearSelection(FreePlayAction.Type.MELD, indices)));
            if (selectedTiles.size() == 4) specs.add(spec(profile.variant() == top.skyeyefast.mchjong.engine.MahjongVariant.RIICHI
                    ? "free_play.mchjong.action.concealed_kan" : "free_play.mchjong.action.concealed_kong", icons, false,
                () -> sendActionAndClearSelection(FreePlayAction.Type.CONCEALED_KAN, indices)));
        }

        int discardSeat = lastDiscardSeat(view);
        if (discardSeat >= 0 && discardSeat != viewer) {
            var river = view.seats().get(discardSeat).river();
            int discardTile = river.get(river.size() - 1).tile();
            specs.add(spec("free_play.mchjong.action.take_discard", List.of(discardTile), false,
                () -> sendAction(FreePlayAction.Type.TAKE_DISCARD, view.lastDiscard())));
        }

        boolean primary = false;
        for (int index = 0; index < specs.size(); index++) {
            var spec = specs.get(index);
            if (spec.primary() && primary) specs.set(index, new ButtonSpec(spec.label(), spec.tiles(), false,
                spec.active(), spec.selected(), spec.action()));
            primary |= spec.primary();
        }
        return specs;
    }

    private static ButtonSpec spec(String key, List<Integer> tiles, boolean primary, Runnable action) {
        return new ButtonSpec(Component.translatable(key), tiles, primary, true, false, action);
    }

    private static boolean matchesSelectedMeld(FreePlayView.Meld meld, int selectedKind) {
        if (meld.tiles().size() >= 4) return false;
        boolean anyFaceUp = false;
        for (var tile : meld.tiles()) {
            if (!tile.faceUp()) continue;
            if (tile.tile() < 0 || Tile.isFlower(tile.tile()) || Tile.kind(tile.tile()) != selectedKind) return false;
            anyFaceUp = true;
        }
        return anyFaceUp;
    }

    private void openWallFromDice(FreePlayView view) {
        int sum = view.dice().stream().mapToInt(Integer::intValue).sum();
        int seats = view.seatCount();
        int tileCount = view.wall().size();
        int side = Math.floorMod(view.markers().dealer() + sum - 1, seats);
        int stack = sum;
        for (int stacks = FreePlayWallLayout.stacks(seats, tileCount, side);
             stack >= stacks;
             stacks = FreePlayWallLayout.stacks(seats, tileCount, side)) {
            stack -= stacks;
            side = Math.floorMod(side - 1, seats);
        }
        sendAction(FreePlayAction.Type.OPEN_WALL, side, stack);
    }

    private static int firstUnbuiltSide(FreePlayView view) {
        for (int side = 0; side < view.seatCount(); side++) {
            if ((view.builtSides() & (1 << side)) == 0) return side;
        }
        return 0;
    }

    private static int lastDiscardSeat(FreePlayView view) {
        int target = view.lastDiscard();
        if (target < 0) return -1;
        for (int seat = 0; seat < view.seatCount(); seat++) {
            var river = view.seats().get(seat).river();
            if (!river.isEmpty() && river.get(river.size() - 1).index() == target) return seat;
        }
        return -1;
    }

    private List<FreePlayView.HandTile> selectedHandTiles(FreePlaySession.View view) {
        var result = new ArrayList<FreePlayView.HandTile>(selectedIndices.size());
        for (int index : selectedIndices) {
            var tile = findHandTile(view, index);
            if (tile != null) result.add(tile);
        }
        return result;
    }

    private FreePlayView.HandTile findHandTile(FreePlaySession.View view, int index) {
        int viewer = view.table().viewerSeat();
        if (viewer < 0) return null;
        for (var tile : view.table().seats().get(viewer).hand()) {
            if (tile.index() == index) return tile;
        }
        return null;
    }

    private FreePlayView.HandTile findHandTileByValue(FreePlaySession.View view, int tileValue) {
        int viewer = view.table().viewerSeat();
        if (viewer < 0 || tileValue < 0) return null;
        for (var tile : view.table().seats().get(viewer).hand()) {
            if (tile.tile() == tileValue) return tile;
        }
        return null;
    }

    private void discardTile(int index, boolean sideways) {
        var view = sessionView();
        if (view != null) discardTile(index, sideways, view.table().sequence());
    }

    private void discardTile(int index, boolean sideways, long sequence) {
        selectedIndices.remove(index);
        if (cursorIndex == index) cursorIndex = -1;
        sendAction(sequence, FreePlayAction.Type.DISCARD, List.of(index, sideways ? 1 : 0));
    }

    private void sendActionAndClearSelection(FreePlayAction.Type type, int... arguments) {
        selectedIndices.clear();
        cursorIndex = -1;
        sendAction(type, arguments);
    }

    private void sendActionAndClearSelection(FreePlayAction.Type type, List<Integer> arguments) {
        selectedIndices.clear();
        cursorIndex = -1;
        sendAction(type, arguments);
    }

    private void sendAction(FreePlayAction.Type type, int... arguments) {
        var list = new ArrayList<Integer>(arguments.length);
        for (int arg : arguments) list.add(arg);
        sendAction(type, list);
    }

    private void sendAction(FreePlayAction.Type type, List<Integer> arguments) {
        var view = sessionView();
        if (view != null) sendAction(view.table().sequence(), type, arguments);
    }

    private void sendAction(long sequence, FreePlayAction.Type type, List<Integer> arguments) {
        var view = sessionView();
        var currentTable = table();
        if (pending || view == null || view.paused() || currentTable == null || currentTable.clientRoom() == null
            || currentTable.clientRoom().exitVote() != null || minecraft == null || minecraft.getConnection() == null) return;
        pending = true;
        minecraft.getConnection().send(PayloadPackets.serverbound(
            new FreePlayActionPayload(pos, view.tableId(), view.incarnation(), sequence, type, arguments)));
        rebuild();
    }

    boolean selected(Piece piece) {
        var view = currentTableView();
        return !immersive() && view != null && piece.area() == Area.HAND
            && piece.seat() == view.viewerSeat() && selectedIndices.contains(piece.index());
    }

    int highlight(Piece piece) {
        if (immersive()) return 0;
        var view = currentTableView();
        if (view == null || view.viewerSeat() < 0 || view.dealWaitTicks() > 0) return 0;
        int color = TableSettings.get().highlightTiles ? actionHighlight(view, piece) : 0;
        if (color != 0) return color;
        return piece.area() != Area.HAND && !piece.back()
            && TableSettings.get().matches(piece.tile(), hoveredHandTile()) ? MahjongUi.POSITIVE : 0;
    }

    private int hoveredHandTile() {
        if (immersive()) return hoveredImmersiveTile;
        return hoveredHit != null && hoveredHit.piece().area() == Area.HAND ? hoveredHit.piece().tile() : Tile.ABSENT;
    }

    private int actionHighlight(FreePlayView view, Piece piece) {
        boolean isHovered = hoveredHit != null && hoveredHit.piece().area() == piece.area()
            && hoveredHit.piece().seat() == piece.seat() && hoveredHit.piece().index() == piece.index();
        if (flipMode) {
            if (piece.area() != Area.WALL) return 0;
            return isHovered ? MahjongUi.POSITIVE : MahjongUi.ACCENT;
        }
        if (piece.area() == Area.HAND && piece.seat() == view.viewerSeat()) {
            if (selectedIndices.contains(piece.index())) return MahjongUi.ACCENT;
            if (isHovered || piece.index() == cursorIndex) return MahjongUi.POSITIVE;
            return 0;
        }
        if (isPickableWorldPiece(view, piece)) {
            return isHovered ? MahjongUi.POSITIVE : MahjongUi.ACCENT;
        }
        return 0;
    }

    private boolean isPickableWorldPiece(FreePlayView view, Piece piece) {
        int viewer = view.viewerSeat();
        if (viewer < 0 || view.dealWaitTicks() > 0) return false;
        if (flipMode) return piece.area() == Area.WALL;
        if (piece.area() == Area.HAND && piece.seat() == viewer) return true;
        boolean diceRolled = !view.dice().isEmpty() && view.dice().get(0) > 0;
        if (diceRolled && !view.opened() && piece.area() == Area.WALL) return true;
        if (view.opened() && piece.area() == Area.WALL
            && (piece.index() == view.headSlot() || piece.index() == view.tailSlot())) return true;
        if (view.lastDiscard() >= 0 && piece.area() == Area.RIVER
            && piece.seat() != viewer && piece.index() == view.lastDiscard()) return true;
        if (selectedIndices.size() == 1 && piece.area() == Area.MELD && piece.seat() == viewer) {
            int meldIndex = piece.index() / 4;
            var melds = view.seats().get(viewer).melds();
            return meldIndex >= 0 && meldIndex < melds.size() && melds.get(meldIndex).tiles().size() < 4;
        }
        return false;
    }

    private Component pieceTooltip(FreePlayView view, Piece piece, DeckAdmission.Appearance deck) {
        if (flipMode && piece.area() == Area.WALL) {
            return piece.tile() >= 0
                ? Component.translatable("free_play.mchjong.action.flip").append(" ").append(FreePlayTableScene.tileLabel(piece.tile(), deck.face()))
                : Component.translatable("free_play.mchjong.action.flip");
        }
        if (piece.area() == Area.HAND && piece.tile() >= 0) {
            return FreePlayTableScene.tileLabel(piece.tile(), deck.face());
        }
        if (piece.area() == Area.WALL) {
            if (!view.opened()) return Component.translatable("free_play.mchjong.action.open_wall");
            if (piece.index() == view.headSlot()) return Component.translatable("action.mchjong.draw");
            if (piece.index() == view.tailSlot()) return Component.translatable("free_play.mchjong.action.draw_replacement");
        }
        if (piece.area() == Area.RIVER && piece.tile() >= 0) {
            return Component.translatable("free_play.mchjong.action.take_discard")
                .append(" ").append(FreePlayTableScene.tileLabel(piece.tile(), deck.face()));
        }
        if (piece.area() == Area.MELD) {
            return Component.translatable("free_play.mchjong.action.add_to_meld");
        }
        return null;
    }

    private boolean overWidget(double x, double y) {
        return children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .anyMatch(widget -> widget.visible
                && x >= widget.getX() && x < widget.getX() + widget.getWidth() && y >= widget.getY() && y < widget.getY() + widget.getHeight());
    }

    private boolean overInformation(double x, double y) {
        return informationBounds.stream().anyMatch(r -> x >= r.left() && x < r.right() && y >= r.top() && y < r.bottom());
    }

    private SeatedTableProjection projection() {
        return SeatedTableProjection.capture(pos, width, height, framePartial);
    }

    private PickHit pickWorld(double x, double y) {
        var snap = snapshot();
        var currentTable = table();
        if (immersive() || snap == null || snap.view() == null || snap.profile() == null || snap.deck() == null
            || currentTable == null || currentTable.clientRoom() == null || currentTable.clientRoom().exitVote() != null
            || overWidget(x, y)) return null;
        var view = snap.view();
        var pointer = projection().pointer(x, y);
        var animation = TableAnimation.of(currentTable);
        long now = Util.getMillis();
        double closest = Double.POSITIVE_INFINITY;
        Piece best = null;
        for (var piece : scenePieces(view, snap.profile())) {
            if (!isPickableWorldPiece(view.table(), piece)) continue;
            double distance = TilePicking.distanceSquared(piece, animation, now, pointer.origin(), pointer.ray(), selected(piece));
            if (distance < closest) {
                closest = distance;
                best = piece;
            }
        }
        return best == null ? null : new PickHit(best, pieceTooltip(view.table(), best, snap.deck()));
    }

    private double handTileCenterX(int index) {
        var view = sessionView();
        var snap = snapshot();
        if (view == null || snap == null || snap.profile() == null) return -1;
        if (hand != null) {
            var tile = findHandTile(view, index);
            return tile == null ? -1 : hand.centerX(tile.tile());
        }
        var currentTable = table();
        if (currentTable == null) return -1;
        var animation = TableAnimation.of(currentTable);
        long now = Util.getMillis();
        for (var piece : scenePieces(view, snap.profile())) {
            if (piece.area() == Area.HAND && piece.seat() == view.table().viewerSeat() && piece.index() == index) {
                var pose = animation.worldPose(piece, now);
                var point = projection().project(new net.minecraft.world.phys.Vec3(pose.position().x, pose.position().y + .035, pose.position().z), .01);
                return point == null ? -1 : point.x();
            }
        }
        return -1;
    }

    private void toggleTileSelection(int index, long sequence) {
        long now = Util.getMillis();
        if (lastClickedIndex == index && now - lastClickAt <= 450) {
            lastClickedIndex = -1;
            discardTile(index, false, sequence);
            return;
        }
        lastClickedIndex = index;
        lastClickAt = now;
        cursorIndex = index;
        if (!selectedIndices.remove(index)) selectedIndices.add(index);
        rebuild();
        setFocused(null);
    }

    @Override public void setTooltipForNextRenderPass(List<net.minecraft.util.FormattedCharSequence> tooltip,
                                                      net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner positioner,
                                                      boolean override) {
        super.setTooltipForNextRenderPass(tooltip,
            canvas().tooltipPositioner(positioner, this, tooltipMouseX, tooltipMouseY, 1, override), override);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        framePartial = partialTick;
        var snap = snapshot();
        var currentTable = table();
        if (snap == null || snap.view() == null || snap.profile() == null || snap.deck() == null
            || currentTable == null || currentTable.clientRoom() == null) return;
        var sessionView = snap.view();
        var tableView = sessionView.table();
        var profile = snap.profile();
        var deck = snap.deck();
        var room = currentTable.clientRoom();
        if (sessionView.revision() != shownRevision) rebuild();

        var transform = canvas();
        int mx = (int) Math.floor(transform.localX(mouseX));
        int my = (int) Math.floor(transform.localY(mouseY));
        tooltipMouseX = mx;
        tooltipMouseY = my;
        transform.begin(g);
        try {
            dice.update(tableView, currentTable.hasElectronicScorer(),
                point -> immersive() ? null : projection().project(point, .01),
                !immersive() && room.exitVote() == null, pending || sessionView.paused());

            var boardState = FreePlayTableScene.boardState(tableView, profile, handOrder(),
                sessionView.tableId(), sessionView.incarnation());
            var animation = TableAnimation.of(currentTable);
            long now = Util.getMillis();

            if (immersive() && board != null) {
                g.fill(0, 0, TableCanvas.WIDTH, TableCanvas.HEIGHT, MahjongUi.INPUT);
                board.hovered(hoveredHandTile()).render(g, boardState, deck.face(), animation.riverSuppressed(now), deck.material(),
                    deck.back(), deck.backPreset(), snap.cloth(), animation, now, FreePlayTableScene::artwork, hand != null);
                renderCorner(g, tableView, profile, deck);
            }

            if (handDragIndex >= 0 && handDragMoved) {
                hoveredHit = null;
                hoveredImmersiveTile = Tile.ABSENT;
                hoveredImmersiveMeld = -1;
            } else if (transform.contains(mouseX, mouseY)) {
                if (hand != null && room.exitVote() == null && !overWidget(mx, my)) {
                    hoveredHit = null;
                    hoveredImmersiveTile = hand.pick(mx, my, this::isImmersiveTileSelected);
                    hoveredImmersiveMeld = hoveredImmersiveTile >= 0 ? -1 : pickOwnMeld(sessionView, mx, my);
                } else {
                    hoveredImmersiveTile = Tile.ABSENT;
                    hoveredImmersiveMeld = -1;
                    hoveredHit = pickWorld(mx, my);
                }
            } else {
                hoveredHit = null;
                hoveredImmersiveTile = Tile.ABSENT;
                hoveredImmersiveMeld = -1;
            }

            float s = contentScale();
            informationBounds.clear();
            if (hand != null) {
                int suppressed = handDragIndex >= 0 && handDragMoved ? handDragTile : Tile.ABSENT;
                int cursorTile = cursorIndex >= 0 ? tileValueOf(sessionView, cursorIndex) : Tile.ABSENT;
                hand.render(g, this::isImmersiveTileSelected, hoveredImmersiveTile, tile -> {
                    if (isImmersiveTileSelected(tile)) return MahjongUi.ACCENT;
                    if (tile == hoveredImmersiveTile || tile == cursorTile) return MahjongUi.POSITIVE;
                    return 0;
                }, suppressed, deck.face(), deck.material(), deck.back(), deck.backPreset(),
                    animation, board == null ? null : board.drawSource(), now, FreePlayTableScene::artwork);
            }
            if (board != null) {
                animation.render(g, board, hand, TableHand.LIVE_IMMERSIVE_BOTTOM, now,
                    deck.face(), deck.material(), deck.back(), deck.backPreset(), FreePlayTableScene::artwork);
            }

            int buttonTop = immersive() ? uiHeight() - Math.round(16 * s) : actionTop - Math.round(22 * s);
            calculator.update(room, tableView, FreePlayCalculator::importHand, false, true,
                uiWidth() - Math.round(10 * s), buttonTop + Math.round(16 * s), s);

            if (room.exitVote() == null || immersive()) {
                var occupied = TableHud.exclusions(this, privateHandBounds(sessionView, profile), null, board);
                var statuses = seatStatuses(tableView);
                TableHud.render(font, g, boardState, room, statuses, uiWidth(), uiHeight(), immersive(), occupied,
                    deck.face(), deck.material(), deck.back(), deck.backPreset(), mx, my,
                    FreePlayTableScene::artwork, TablePointDisplay.active(pos), informationBounds);
            }

            g.pose().pushPose();
            g.pose().translate(0, 0, 600);
            TableExitControls.renderVote(g, font, room, uiWidth(), uiHeight(), s);
            if (room.exitVote() == null && tableView.proposal() != null) {
                renderProposal(g, tableView.proposal(), room, s);
            }
            super.render(g, mx, my, partialTick);

            if (room.exitVote() == null) {
                if (hoveredImmersiveTile >= 0) {
                    setTooltipForNextRenderPass(FreePlayTableScene.tileLabel(hoveredImmersiveTile, deck.face()));
                } else if (hoveredImmersiveMeld >= 0) {
                    setTooltipForNextRenderPass(Component.translatable("free_play.mchjong.action.add_to_meld"));
                } else if (hoveredHit != null && hoveredHit.tooltip() != null) {
                    setTooltipForNextRenderPass(hoveredHit.tooltip());
                }
            }
            if (handDragIndex >= 0 && handDragMoved && handDragTile >= 0) {
                var dimensions = FreePlayTableScene.dimensions(profile);
                int tileWidth = hand != null ? hand.tileWidth() : Math.max(20, Math.round(28 * s));
                int tileHeight = Math.round(tileWidth * dimensions.ratio());
                TileGui.tileArtwork(g, handDragTile, (int) handDragX - tileWidth / 2, (int) handDragY - tileHeight / 2,
                    tileWidth, false, false, false, false, Math.max(2, Math.round(tileWidth / 12f)),
                    deck.face(), deck.material(), deck.back(), deck.backPreset(), FreePlayTableScene::artwork, dimensions);
            }
            dice.renderTooltip(g, mx, my);
            g.pose().popPose();
        } finally {
            transform.end(g);
        }
    }

    /**
     * Immersive view shows no walls, so with a Riichi mahjong profile the face-up wall tiles stand in the corner panel of
     * the Riichi mahjong table as dora indicators, with the honba count and the 1000-point sticks in the table centre.
     */
    private void renderCorner(GuiGraphics g, FreePlayView view, FreePlayProfile profile, DeckAdmission.Appearance deck) {
        if (!cornerShown(profile)) return;
        var settings = TableSettings.get();
        float unit = TableCanvas.interfaceScale(true);
        int margin = Math.round(4 * unit);
        g.pose().pushPose();
        g.pose().translate(margin, margin, 0);
        g.pose().scale(unit, unit, 1);
        RiichiHud.cornerHeader(font, g, view.wall().stream().filter(tile -> tile >= 0).toList(),
            view.markers().repeatCount(), view.centreSticks(), settings.show(TableSettings.Information.DORA),
            settings.show(TableSettings.Information.DEPOSITS), deck.face(), deck.material(), deck.back(), deck.backPreset());
        g.pose().popPose();
    }

    private boolean cornerShown(FreePlayProfile profile) {
        var settings = TableSettings.get();
        return immersive() && profile.variant() == top.skyeyefast.mchjong.engine.MahjongVariant.RIICHI
            && settings.show(TableSettings.Information.ROUND_STATUS)
            && (settings.show(TableSettings.Information.DORA) || settings.show(TableSettings.Information.DEPOSITS));
    }

    private void renderProposal(GuiGraphics g, FreePlayView.Proposal proposal, TableRoomView room, float scale) {
        int logicalW = (int) (uiWidth() / scale);
        int logicalH = (int) (uiHeight() / scale);
        int span = Math.min(280, logicalW - 24);
        int left = (logicalW - span) / 2;
        int top = logicalH / 2 - 58;
        g.pose().pushPose();
        g.pose().scale(scale, scale, 1);
        g.fill(left - 6, top, left + span + 6, logicalH / 2 + 50, MahjongUi.PANEL);
        g.renderOutline(left - 6, top, span + 12, 108, MahjongUi.ACCENT);
        String titleKey = proposal.type() == FreePlayAction.ProposalType.UNDO
            ? "free_play.mchjong.proposal.undo" : "free_play.mchjong.proposal.collect";
        g.drawCenteredString(font, Component.translatable(titleKey), logicalW / 2, top + 9, MahjongUi.ACCENT);
        var proposerName = RoomMembers.name(room, proposal.proposer());
        g.drawCenteredString(font, Component.translatable("free_play.mchjong.proposal.proposer", proposerName),
            logicalW / 2, top + 24, MahjongUi.TEXT);
        g.drawCenteredString(font, CountedText.of("ui.mchjong.exit_status", 2,
            proposal.agreedVoters().size(), proposal.requiredVoters().size(), proposal.secondsLeft()),
            logicalW / 2, top + 40, MahjongUi.ACCENT);
        if (!proposal.agreedVoters().isEmpty()) {
            var names = proposal.agreedVoters().stream()
                .map(seat -> RoomMembers.name(room, seat).getString())
                .collect(java.util.stream.Collectors.joining(", "));
            MahjongUi.text(g, font, Component.translatable("free_play.mchjong.proposal.agreed", names),
                left + 4, top + 56, span - 8, MahjongUi.MUTED, true, true);
        }
        g.pose().popPose();
    }

    private List<Component> seatStatuses(FreePlayView view) {
        var result = new ArrayList<Component>(view.seatCount());
        int dealer = view.markers().dealer();
        for (int seat = 0; seat < view.seatCount(); seat++) {
            var player = view.seats().get(seat);
            var status = seat == dealer
                ? Component.translatable("ui.mchjong.dealer")
                : CountedText.of("free_play.mchjong.seat_tiles", 0, player.handCount());
            result.add(status);
        }
        return result;
    }

    private boolean isImmersiveTileSelected(int tileValue) {
        var view = sessionView();
        if (view == null) return false;
        var entry = findHandTileByValue(view, tileValue);
        return entry != null && selectedIndices.contains(entry.index());
    }

    private int tileValueOf(FreePlaySession.View view, int index) {
        var entry = findHandTile(view, index);
        return entry == null ? Tile.ABSENT : entry.tile();
    }

    private ScreenRectangle privateHandBounds(FreePlaySession.View view, FreePlayProfile profile) {
        if (hand != null) return new ScreenRectangle(0, hand.top(), uiWidth(), uiHeight() - hand.top());
        var currentTable = table();
        if (currentTable == null || view.table().viewerSeat() < 0) return null;
        var projection = projection();
        var animation = TableAnimation.of(currentTable);
        long now = Util.getMillis();
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        for (var piece : scenePieces(view, profile)) {
            if (piece.area() != Area.HAND || piece.seat() != view.table().viewerSeat()) continue;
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
        if (!Double.isFinite(top) || top >= height || bottom <= 0 || left >= width || right <= 0) return null;
        int x = (int) Math.max(0, left), y = (int) Math.max(0, top);
        return new ScreenRectangle(x, y, (int) Math.min(width, Math.ceil(right)) - x,
            (int) Math.min(height, Math.ceil(bottom)) - y);
    }

    private void toggleView() {
        cancelHandDrag();
        flipMode = false;
        presentation.toggle();
        rebuild();
    }

    private void clearSelection() {
        selectedIndices.clear();
        cursorIndex = -1;
        lastClickedIndex = -1;
        rebuild();
    }

    private boolean handleMouseShortcut(int button) {
        if (getFocused() instanceof net.minecraft.client.gui.components.EditBox) return false;
        var currentTable = table();
        if (currentTable != null && currentTable.clientRoom() != null && currentTable.clientRoom().exitVote() != null) return false;
        if (TableKeyMappings.matchesMouse(TableKeyMappings.TOGGLE_VIEW, button)) {
            toggleView();
            return true;
        }
        String automationKey = TableKeyMappings.automationMouseKey(button);
        return automationKey != null && automation.trigger(automationKey);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (!canvas().contains(x, y)) return handleMouseShortcut(button);
        x = canvasX(x);
        y = canvasY(y);
        if (super.mouseClicked(x, y, button)) return true;
        if (handleMouseShortcut(button)) return true;
        if (button == 1) {
            if (presentation.cameraEnabled()) presentation.startDrag();
            else if (flipMode) { flipMode = false; rebuild(); }
            else if (!selectedIndices.isEmpty()) clearSelection();
            return true;
        }
        if (button == 0) {
            var view = sessionView();
            var currentTable = table();
            if (view == null || currentTable == null || currentTable.clientRoom() == null
                || currentTable.clientRoom().exitVote() != null) return false;
            var tableView = view.table();
            if (hand != null && !overWidget(x, y)) {
                int pickedTile = hand.pick(x, y, this::isImmersiveTileSelected);
                var entry = findHandTileByValue(view, pickedTile);
                if (entry != null) {
                    beginHandDrag(entry, tableView.sequence(), x, y);
                    return true;
                }
                int meldIndex = pickOwnMeld(view, x, y);
                if (meldIndex >= 0) {
                    int selectedIndex = selectedIndices.iterator().next();
                    sendActionAndClearSelection(FreePlayAction.Type.ADD_TO_MELD, selectedIndex, meldIndex);
                    return true;
                }
            }
            if (!immersive()) {
                var hit = pickWorld(x, y);
                if (hit != null) {
                    handleWorldClick(view, hit.piece(), x, y);
                    return true;
                }
            }
            if (!overInformation(x, y)) {
                presentation.holdPoints(pos);
                return true;
            }
        }
        return false;
    }

    private int pickOwnMeld(FreePlaySession.View view, double x, double y) {
        if (hand == null || selectedIndices.size() != 1) return -1;
        var tableView = view.table();
        int viewer = tableView.viewerSeat();
        if (viewer < 0 || tableView.dealWaitTicks() > 0) return -1;
        int meldIndex = hand.pickMeld(x, y);
        var melds = tableView.seats().get(viewer).melds();
        return meldIndex >= 0 && meldIndex < melds.size() && melds.get(meldIndex).tiles().size() < 4 ? meldIndex : -1;
    }

    private void beginHandDrag(FreePlayView.HandTile entry, long sequence, double x, double y) {
        handDragIndex = entry.index();
        handDragTile = entry.tile();
        handDragSequence = sequence;
        handDragStartX = handDragX = x;
        handDragStartY = handDragY = y;
        handDragMoved = false;
    }

    private void handleWorldClick(FreePlaySession.View view, Piece piece, double x, double y) {
        var tableView = view.table();
        if (flipMode && piece.area() == Area.WALL) {
            flipMode = false;
            sendAction(FreePlayAction.Type.FLIP, piece.index());
            return;
        }
        if (piece.area() == Area.HAND && piece.seat() == tableView.viewerSeat()) {
            var entry = findHandTile(view, piece.index());
            if (entry != null) beginHandDrag(entry, tableView.sequence(), x, y);
            return;
        }
        if (piece.area() == Area.WALL) {
            if (!tableView.opened()) {
                int side = FreePlayWallLayout.sideOfSlot(tableView.seatCount(), tableView.wall().size(), piece.index());
                int stack = FreePlayWallLayout.stackOfSlot(tableView.seatCount(), tableView.wall().size(), piece.index());
                sendAction(FreePlayAction.Type.OPEN_WALL, side, stack);
            } else if (piece.index() == tableView.headSlot()) {
                sendAction(FreePlayAction.Type.DRAW);
            } else if (piece.index() == tableView.tailSlot()) {
                sendAction(FreePlayAction.Type.DRAW_TAIL);
            }
            return;
        }
        if (piece.area() == Area.RIVER && piece.seat() != tableView.viewerSeat()
            && piece.index() == tableView.lastDiscard()) {
            sendAction(FreePlayAction.Type.TAKE_DISCARD, tableView.lastDiscard());
            return;
        }
        if (piece.area() == Area.MELD && piece.seat() == tableView.viewerSeat() && selectedIndices.size() == 1) {
            int meldIndex = piece.index() / 4;
            int selectedIndex = selectedIndices.iterator().next();
            sendActionAndClearSelection(FreePlayAction.Type.ADD_TO_MELD, selectedIndex, meldIndex);
        }
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0) presentation.releasePointHold();
        if (button == 0 && handDragIndex >= 0) {
            double localX = canvasX(x), localY = canvasY(y);
            int draggedIndex = handDragIndex;
            long dragSequence = handDragSequence;
            boolean moved = handDragMoved || Math.hypot(localX - handDragStartX, localY - handDragStartY) > 4;
            double startY = handDragStartY;
            cancelHandDrag();
            var view = sessionView();
            var snap = snapshot();
            var currentTable = table();
            if (!moved) {
                toggleTileSelection(draggedIndex, dragSequence);
                return true;
            }
            if (view != null && snap != null && snap.profile() != null && currentTable != null
                && currentTable.clientRoom() != null && currentTable.clientRoom().exitVote() == null) {
                if (localY <= startY - (immersive() ? 96 : 48)) {
                    if (!view.paused() && !pending) discardTile(draggedIndex, false, dragSequence);
                    return true;
                }
                if (!handOrder().autoSort()) {
                    int targetIndex = pickHandIndex(view, localX, localY);
                    if (targetIndex >= 0 && targetIndex != draggedIndex) {
                        double centerX = handTileCenterX(targetIndex);
                        boolean after = centerX >= 0 && localX > centerX;
                        if (handOrder().move(draggedIndex, targetIndex, after)) {
                            animateReorder(view, snap.profile());
                            rebuild();
                        }
                    }
                }
            }
            return true;
        }
        if (presentation.releaseDrag(button, () -> {
            if (flipMode) { flipMode = false; rebuild(); }
            else if (!selectedIndices.isEmpty()) clearSelection();
        })) return true;
        return super.mouseReleased(canvasX(x), canvasY(y), button);
    }

    private int pickHandIndex(FreePlaySession.View view, double localX, double localY) {
        if (hand != null) {
            var entry = findHandTileByValue(view, hand.pick(localX, localY, this::isImmersiveTileSelected));
            return entry == null ? -1 : entry.index();
        }
        var hit = pickWorld(localX, localY);
        if (hit != null && hit.piece().area() == Area.HAND && hit.piece().seat() == view.table().viewerSeat()) {
            return hit.piece().index();
        }
        return -1;
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button == 0 && handDragIndex >= 0) {
            double localX = canvasX(x), localY = canvasY(y);
            handDragX = localX;
            handDragY = localY;
            handDragMoved |= Math.hypot(localX - handDragStartX, localY - handDragStartY) > 4;
            return true;
        }
        if (presentation.drag(button, dx, dy, hasShiftDown())) return true;
        double scale = canvas().scale();
        return super.mouseDragged(canvasX(x), canvasY(y), button, dx / scale, dy / scale);
    }

    @Override public boolean mouseScrolled(double x, double y, double vertical) {
        if (!canvas().contains(x, y)) return false;
        x = canvasX(x);
        y = canvasY(y);
        if (!overWidget(x, y) && presentation.scroll(vertical, hasShiftDown())) return true;
        return super.mouseScrolled(x, y, vertical);
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (handDragIndex >= 0) { cancelHandDrag(); return true; }
            if (flipMode) { flipMode = false; rebuild(); return true; }
            if (!selectedIndices.isEmpty()) { clearSelection(); return true; }
        }
        if (getFocused() instanceof net.minecraft.client.gui.components.EditBox) return super.keyPressed(key, scanCode, modifiers);
        var currentTable = table();
        if (currentTable != null && currentTable.clientRoom() != null && currentTable.clientRoom().exitVote() != null) {
            return super.keyPressed(key, scanCode, modifiers);
        }
        if (TableKeyMappings.matches(TableKeyMappings.TOGGLE_VIEW, key, scanCode)) {
            toggleView();
            return true;
        }
        String automationKey = TableKeyMappings.automationKey(key, scanCode);
        if (automationKey != null && automation.trigger(automationKey)) return true;

        var view = sessionView();
        if (view != null && view.table().viewerSeat() >= 0) {
            var ordered = orderedHand(view);
            if (!ordered.isEmpty() && (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT)) {
                var indices = ordered.stream().map(FreePlayView.HandTile::index).toList();
                cursorIndex = TableKeyMappings.cycleSelection(indices, cursorIndex, key == GLFW.GLFW_KEY_RIGHT ? 1 : -1);
                setFocused(null);
                return true;
            }
            if (getFocused() == null && key == GLFW.GLFW_KEY_SPACE && cursorIndex >= 0) {
                if (!selectedIndices.remove(cursorIndex)) selectedIndices.add(cursorIndex);
                rebuild();
                setFocused(null);
                return true;
            }
            if (getFocused() == null && !pending && !view.paused() && view.table().dealWaitTicks() == 0
                && selectedIndices.size() == 1 && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
                discardTile(selectedIndices.iterator().next(), false);
                return true;
            }
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    private final class ActionButton extends MahjongButton {
        private final ButtonSpec spec;
        private final FreePlayProfile profile;
        private final Tooltip details;

        ActionButton(int x, int y, int w, int h, ButtonSpec spec, FreePlayProfile profile) {
            super(x, y, w, h, spec.label(), ignored -> spec.action().run());
            this.spec = spec;
            this.profile = profile;
            if (spec.primary()) primary();
            if (spec.selected()) selected(true);
            var deck = snapshot() == null ? null : snapshot().deck();
            var label = spec.label().copy();
            if (deck != null) {
                for (int tile : spec.tiles()) {
                    label = label.copy().append("\n").append(FreePlayTableScene.tileLabel(tile, deck.face()));
                }
            }
            details = Tooltip.create(label);
        }

        @Override protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            renderSurface(g);
            float scale = contentScale();
            int icons = TableSettings.get().actionTiles ? spec.tiles().size() * 10 : 0;
            int faceCenterY = MahjongUi.faceCenter(getY(), height, lifted()) + 4;
            int textWidth = (int) (width / scale) - icons - 8;
            g.pose().pushPose();
            g.pose().translate(getX() + (width - icons * scale) / 2f, faceCenterY, 0);
            g.pose().scale(scale, scale, 1);
            MahjongUi.text(g, font, getMessage(), -textWidth / 2, -4, textWidth, style().caption(), true);
            setTooltip(font.width(getMessage()) <= textWidth && (icons > 0 || spec.tiles().isEmpty()) ? null : details);
            var snap = snapshot();
            var deck = snap == null ? null : snap.deck();
            if (deck != null && icons > 0) {
                var dimensions = FreePlayTableScene.dimensions(profile);
                int iconWidth = 9;
                int iconHeight = Math.round(iconWidth * dimensions.ratio());
                g.pose().translate(0, -iconHeight / 2f, 0);
                for (int i = 0; i < spec.tiles().size(); i++) {
                    TileGui.tileArtwork(g, spec.tiles().get(i), textWidth / 2 + i * 10, 0, iconWidth,
                        false, false, false, false, 0, deck.face(), deck.material(), deck.back(), deck.backPreset(),
                        FreePlayTableScene::artwork, dimensions);
                }
            }
            g.pose().popPose();
        }
    }
}
