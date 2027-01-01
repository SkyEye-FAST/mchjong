package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.platform.InputConstants;
import top.skyeyefast.mchjong.text.CountedText;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.util.Util;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.network.PayloadPackets;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.ExternalBot;
import top.skyeyefast.mchjong.engine.RiichiAction;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.network.BotAdviceReply;
import top.skyeyefast.mchjong.network.BotAdviceRequest;
import top.skyeyefast.mchjong.network.TableActionPayload;
import top.skyeyefast.mchjong.network.RiichiControlPayload;
import top.skyeyefast.mchjong.network.TableSessionControlPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Non-pausing table controls with seated world interaction and an independent immersive play surface. */
public final class RiichiTableScreen extends Screen implements TableScreen {
    private final TableViewController presentation = new TableViewController();
    private final BlockPos pos;
    private final List<CalloutButton> callouts = new ArrayList<>();
    private final List<AbstractWidget> decisionButtons = new ArrayList<>();
    private final TableTurnClock turnClock = new TableTurnClock();
    private List<RiichiTableScene.Piece> scene = List.of();
    private List<RiichiAnimation.Frame> frames = List.of();
    private List<RiichiTableScene.Piece> settledScene = List.of();
    private List<RiichiAnimation.Frame> settledFrames = List.of();
    private final RiichiDecision decision = new RiichiDecision();
    private AdviceDecision requestedAdvice;
    private CompletableFuture<BotAdviceReply> pendingAdvice;
    private int advisedAction = -1;
    private boolean adviceFailed;
    private MahjongButton adviceButton;
    private AbstractWidget advisedButton;

    private record AdviceDecision(UUID tableId, UUID incarnation, long decision) {}
    private boolean choosingRiichi;
    private int selectedTile = Tile.ABSENT;
    private int hoveredTile = Tile.ABSENT;
    private long lastRevision = -1;
    private float framePartial;
    private long lastClickAt;
    private int lastClickedTile = Tile.ABSENT;
    private Component informationTooltip;
    private final RiichiHud information = new RiichiHud();
    private int actionTop;
    private int actionHeight;
    private int callPage;
    private MahjongButton callPager;
    private ScreenRectangle privateHandBounds;
    private RiichiView handlingDrag;
    private final TableHandling.Drag physicalDrag = new TableHandling.Drag();
    private void cancelHandling() { handlingDrag = null; physicalDrag.clear(); }
    private RiichiView handDrag;
    private int handDragTile = Tile.ABSENT;
    private double handDragStartX, handDragStartY, handDragX, handDragY;
    private boolean handDragMoved;
    private TableBoard board;
    private TableHand hand;
    private RiichiView presentedView;
    private ImmersiveDiscardMotion immersiveDiscard;
    private ImmersiveDrawMotion immersiveDraw;
    private record ImmersiveDiscardMotion(int tile, int seat, boolean tsumogiri, boolean riichi,
                                          long started, long duration, TableHand.Point source, int sourceWidth, double opponentX) {}
    private record ImmersiveDrawMotion(int tile, long started, long duration, TableHand.Point target, int targetWidth) {}
    private final WaitHints hints = new WaitHints();
    private final top.skyeyefast.mchjong.engine.TenpaiHints tenpai = new top.skyeyefast.mchjong.engine.TenpaiHints();
    private final TableCalculatorButton calculator = new TableCalculatorButton(input -> CalculatorScreen.open(this, input,
        () -> { var current = view(); return current == null ? null : top.skyeyefast.mchjong.engine.CalculatorImports.fromHand(current); },
        () -> { var current = view(); return current == null ? null : top.skyeyefast.mchjong.engine.CalculatorImports.points(current); }));
    private final TableDice dice = new TableDice(() -> {
        var current = view();
        if (current != null) {
            int index = findAction(current, RiichiAction.Type.PICK_UP_DICE, List.of());
            if (index >= 0) send(current, index);
        }
    });
    private final TableAutomation automation = new TableAutomation(this, this::automationOptions, () -> lastRevision = -1);

    private List<TableAutomation.Toggle> automationOptions() {
        var current = view();
        if (current == null || current.autoPlay() == null || current.exitVote() != null) return List.of();
        var choices = new ArrayList<>(TableAutomation.common(pos, room(), current.decision()));
        if (choices.isEmpty()) return List.of();
        choices.addFirst(new TableAutomation.Toggle("ui.mchjong.auto_sort", current.autoPlay().sort(),
            () -> control(current, RiichiControlPayload.Operation.AUTO_SORT, current.decision(), !current.autoPlay().sort())));
        if (current.rules().sanma()) choices.add(new TableAutomation.Toggle("ui.mchjong.auto_kita", current.autoPlay().kita(),
            () -> control(current, RiichiControlPayload.Operation.AUTO_KITA, current.decision(), !current.autoPlay().kita())));
        return choices;
    }

    public RiichiTableScreen(BlockPos pos) { this(pos, false); }
    RiichiTableScreen(BlockPos pos, boolean immersive) {
        super(Component.translatable("ui.mchjong.title"));
        this.pos = pos.immutable();
        presentation.immersive(immersive);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics) {}
    @Override public void removed() {
        clearAdvice();
        presentation.clearInput();
        handDrag = null;
    }
    @Override public BlockPos tablePos() { return pos; }
    @Override public boolean immersive() { return presentation.immersive(); }
    private int uiWidth() { return canvas().width(); }
    private int uiHeight() { return canvas().height(); }
    private TableCanvas canvas() { return presentation.canvas(width, height); }
    private double canvasX(double x) { return canvas().localX(x); }
    private double canvasY(double y) { return canvas().localY(y); }
    private boolean insideImmersiveCanvas(double x, double y) { return !immersive() || canvas().contains(x, y); }

    private void toggleView() {
        RiichiView view = view();
        if (view == null) return;
        presentation.toggle();
        cancelHandling();
        handDrag = null;
        rebuild();
    }

    public static RiichiTableScreen active(Screen screen) {
        return TableChildScreen.root(screen) instanceof RiichiTableScreen table ? table : null;
    }

    @Override public void resetView() {
        RiichiView view = view();
        if (minecraft == null || minecraft.player == null || view == null) return;
        presentation.reset();
    }

    RiichiView view() {
        return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table
            ? RiichiClientDefinition.view(table) : null;
    }

    top.skyeyefast.mchjong.engine.TableRoomView room() {
        return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table
            ? table.clientRoom() : null;
    }

    top.skyeyefast.mchjong.world.BotServiceState botService() {
        return minecraft != null && minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table
            ? table.clientBotService() : null;
    }

    private TileFacePreset facePreset() {
        return ((MahjongTableBlockEntity) minecraft.level.getBlockEntity(pos)).equipment().preset();
    }

    private TileAppearance tileAppearance(RiichiView view) {
        return TileAppearance.of(((MahjongTableBlockEntity) minecraft.level.getBlockEntity(pos)).equipment(),
            view == null ? null : view.rules());
    }

    private net.minecraft.world.item.DyeColor clothColor() {
        var equipment = ((MahjongTableBlockEntity) minecraft.level.getBlockEntity(pos)).equipment();
        return equipment.hasCloth() ? equipment.clothColor() : null;
    }

    private RiichiAnimation animation() {
        if (minecraft == null || minecraft.level == null || !(minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table)) return null;
        RiichiAnimation animation = RiichiAnimation.of(table);
        animation.accept(RiichiClientDefinition.view(table), RiichiAnimation.dealTicks(table), Util.getMillis());
        return animation;
    }

    private void updateScene() {
        RiichiAnimation animation = animation();
        settledFrames = animation == null ? List.of() : animation.settled();
        settledScene = settledFrames.stream().map(RiichiAnimation.Frame::piece).toList();
        frames = animation == null ? List.of() : TableSettings.get().animations ? animation.sample(Util.getMillis()) : settledFrames;
        scene = frames.stream().map(RiichiAnimation.Frame::piece).toList();
    }

    private static int findAction(RiichiView view, RiichiAction.Type type, List<Integer> arguments) {
        for (int index = 0; index < view.actions().size(); index++) {
            var action = view.actions().get(index);
            if (action.type() == type && action.tiles().equals(arguments)) return index;
        }
        return -1;
    }

    private boolean dealing() {
        RiichiAnimation animation = animation();
        return animation != null && TableSettings.get().animations && animation.dealing(Util.getMillis());
    }

    private boolean handlingMoving() {
        RiichiAnimation animation = animation();
        return animation != null && TableSettings.get().animations && animation.moving(Util.getMillis());
    }

    public void receivedView() {
        refreshDecision(view());
        lastRevision = -1;
    }

    public void receivedControlReply() {
        automation.receivedControlReply();
    }

    private void refreshDecision(RiichiView view) {
        if (handlingDrag != null && (view == null || !handlingDrag.tableId().equals(view.tableId())
            || handlingDrag.decision() != view.decision())) cancelHandling();
        if (handDrag != null && (view == null || !handDrag.tableId().equals(view.tableId())
            || handDrag.decision() != view.decision()
            || !view.seats().get(view.viewerSeat()).hand().contains(handDragTile))) handDrag = null;
        AdviceDecision currentAdvice = adviceDecision(view);
        if (requestedAdvice != null && !requestedAdvice.equals(currentAdvice)) {
            clearAdvice();
            requestedAdvice = null;
        } else if (requestedAdvice != null && adviceBot(view) == null) {
            clearAdvice();
        }
        if (decision.receive(view)) {
            clearAdvice();
            selectedTile = lastClickedTile = hoveredTile = Tile.ABSENT;
            hints.clear();
            callPage = 0;
            choosingRiichi = false;
        }
    }

    private AdviceDecision adviceDecision(RiichiView view) {
        var room = room();
        return view == null || room == null ? null : new AdviceDecision(view.tableId(), room.incarnation(), view.decision());
    }

    private ExternalBot adviceBot(RiichiView view) {
        var service = botService();
        if (service == null || !service.adviceEnabled() || !service.advicePositionReady()
            || view == null || view.viewerSeat() < 0 || view.actions().isEmpty() || view.exitVote() != null
            || view.seats().get(view.viewerSeat()).bot()) return null;
        return view.externalBots().stream().filter(bot -> bot.supports(view.rules())).findFirst().orElse(null);
    }

    private boolean showingAdvice() { return pendingAdvice != null || advisedAction >= 0; }

    private void clearAdvice() {
        var pending = pendingAdvice;
        pendingAdvice = null;
        if (pending != null) pending.cancel(false);
        advisedAction = -1;
        advisedButton = null;
        adviceFailed = false;
    }

    private void toggleAdvice() {
        if (showingAdvice()) {
            clearAdvice();
            lastRevision = -1;
            return;
        }
        var view = view();
        var bot = adviceBot(view);
        var key = adviceDecision(view);
        if (bot == null || key == null || key.equals(requestedAdvice) || decision.pending() || dealing()) return;
        requestedAdvice = key;
        var future = ClientBotAdvice.request(new BotAdviceRequest(UUID.randomUUID(), pos,
            key.tableId(), key.incarnation(), key.decision(), bot.id()));
        pendingAdvice = future;
        lastRevision = -1;
        future.whenComplete((reply, failure) -> {
            if (pendingAdvice != future) return;
            pendingAdvice = null;
            var current = view();
            if (key.equals(adviceDecision(current)) && view.actions().equals(current.actions()) && adviceBot(current) != null) {
                if (failure == null && reply.kind() == BotAdviceReply.Kind.ACTION
                    && reply.actionIndex() >= 0 && reply.actionIndex() < current.actions().size()) advisedAction = reply.actionIndex();
                else adviceFailed = true;
            }
            lastRevision = -1;
        });
    }

    private RiichiAction advisedAction(RiichiView view) {
        return advisedAction >= 0 && advisedAction < view.actions().size() && requestedAdvice.equals(adviceDecision(view))
            ? view.actions().get(advisedAction) : null;
    }

    public static Component roundName(RiichiView view) {
        return top.skyeyefast.mchjong.text.RoundCaptions.riichi(view);
    }

    public boolean selected(BlockPos table, RiichiTableScene.Piece piece) {
        RiichiView view = view();
        return pos.equals(table) && view != null && piece.area() == RiichiTableScene.Area.HAND && piece.seat() == view.viewerSeat()
            && piece.tile() >= 0 && (piece.tile() == selectedTile || piece.tile() == hoveredTile);
    }

    /** The world renderer applies this color to the same animated mesh used for picking. */
    public int highlight(BlockPos table, RiichiTableScene.Piece piece) {
        RiichiView view = view();
        if (!pos.equals(table) || view == null || view.exitVote() != null) return 0;
        boolean highlights = TableSettings.get().highlightTiles;
        if (piece.area() == RiichiTableScene.Area.HAND && piece.seat() == view.viewerSeat()) {
            var advice = advisedAction(view);
            if (advice != null && (advice.type() == RiichiAction.Type.DISCARD || advice.type() == RiichiAction.Type.RIICHI)
                && advice.tiles().contains(piece.tile())) return MahjongUi.ACCENT;
            if (piece.tile() >= 0 && (piece.tile() == selectedTile || highlights && piece.tile() == hoveredTile))
                return MahjongUi.ACCENT;
            if (highlights && choosingRiichi && tileAction(view, piece.tile(), RiichiAction.Type.RIICHI) >= 0) return MahjongUi.POSITIVE;
            for (var button : callouts) if ((button.isFocused() || highlights && button.isHovered()) && showsConsumed(button.action)
                && button.action.tiles().contains(piece.tile())) return MahjongUi.POSITIVE;
        }
        if (highlights && TableHandling.action(view) >= 0) {
            // Keep the held outline attached to the displaced mesh throughout the gesture.
            if (handlingDrag != null)
                return handlingOffset(table, piece).lengthSqr() > 0 ? MahjongUi.POSITIVE : 0;
            if (!handlingMoving() && TableHandling.source(view, piece)
                && (view.phase() != RiichiView.Phase.SHUFFLE || piece.equals(TableHandling.source(view, scene))))
                return MahjongUi.ACCENT;
        }
        return piece.area() != RiichiTableScene.Area.HAND && !piece.back()
            && TableSettings.get().matches(piece.tile(), hoveredTile) ? MahjongUi.POSITIVE : 0;
    }

    @Override protected void init() { lastRevision = -1; rebuild(); }

    @Override public void tick() {
        presentation.tick();
        if (minecraft.player == null || minecraft.level == null || minecraft.player.distanceToSqr(pos.getX()+0.5, pos.getY()+0.5, pos.getZ()+0.5) > 36
            || !(minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity)) { onClose(); }
    }

    private boolean tileChoice(RiichiAction action) {
        return switch (action.type()) {
            case DISCARD, RIICHI, CLOSED_KAN, ADDED_KAN, NUKI -> true;
            default -> false;
        };
    }

    private void rebuild() {
        boolean hintFocus = getFocused() == hints, calculatorFocus = getFocused() == calculator;
        boolean adviceFocus = adviceButton != null && getFocused() == adviceButton;
        boolean pagerFocus = callPager != null && getFocused() == callPager;
        callPager = null;
        int automationFocus = automation.focusedIndex(getFocused());
        clearWidgets();
        callouts.clear();
        decisionButtons.clear();
        adviceButton = null;
        advisedButton = null;
        turnClock.setVisible(false);
        privateHandBounds = null;
        RiichiView view = view();
        if (view == null) return;
        RiichiView previous = presentedView;
        int oldSelected = selectedTile, oldHovered = hoveredTile;
        refreshDecision(view);
        lastRevision = view.revision();
        updateScene();
        board = null;
        int layoutWidth = uiWidth(), layoutHeight = uiHeight();
        int automationOffset = immersiveAutomationTopOffset(view);
        int handHeight = layoutHeight - (immersive() ? automation.available() ? 60 : 30 : 0);
        hand = immersive()
            && !view.seats().get(view.viewerSeat()).hand().isEmpty()
            ? new TableHand(view.seats().get(view.viewerSeat()), view.viewerSeat(), view.rules().players(), layoutWidth, handHeight,
                TableHand.IMMERSIVE_TILE_WIDTH, true, automation.immersiveHandClearance(layoutWidth, automationOffset)) : null;
        prepareImmersiveMotion(previous, view, handHeight, oldSelected, oldHovered);
        presentedView = view;
        if (!view.seats().get(view.viewerSeat()).hand().contains(selectedTile)) selectedTile = Tile.ABSENT;
        if (view.actions().stream().noneMatch(action -> action.type() == RiichiAction.Type.RIICHI)) choosingRiichi = false;
        var drawer = buildToolbar(view);
        automation.build(layoutWidth, immersive() ? layoutHeight - 32 : hand == null ? layoutHeight - 17 : hand.top() - 8,
            immersive(), automationOffset).forEach(this::addRenderableWidget);
        automation.restoreFocus(automationFocus);
        if (view.exitVote() != null) { buildExitVote(view); return; }
        List<Integer> choices = new ArrayList<>();
        for (int i = 0; i < view.actions().size(); i++) {
            RiichiAction action = view.actions().get(i);
            if (action.type() == RiichiAction.Type.DISCARD || action.type() == RiichiAction.Type.RIICHI || action.type() == RiichiAction.Type.NEXT
                || action.type() == RiichiAction.Type.SKIP_SETTLEMENT || action.type() == RiichiAction.Type.SETTLEMENT_DONE
                || !immersive() && TableHandling.physical(view, action)) continue;
            choices.add(i);
        }
        boolean riichi = view.actions().stream().anyMatch(action -> action.type() == RiichiAction.Type.RIICHI);
        boolean offerAdvice = adviceBot(view) != null;
        Component adviceLabel = Component.translatable("ui.mchjong.bot_advice");
        int count = choices.size() + (riichi ? 1 : 0) + (offerAdvice ? 1 : 0);
        boolean compactActions = immersive();
        boolean washizuCalls = view.washizu() != null && view.phase() == RiichiView.Phase.REACTION;
        TableActionLayout grid;
        if (compactActions) {
            float unit = TableCanvas.interfaceScale(true);
            int adviceWidth = offerAdvice ? (int) Math.ceil(font.width(adviceLabel) * unit) + MahjongButton.CAPTION_PADDING : 0;
            int handTop = hand == null ? -1 : hand.top();
            grid = washizuCalls
                ? TableActionLayout.immersiveCalls(count, handTop, TableActionLayout.immersiveLeft(), automation.immersiveRight(), unit)
                : TableActionLayout.of(count, layoutWidth, layoutHeight, handTop, true, 0, adviceWidth);
            actionTop = grid.top();
            actionHeight = count == 0 ? 0 : grid.spanHeight();
        } else {
            float scale = TableCanvas.interfaceScale(immersive());
            int actionWidth = layoutWidth - Math.round(20 * scale) - (!immersive() && automation.available() ? automation.width(layoutWidth) + 8 : 0);
            int columns = Math.min(Math.max(1, count), washizuCalls ? Math.max(offerAdvice ? 5 : 4, (actionWidth + 4) / 45)
                : Math.max(1, Math.min(3, actionWidth / Math.round(88 * scale))));
            int boxWidth = Math.min(Math.round(132 * scale), (actionWidth - (columns - 1) * Math.round(4 * scale)) / columns);
            int rows = Math.max(1, (count + columns - 1) / columns);
            int buttonHeight = Math.round((washizuCalls ? 20 : 26) * scale);
            int buttonGap = Math.round(4 * scale);
            actionTop = (hand == null ? layoutHeight - Math.round(43 * scale) : hand.top() - Math.round(34 * scale))
                - (rows - 1) * (buttonHeight + buttonGap);
            int startX = layoutWidth - Math.round(10 * scale) - columns * (boxWidth + buttonGap) + buttonGap;
            int spanHeight = count == 0 ? 0 : rows * (buttonHeight + buttonGap) - buttonGap;
            actionHeight = spanHeight;
            grid = new TableActionLayout(columns, boxWidth, buttonHeight, buttonGap, startX, actionTop, spanHeight, columns);
        }
        int fixed = (offerAdvice ? 1 : 0) + (int) choices.stream().map(index -> view.actions().get(index).type())
            .filter(type -> type == RiichiAction.Type.RON || type == RiichiAction.Type.PASS).count();
        int callRows = grid.callRowCount(immersive(), fixed), callSlots = callRows * grid.columns();
        if (washizuCalls && count > callSlots) {
            // Glass and opaque copies can generate many valid calls. Keep advice, Ron and Pass on every page.
            var page = ActionPreview.calls(view.actions(), choices, callSlots - (offerAdvice ? 1 : 0), callPage);
            callPage = page.index();
            choices = page.choices();
            grid = grid.callRows(callRows);
            actionTop = grid.top();
            actionHeight = grid.spanHeight();
            int pagerSlot = callSlots - 2;
            Component next = Component.translatable("ui.mchjong.next_page");
            String counter = (callPage + 1) + "/" + page.pages();
            callPager = MahjongButton.create(Component.literal(counter + " >"), ignored -> {
                callPage = (page.index() + 1) % page.pages();
                lastRevision = -1;
            }).bounds(immersive() ? grid.callX(pagerSlot) : grid.x(pagerSlot), grid.y(pagerSlot), grid.width(), grid.height()).build()
                .shortCaption(Component.literal(counter)).narration(next);
            callPager.setTooltip(Tooltip.create(next));
            addRenderableWidget(callPager);
            decisionButtons.add(callPager);
            if (pagerFocus) setFocused(callPager);
        }
        if (immersive()) board = new TableBoard(TableBoardState.live(view), 20, layoutWidth - 20, 68,
            hand == null ? layoutHeight - 112 : hand.top() - 24, layoutHeight, true).table(pos).holeWall(view.rules().holeWall())
            .tileBag(RiichiTableScene.bagTable(view));
        int slot = 0;
        if (offerAdvice) {
            adviceButton = MahjongButton.create(adviceLabel, ignored -> toggleAdvice())
                .bounds(grid.x(slot), grid.y(slot), grid.width(), grid.height()).build();
            adviceButton.selected(showingAdvice());
            if (adviceFailed) adviceButton.setTooltip(Tooltip.create(Component.translatable("ui.mchjong.bot_advice_unavailable")));
            addRenderableWidget(adviceButton);
            decisionButtons.add(adviceButton);
            slot++;
        }
        if (riichi) {
            var button = MahjongButton.create(Component.translatable(choosingRiichi ? "ui.mchjong.cancel_riichi" : "action.mchjong.riichi"),
                ignored -> toggleRiichi()).bounds(grid.x(slot), grid.y(slot), grid.width(), grid.height()).build();
            var advice = advisedAction(view);
            if (!choosingRiichi && advice != null && advice.type() == RiichiAction.Type.RIICHI) advisedButton = button;
            addRenderableWidget(button);
            decisionButtons.add(button);
            slot++;
        }
        for (int index : choices) {
            RiichiAction action = view.actions().get(index);
            Component label = Component.translatable(action.translationKey());
            if (callPager != null && action.type() == RiichiAction.Type.PASS) slot = callSlots - 1;
            final RiichiView snapshot = view;
            int x = washizuCalls && immersive() ? grid.callX(slot) : grid.x(slot);
            CalloutButton button = new CalloutButton(x, grid.y(slot), grid.width(), grid.height(), label, action,
                () -> send(snapshot, index));
            if (view.washizu() != null && (action.type() == RiichiAction.Type.CHI || action.type() == RiichiAction.Type.PON)
                && view.actions().stream().filter(other -> other.type() == action.type()).count() > 1) {
                var details = label.copy();
                var appearance = tileAppearance(view);
                for (int tile : action.tiles()) {
                    var material = appearance.of(tile).material();
                    var data = new top.skyeyefast.mchjong.item.TileData(Tile.kind(tile), material, Tile.red(tile));
                    details.append("\n").append(data.label(TableSettings.get().tileLabels == TableSettings.TileLabels.MPSZ, facePreset()))
                        .append(" ").append(Component.translatable("block.minecraft." + material.source()));
                }
                button.setTooltip(Tooltip.create(details));
                button.narration(details);
            }
            if (action.type() == RiichiAction.Type.PASS && TableKeyMappings.keyHint(TableKeyMappings.PASS) != null) {
                button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                    TableKeyMappings.withShortcut(label, TableKeyMappings.PASS)));
            }
            addRenderableWidget(button);
            callouts.add(button);
            if (index == advisedAction) advisedButton = button;
            decisionButtons.add(button);
            slot++;
        }
        addRenderableWidget(turnClock);
        addRenderableWidget(hints);
        addRenderableWidget(calculator);
        addRenderableWidget(dice);
        // Immersive, every caption is drawn in interface units like the controls around it.
        if (immersive()) for (var child : children())
            if (child instanceof MahjongButton button && button != drawer) button.textScale(TableCanvas.interfaceScale(true));
        if (hintFocus && hints.isVisible()) setFocused(hints);
        if (calculatorFocus && calculator.isVisible()) setFocused(calculator);
        if (adviceFocus && adviceButton != null) setFocused(adviceButton);
    }

    private void prepareImmersiveMotion(RiichiView previous, RiichiView next, int handHeight, int oldSelected, int oldHovered) {
        if (!immersive() || !TableSettings.get().animations || previous == null
            || !previous.tableId().equals(next.tableId()) || previous.handNumber() != next.handNumber()
            || previous.viewerSeat() != next.viewerSeat()) {
            immersiveDiscard = null;
            immersiveDraw = null;
            return;
        }
        if (next.revision() <= previous.revision()) return;
        if (immersiveDiscard != null && next.seats().get(immersiveDiscard.seat()).river().stream()
            .noneMatch(d -> d.tile() == immersiveDiscard.tile() && !d.called())) immersiveDiscard = null;
        if (immersiveDraw != null && !next.seats().get(next.viewerSeat()).hand().contains(immersiveDraw.tile())) immersiveDraw = null;
        int viewer = next.viewerSeat();
        if (viewer >= 0 && !next.rules().holeWall()) {
            var oldSeat = previous.seats().get(viewer);
            var newSeat = next.seats().get(viewer);
            if (newSeat.hand().size() == oldSeat.hand().size() + 1 && newSeat.drawn() != Tile.ABSENT && hand != null) {
                var target = hand.point(newSeat.drawn());
                if (target != null) immersiveDraw = new ImmersiveDrawMotion(newSeat.drawn(), Util.getMillis(), 340,
                    target, hand.tileWidth());
            }
        }
        for (int seat = 0; seat < next.seats().size(); seat++) {
            var before = previous.seats().get(seat).river();
            var after = next.seats().get(seat).river();
            if (after.size() != before.size() + 1) continue;
            var discard = after.getLast();
            if (discard.called()) continue;
            TableHand.Point source = null;
            int sourceWidth = 16;
            if (seat == next.viewerSeat()) {
                int offset = immersiveAutomationTopOffset(next);
                var oldHand = new TableHand(previous.seats().get(seat), seat, previous.rules().players(), TableCanvas.WIDTH, handHeight,
                    TableHand.IMMERSIVE_TILE_WIDTH, true, automation.immersiveHandClearance(TableCanvas.WIDTH, offset));
                source = oldHand.point(discard.tile(), oldSelected, oldHovered);
                if (source == null && discard.tsumogiri() && previous.seats().get(seat).drawn() != Tile.ABSENT)
                    source = oldHand.point(previous.seats().get(seat).drawn());
                sourceWidth = oldHand.tileWidth();
            }
            double opponentX = TableImmersiveTable.discardSourceX(TableBoardState.seat(previous.seats().get(seat)), seat,
                previous.viewerSeat(), previous.seats().size(), discard.tile(), discard.tsumogiri());
            long duration = ImmersiveMotion.duration(discard.tsumogiri());
            immersiveDiscard = new ImmersiveDiscardMotion(discard.tile(), seat, discard.tsumogiri(), discard.riichi(),
                Util.getMillis(), duration, source, sourceWidth, opponentX);
            return;
        }
    }

    private boolean immersiveDiscardActive(long now) {
        return TableSettings.get().animations && immersiveDiscard != null && now < immersiveDiscard.started() + immersiveDiscard.duration();
    }

    private boolean immersiveDrawActive(long now) {
        return TableSettings.get().animations && immersiveDraw != null && now < immersiveDraw.started() + immersiveDraw.duration();
    }

    private void renderImmersiveDiscard(GuiGraphicsExtractor graphics, long now) {
        if (!immersiveDiscardActive(now) || board == null) return;
        var motion = immersiveDiscard;
        double fraction = Math.clamp((now - motion.started()) / (double) motion.duration(), 0, 1);
        board.discard(graphics, motion.tile(), motion.source(), motion.sourceWidth(), motion.opponentX(),
            motion.tsumogiri(), motion.riichi(), fraction);
    }

    private void renderImmersiveDraw(GuiGraphicsExtractor graphics, RiichiView view, long now) {
        if (!immersiveDrawActive(now) || board == null || hand == null) return;
        var motion = immersiveDraw;
        var source = board.drawSource();
        double fraction = Math.clamp((now - motion.started()) / (double) motion.duration(), 0, 1);
        double progress = ImmersiveMotion.smooth(fraction);
        double x = source.x() + (motion.target().x() - source.x()) * progress;
        double y = source.y() + (motion.target().y() - source.y()) * progress - Math.sin(Math.PI * fraction) * 22;
        int tileWidth = Math.max(16, (int) Math.round(20 + (motion.targetWidth() - 20) * progress));
        int tileHeight = Math.round(tileWidth * TileDimensions.SMALL.height() / TileDimensions.SMALL.width());
        TileGui.tile3d(graphics, motion.tile(), (int) Math.round(x) - tileWidth / 2,
            (int) Math.round(y) - tileHeight / 2, tileWidth, false, false, false, false,
            Math.max(2, tileWidth / 8), facePreset(), tileAppearance(view));
    }

    private int immersiveAutomationTopOffset(RiichiView view) {
        if (!immersive()) return 0;
        var settings = TableSettings.get();
        if (!settings.show(TableSettings.Information.SEAT_CARDS)) return RiichiHud.immersiveCornerBottom(font, view);
        return view.washizu() != null && settings.show(TableSettings.Information.ROLES)
            ? TableCanvas.units(TableHud.SIDE_ROLE_HEIGHT, true) : 0;
    }

    private MahjongButton buildToolbar(RiichiView view) {
        TableToolbar.build(this, pos, room(), uiWidth(), immersive(), false, immersive() && view.washizu() != null && RiichiHud.compactToolbar(), this::toggleView)
            .forEach(this::addRenderableWidget);
        if (immersive() && view.viewerSeat() >= 0 && manualPayments()) {
            var drawer = TableToolbar.immersiveDrawer(pos, view.viewerSeat(), this::cancelHandling);
            if (view.washizu() != null) {
                var settings = TableSettings.get();
                if (settings.show(TableSettings.Information.SEAT_CARDS) && settings.show(TableSettings.Information.ROLES))
                    drawer.setY(drawer.getY() + TableCanvas.units(TableHud.SIDE_ROLE_HEIGHT, true));
                int margin = TableCanvas.units(4, true);
                int width = TableCanvas.sideSeatWidth(drawer.getY(), drawer.getHeight(), 72, margin);
                drawer.setWidth(width);
                drawer.setX(uiWidth() - margin - width);
                drawer.textScale(Math.min(TableCanvas.interfaceScale(true),
                    (width - MahjongButton.CAPTION_PADDING) / (font.width(drawer.getMessage()) + 1f)));
            }
            return addRenderableWidget(drawer);
        }
        return null;
    }

    void control(RiichiView view, RiichiControlPayload.Operation operation, long token, boolean enabled) {
        if (minecraft.getConnection() == null) return;
        minecraft.getConnection().send(PayloadPackets.serverbound(new RiichiControlPayload(pos, view.tableId(), operation, token, enabled)));
    }

    private void sessionControl(java.util.UUID tableId, TableSessionControlPayload.Operation operation, long token, boolean enabled) {
        if (minecraft.getConnection() == null) return;
        minecraft.getConnection().send(PayloadPackets.serverbound(
            new TableSessionControlPayload(pos, tableId, operation, token, enabled)));
    }

    private void buildExitVote(RiichiView view) {
        var vote = view.exitVote();
        if (vote == null) return;
        int layoutWidth = uiWidth(), layoutHeight = uiHeight();
        float scale = TableCanvas.interfaceScale(immersive());
        int span = Math.min(Math.round(360 * scale), layoutWidth - Math.round(24 * scale)), left = (layoutWidth - span) / 2;
        int y = layoutHeight / 2 + Math.round(30 * scale);
        var agree = MahjongButton.create(Component.translatable("ui.mchjong.exit_agree"), ignored ->
            sessionControl(view.tableId(), TableSessionControlPayload.Operation.ANSWER_EXIT, vote.id(), true)).bounds(left, y, (span - Math.round(4 * scale)) / 2, Math.round(20 * scale)).build().textScale(scale);
        agree.active = !vote.agreed().contains(view.viewerSeat());
        addRenderableWidget(agree);
        addRenderableWidget(MahjongButton.create(Component.translatable("ui.mchjong.exit_reject"), ignored ->
            sessionControl(view.tableId(), TableSessionControlPayload.Operation.ANSWER_EXIT, vote.id(), false)).bounds(left + (span + Math.round(4 * scale)) / 2, y, (span - Math.round(4 * scale)) / 2, Math.round(20 * scale)).build().textScale(scale));
    }

    private boolean manualPayments() {
        return minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table && table.manualPayments();
    }

    private boolean hasElectronicScorer() {
        return minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table && table.hasElectronicScorer();
    }

    void send(RiichiView snapshot, int index) {
        var state = minecraft != null && minecraft.level != null
            && minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table
            ? RiichiClientDefinition.state(table) : null;
        RiichiView current = state == null ? null : state.view();
        refreshDecision(current);
        if (dealing() || minecraft.getConnection() == null || state == null || current == null
            || !current.tableId().equals(snapshot.tableId())) return;
        if (!decision.submit(snapshot, index)) return;
        clearAdvice();
        minecraft.getConnection().send(PayloadPackets.serverbound(
            new TableActionPayload(pos, snapshot.tableId(), state.incarnation(), snapshot.decision(), index)));
        callouts.forEach(button -> button.active = false);
        selectedTile = lastClickedTile = Tile.ABSENT;
        choosingRiichi = false;
    }

    private static boolean showsConsumed(RiichiAction action) {
        return ActionPreview.consumesHand(action);
    }

    private int actionPreviewWidth(RiichiView view, RiichiAction action) {
        ActionPreview preview = ActionPreview.of(view, action);
        if (preview.meld() != null) {
            // An added kan stacks its fourth tile above the row, which only the taller Seated View button holds.
            if (immersive() && preview.meld().type() == top.skyeyefast.mchjong.engine.Meld.Type.ADDED_QUAD) return 0;
            // The button draws 9-pixel tiles; a meld keeps the same right margin as single tiles.
            return TileGui.meldWidth(preview.meld(), view.viewerSeat(), 9) + 10;
        }
        return preview.tiles().isEmpty() ? 0 : preview.tiles().size() * 13 + 6;
    }

    private Vec3 anchor(RiichiView view, RiichiAction action) {
        if (view.focus() != null) {
            RiichiTableScene.Area area = view.focus().declaration() ? RiichiTableScene.Area.HAND : RiichiTableScene.Area.RIVER;
            for (RiichiTableScene.Piece piece : area == RiichiTableScene.Area.HAND ? settledScene : scene)
                if (piece.area() == area && piece.seat() == view.focus().seat() && piece.index() == view.focus().index()) return piece.position();
        }
        if (tileChoice(action) || action.type() == RiichiAction.Type.TSUMO) {
            for (RiichiTableScene.Piece piece : settledScene)
                if (piece.area() == RiichiTableScene.Area.HAND && piece.seat() == view.viewerSeat()
                    && (action.tiles().contains(piece.tile()) || action.type() == RiichiAction.Type.TSUMO
                        && piece.tile() == view.seats().get(view.viewerSeat()).drawn())) return piece.position();
        }
        if (action.type() == RiichiAction.Type.ABORT_NINE)
            return TableGeometry.orient(0, TableGeometry.FELT_Y + 0.08, RiichiTableScene.HAND_Z, view.viewerSeat());
        return new Vec3(0, TableGeometry.FELT_Y + 0.045, 0);
    }


    private SeatedTableProjection.Point projectHand(RiichiTableScene.Piece piece) {
        if (hand != null && hand.centerX(piece.tile()) >= 0)
            return new SeatedTableProjection.Point(hand.centerX(piece.tile()), hand.standingTop(), 1);
        return project(piece.position());
    }

    private SeatedTableProjection.Point project(Vec3 relative) {
        if (immersive()) return null;
        return projection().project(relative, .05);
    }

    private int pick(double mouseX, double mouseY) {
        RiichiView view = view();
        if (view == null || view.exitVote() != null || dealing()
            || overWidget(mouseX, mouseY) || overInformation(mouseX, mouseY)) return Tile.ABSENT;
        if (hand != null) {
            int tile = hand.pick(mouseX, mouseY, selectedTile);
            return choosingRiichi && tileAction(view, tile, RiichiAction.Type.RIICHI) < 0 ? Tile.ABSENT : tile;
        }
        if (immersive()) return Tile.ABSENT;
        SeatedTableProjection.Pointer pointer = pointer(mouseX, mouseY);
        RiichiTableScene.Piece best = null;
        double closest = Double.MAX_VALUE;
        for (RiichiAnimation.Frame frame : frames) {
            RiichiTableScene.Piece piece = frame.piece();
            if (piece.area() != RiichiTableScene.Area.HAND || piece.seat() != view.viewerSeat()) continue;
            if (choosingRiichi && tileAction(view, piece.tile(), RiichiAction.Type.RIICHI) < 0) continue;
            double distance = TilePicking.distanceSquared(frame, pointer.origin(), pointer.ray(), selected(pos, piece));
            if (distance < closest) {
                closest = distance;
                best = piece;
            }
        }
        return best == null ? Tile.ABSENT : best.tile();
    }

    private double handTileCenterX(int tile) {
        RiichiView view = view();
        if (view == null) return width / 2.0;
        for (RiichiTableScene.Piece piece : settledScene) {
            if (piece.area() != RiichiTableScene.Area.HAND || piece.seat() != view.viewerSeat() || piece.tile() != tile) continue;
            SeatedTableProjection.Point center = projectHand(piece);
            if (center != null) return center.x();
        }
        return width / 2.0;
    }

    private SeatedTableProjection projection() { return SeatedTableProjection.capture(pos, width, height, framePartial); }
    private SeatedTableProjection.Pointer pointer(double mouseX, double mouseY) { return projection().pointer(mouseX, mouseY); }

    private Vec3 tablePoint(double mouseX, double mouseY) {
        SeatedTableProjection.Pointer pointer = pointer(mouseX, mouseY);
        if (Math.abs(pointer.ray().y) < 1e-6) return null;
        double distance = (TableGeometry.FELT_Y - pointer.origin().y) / pointer.ray().y;
        return distance > 0 ? pointer.origin().add(pointer.ray().scale(distance)) : null;
    }

    private RiichiTableScene.Piece pickPhysical(double mouseX, double mouseY) {
        RiichiView view = view();
        if (immersive() || TableHandling.action(view) < 0 || handlingMoving() || decision.pending()
            || overWidget(mouseX, mouseY) || overInformation(mouseX, mouseY)) return null;
        SeatedTableProjection.Pointer pointer = pointer(mouseX, mouseY);
        RiichiTableScene.Piece nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var frame : frames) {
            if (!TableHandling.source(view, frame.piece())) continue;
            double candidate = TilePicking.distanceSquared(frame, pointer.origin(), pointer.ray(), false, .018);
            if (candidate < distance) { distance = candidate; nearest = frame.piece(); }
        }
        if (nearest == null && RiichiTableScene.bagTable(view)) {
            // The tiles on the mouth are small, so pointing anywhere at the bag takes them.
            var source = TableHandling.source(view, scene);
            var bag = new net.minecraft.world.phys.AABB(-RiichiTableScene.BAG_HALF, TableGeometry.FELT_Y, -RiichiTableScene.BAG_HALF,
                RiichiTableScene.BAG_HALF, TableGeometry.FELT_Y + RiichiTableScene.bagHeight(view), RiichiTableScene.BAG_HALF);
            if (source != null && source.area() == RiichiTableScene.Area.WALL
                && bag.clip(pointer.origin(), pointer.origin().add(pointer.ray().normalize().scale(6))).isPresent()) return source;
        }
        return nearest;
    }

    public Vec3 handlingOffset(BlockPos table, RiichiTableScene.Piece piece) {
        if (!pos.equals(table) || handlingDrag == null) return Vec3.ZERO;
        return physicalDrag.offset(piece.area().name(), piece.seat(), piece.index(), piece.tile(), piece.position());
    }

    private boolean openDrawer(double mouseX, double mouseY) {
        RiichiView view = view();
        if (immersive() || view == null || !manualPayments() || view.exitVote() != null
            || minecraft.gameMode == null) return false;
        SeatedTableProjection.Pointer pointer = pointer(mouseX, mouseY);
        // Use vanilla block interaction: native reach, loaded-block and container checks stay on the server.
        Vec3 start = TableGeometry.world(pos, pointer.origin());
        Vec3 end = start.add(pointer.ray().normalize().scale(6));
        var hit = minecraft.level.clip(new net.minecraft.world.level.ClipContext(start, end,
            net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, minecraft.player));
        if (!(minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table) || table.drawerAt(hit) < 0) return false;
        minecraft.gameMode.useItemOn(minecraft.player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        return true;
    }

    private boolean overWidget(double x, double y) {
        return children().stream().filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
            .anyMatch(widget -> widget.isVisible() && x >= widget.getX() && x < widget.getRight() && y >= widget.getY() && y < widget.getBottom());
    }

    private boolean overInformation(double x, double y) {
        return information.contains(x, y);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        float partialTick = graphics.partialTicks();
        framePartial = partialTick;
        RiichiView view = view();
        if (view == null) return;
        if (view.revision() != lastRevision) rebuild();
        updateScene();
        information.clear();
        boolean canvas = immersive();
        int drawMouseX = mouseX, drawMouseY = mouseY;
        TableCanvas transform = canvas();
        if (canvas) {
            drawMouseX = (int) Math.floor(transform.localX(mouseX));
            drawMouseY = (int) Math.floor(transform.localY(mouseY));
        }
        transform.begin(graphics);
        int layoutWidth = uiWidth(), layoutHeight = uiHeight();
        try {
        long now = Util.getMillis();
        var appearance = tileAppearance(view);
        // Washizu draws, including replacements, share the world animation's source and reveal timing.
        TableDeal flights = dealing() || view.rules().holeWall() && handlingMoving() ? animation() : null;
        if (immersive()) {
            graphics.fill(0, 0, layoutWidth, layoutHeight, MahjongUi.INPUT);
            int suppressed = immersiveDiscardActive(now) ? immersiveDiscard.tile() : Tile.ABSENT;
            if (board != null) board.hovered(hoveredTile).render(graphics, TableBoardState.live(view), facePreset(), suppressed,
                appearance, clothColor(), flights, now,
                TileMesh::face, hand != null && view.exitVote() == null);
        }
        if (view.exitVote() != null) {
            presentation.releasePointHold();
            hoveredTile = Tile.ABSENT;
            renderExitVote(graphics, view);
            MahjongUi.withMouse(graphics, drawMouseX, drawMouseY, () -> super.extractRenderState(graphics));
        transform.fixWidgetTooltip(graphics, this, mouseX, mouseY, drawMouseX, drawMouseY, 1);
            return;
        }
        dice.update(view, hasElectronicScorer(), this::project, !immersive(), decision.pending());
        layoutTurnControls(view);
        hoveredTile = transform.contains(mouseX, mouseY) ? pick(drawMouseX, drawMouseY) : Tile.ABSENT;
        renderHandling(graphics, view, drawMouseX, drawMouseY);
        TableSettings settings = TableSettings.get();
        boolean inputEnabled = !decision.pending() && !dealing();
        callouts.forEach(button -> button.active = inputEnabled);
        if (callPager != null) callPager.active = inputEnabled;
        if (adviceButton != null) {
            adviceButton.active = showingAdvice() || inputEnabled && requestedAdvice == null;
            adviceButton.selected(showingAdvice());
        }
        for (CalloutButton button : callouts) {
            boolean guide = settings.guideLines == TableSettings.GuideLines.ALWAYS
                || settings.guideLines == TableSettings.GuideLines.HOVER && (button.isHovered() || button.isFocused());
            if (guide && ActionPreview.hasGuide(button.action)) {
                SeatedTableProjection.Point point = actionPoint(view, button.action);
                if (point != null) elbow(graphics, point, button, (button.isHovered() || button.isFocused()) ? 0xffffdc89 : 0xff8fbca9);
            }
            if (settings.highlightTiles && showsConsumed(button.action) && (button.isHovered() || button.isFocused())) {
                for (RiichiTableScene.Piece piece : scene) if (piece.area() == RiichiTableScene.Area.HAND && piece.seat() == view.viewerSeat()
                    && button.action.tiles().contains(piece.tile())) {
                    SeatedTableProjection.Point own = projectHand(piece);
                    if (own != null) elbow(graphics, own, button, 0xffdfc98e);
                }
            }
        }
        float statusScale = TableCanvas.interfaceScale(immersive());
        if (hand != null) hand.render(graphics, selectedTile, hoveredTile, tile -> {
            for (var piece : scene) if (piece.area() == RiichiTableScene.Area.HAND && piece.seat() == view.viewerSeat() && piece.tile() == tile)
                return highlight(pos, piece);
            return 0;
        }, handDrag != null && handDragMoved ? handDragTile
            : immersiveDrawActive(Util.getMillis()) ? immersiveDraw.tile() : Tile.ABSENT,
            facePreset(), appearance,
            flights, board == null ? null : board.drawSource(), now);
        if (immersive()) {
            renderImmersiveDiscard(graphics, now);
            renderImmersiveDraw(graphics, view, now);
        }
        information.render(font, graphics, view, room(), botService(), layoutWidth, layoutHeight, facePreset(), appearance, board, TablePointDisplay.active(pos));
        updateHints(view);
        information.renderFocus(font, graphics, view, layoutWidth, layoutHeight, immersive(),
            TableHud.exclusions(this, privateHandBounds, hints.popupBounds(), board), facePreset(), appearance);
        if (handDrag != null && handDragMoved) {
            int tileWidth = hand == null ? Math.min(32, Math.max(16, uiWidth() / 14)) : hand.tileWidth();
            int tileHeight = Math.round(tileWidth * TileDimensions.SMALL.height() / TileDimensions.SMALL.width());
            TileGui.tile3d(graphics, handDragTile, (int) handDragX - tileWidth / 2,
                (int) handDragY - tileHeight / 2, tileWidth, false, false, false, false,
                Math.max(2, tileWidth / 8), facePreset(), appearance);
        }
        informationTooltip = information.tooltip(drawMouseX, drawMouseY);
        MahjongUi.withMouse(graphics, drawMouseX, drawMouseY, () -> super.extractRenderState(graphics));
        transform.fixWidgetTooltip(graphics, this, mouseX, mouseY, drawMouseX, drawMouseY, 1);
        if (advisedButton != null) graphics.outline(advisedButton.getX(), advisedButton.getY(),
            advisedButton.getWidth(), advisedButton.getHeight(), MahjongUi.ACCENT);
        renderStatuses(graphics, view);
        if (informationTooltip != null && !overWidget(drawMouseX, drawMouseY)) {
            graphics.pose().pushMatrix();
            graphics.pose().scale(statusScale, statusScale);
            graphics.setTooltipForNextFrame(font, font.split(informationTooltip, Math.min(320, (int) (layoutWidth / statusScale) - 24)),
                (screenWidth, screenHeight, x, y, w, h) -> net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner.INSTANCE
                    .positionTooltip((int) (layoutWidth / statusScale), (int) (layoutHeight / statusScale), x, y, w, h),
                (int) (drawMouseX / statusScale), (int) (drawMouseY / statusScale), true);
            graphics.pose().popMatrix();
        }
        hints.renderPopup(graphics, font, facePreset());
        dice.renderTooltip(graphics, drawMouseX, drawMouseY);
        } finally {
            transform.end(graphics);
        }
    }

    private void layoutTurnControls(RiichiView view) {
        float scale = TableCanvas.interfaceScale(immersive());
        privateHandBounds = privateHandBounds(view);
        int bottom = privateHandBounds.top() - Math.round(6 * scale);
        // Keep a stable clock lane even between turns, so controls never jump as time expires.
        if (!immersive() && bottom - 28 - actionHeight < information.bottom() + 4
            && privateHandBounds.bottom() + 6 + actionHeight + 28 <= uiHeight() - 24)
            bottom = uiHeight() - 24;
        if (!immersive()) bottom = Math.max(bottom, information.bottom() + 4 + actionHeight + 28);
        // Immersive, the actions sit on the hand and the clock stands above them; seated, the clock lane is below.
        int top = immersive() ? privateHandBounds.top() - Math.round(4 * scale) - actionHeight : bottom - Math.round(28 * scale) - actionHeight;
        // Keep the call buttons below the seated hand so both glass rails and the focused discard stay in view.
        if (!immersive() && view.washizu() != null && view.phase() == RiichiView.Phase.REACTION
            && privateHandBounds.bottom() + 3 + actionHeight <= uiHeight() - 4)
            top = uiHeight() - 4 - actionHeight;
        int shift = top - actionTop;
        for (var button : decisionButtons) button.setY(button.getY() + shift);
        actionTop = top;
        if (view.viewerSeat() < view.clocks().size()) {
            var table = (MahjongTableBlockEntity) minecraft.level.getBlockEntity(pos);
            var clock = view.clocks().get(view.viewerSeat()).after(table.clientViewAgeMillis());
            if (immersive()) {
                int gap = Math.round(4 * scale);
                int actionsLeft = decisionButtons.stream().mapToInt(AbstractWidget::getX).min().orElse(uiWidth() - Math.round(12 * scale));
                int left = Math.max(TableActionLayout.immersiveLeft(), automation.immersiveRight());
                turnClock.updateImmersive(clock, actionsLeft, actionTop, privateHandBounds.top() - gap, scale, left);
            } else {
                turnClock.update(clock, uiWidth() - Math.round(16 * scale), bottom, scale);
            }
        }
    }

    private ScreenRectangle privateHandBounds(RiichiView view) {
        if (hand != null) return new ScreenRectangle(0, hand.top(), uiWidth(), uiHeight() - hand.top());
        return seatedHandBounds(view.viewerSeat(), settledFrames, projection(), uiWidth(), uiHeight(),
            piece -> selected(pos, piece));
    }

    static ScreenRectangle seatedHandBounds(int seat, List<RiichiAnimation.Frame> poses, SeatedTableProjection projection,
                                            int layoutWidth, int layoutHeight, java.util.function.Predicate<RiichiTableScene.Piece> isSelected) {
        double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        boolean standing = poses.stream().anyMatch(frame -> frame.piece().seat() == seat
            && frame.piece().area() == RiichiTableScene.Area.HAND && !frame.piece().flat());
        for (var frame : poses) {
            var piece = frame.piece();
            if (piece.seat() != seat || piece.area() != RiichiTableScene.Area.HAND
                || standing && piece.flat()) continue;
            // Project the hand at its table position, reserving the maximum selection lift.
            var size = RiichiTableScene.DIMENSIONS;
            int maxLift = !piece.flat() || isSelected.test(piece) ? 1 : 0;
            var transform = new org.joml.Matrix4f().translation((float) piece.position().x,
                (float) piece.position().y, (float) piece.position().z)
                .rotateY((float) Math.toRadians(piece.yaw())).rotateX((float) Math.toRadians(frame.pitch()));
            for (int x = -1; x <= 1; x += 2) for (int y = -1; y <= 1; y += 2) for (int z = -1; z <= 1; z += 2) {
                var corner = transform.transformPosition(new org.joml.Vector3f(x * size.width() / 2,
                    y * size.height() / 2, z * size.depth() / 2));
                for (int lift = 0; lift <= maxLift; lift++) {
                    var point = projection.project(new Vec3(corner.x, corner.y + lift * .035, corner.z), .05);
                    if (point != null) {
                        top = Math.min(top, point.y());
                        bottom = Math.max(bottom, point.y());
                        left = Math.min(left, point.x());
                        right = Math.max(right, point.x());
                    }
                }
            }
        }
        if (top >= layoutHeight || bottom <= 0 || left >= layoutWidth || right <= 0)
            return new ScreenRectangle(0, layoutHeight - 24, layoutWidth, 0);
        int x = (int) Math.max(0, Math.floor(left)), y = (int) Math.max(0, Math.floor(top));
        return new ScreenRectangle(x, y, (int) Math.min(layoutWidth, Math.ceil(right)) - x,
            (int) Math.min(layoutHeight, Math.ceil(bottom)) - y);
    }

    private void renderStatuses(GuiGraphicsExtractor graphics, RiichiView view) {
        var captions = new ArrayList<Component>();
        var calls = new ArrayList<Long>();
        if (dealing()) { captions.add(Component.translatable(immersive() ? "ui.mchjong.dealing.immersive" : "ui.mchjong.dealing")); calls.add(-1L); }
        else if (TableSettings.get().animations && animation() != null) for (var cue : animation().cues(Util.getMillis())) {
            captions.add(playerName(view, cue.seat()).copy().append("  ").append(Component.translatable(cue.key())));
            calls.add(cue.started());
        }
        if (captions.isEmpty()) return;
        float scale = TableCanvas.interfaceScale(immersive());
        var occupied = TableHud.exclusions(this, privateHandBounds, hints.popupBounds(), board);
        occupied.addAll(information.bounds());
        int textWidth = (int) Math.ceil(captions.stream().mapToInt(font::width).max().orElse(0) * scale);
        if (!immersive() && information.cardsVisible()) occupied.add(TableHud.seatedCardsBand(uiWidth()));
        var bounds = TableStatusLayout.of(uiWidth(), uiHeight(), textWidth,
            Math.round(((captions.size() - 1) * 13 + font.lineHeight) * scale), Math.round(4 * scale), occupied);
        if (bounds == null) return;
        graphics.pose().pushMatrix();
        graphics.pose().translate(bounds.left(), bounds.top());
        graphics.pose().scale(scale, scale);
        for (int line = 0; line < captions.size(); line++) {
            long started = calls.get(line);
            if (started >= 0) {
                // A call slides in as brass words on their own, then fades before the cue expires.
                float enter = UiMotion.progress(started, 200), leave = UiMotion.progress(started + 800, 300);
                float alpha = UiMotion.alpha(enter) * (1 - UiMotion.easeIn(leave));
                int span = Math.round(bounds.width() / scale);
                if (alpha > 0.03f) {
                    graphics.pose().pushMatrix();
                    graphics.pose().translate(-UiMotion.slideOffset(enter, 24), 0);
                    MahjongUi.text(graphics, font, captions.get(line), 0, line * 13,
                        span, MahjongUi.fade(MahjongUi.ACCENT, alpha), true, true);
                    graphics.pose().popMatrix();
                }
            } else MahjongUi.text(graphics, font, captions.get(line), 0, line * 13,
                Math.round(bounds.width() / scale), MahjongUi.MUTED, true, true);
        }
        graphics.pose().popMatrix();
    }

    private void updateHints(RiichiView view) {
        int layoutWidth = uiWidth(), layoutHeight = uiHeight();
        float hintScale = TableCanvas.interfaceScale(immersive());
        int hintAnchor = view.washizu() != null && privateHandBounds != null && actionTop >= privateHandBounds.bottom()
            ? privateHandBounds.top() - 34 : actionTop;
        int buttonTop = board == null ? Math.max(information.bottom() + 4, hintAnchor - 22) : layoutHeight - Math.round(16 * hintScale);
        // The calculator takes the outer end of the hint row; the wait display's button stands to its left.
        calculator.update(room(), dealing() ? null : view, top.skyeyefast.mchjong.engine.CalculatorImports::fromHand,
            layoutWidth - Math.round(10 * hintScale), buttonTop + Math.round(16 * hintScale), hintScale);
        if (room() == null || !room().convenienceHints() || dealing() || decision.pending()) {
            hints.clear();
            return;
        }
        int hintBottom = privateHandBounds == null ? layoutHeight - 52 : privateHandBounds.top();
        int hintCenter = hand == null ? layoutWidth / 2 : hand.centerX();
        double handLeft = Double.POSITIVE_INFINITY, handRight = Double.NEGATIVE_INFINITY;
        boolean standing = settledScene.stream().anyMatch(piece -> piece.area() == RiichiTableScene.Area.HAND
            && piece.seat() == view.viewerSeat() && !piece.flat());
        if (hand == null) for (var piece : settledScene) {
            if (piece.area() != RiichiTableScene.Area.HAND || piece.seat() != view.viewerSeat()
                || standing && piece.flat()) continue;
            var point = project(piece.position().add(0,
                (piece.flat() ? TileDimensions.SMALL.depth() : TileDimensions.SMALL.height()) / 2.0, 0));
            if (point != null) {
                handLeft = Math.min(handLeft, point.x());
                handRight = Math.max(handRight, point.x());
            }
        }
        if (handLeft != Double.POSITIVE_INFINITY) hintCenter = (int) Math.round((handLeft + handRight) / 2);
        int halfWidth = information.hintHalfWidth(hintCenter, hintBottom, Math.min(hintCenter - 8, layoutWidth - 8 - hintCenter), Math.round(57 * hintScale));
        for (var child : children()) if (child instanceof AbstractWidget widget && widget != hints && widget != dice
            && widget.isVisible() && widget.getY() < hintBottom && widget.getBottom() > hintBottom - Math.round(57 * hintScale)) {
            if (widget.getX() > hintCenter) halfWidth = Math.min(halfWidth, widget.getX() - hintCenter - 4);
            else if (widget.getRight() < hintCenter) halfWidth = Math.min(halfWidth, hintCenter - widget.getRight() - 4);
        }
        int hintLeft = hintCenter - halfWidth, hintRight = hintCenter + halfWidth;
        hints.update(tenpai.waits(view), layoutWidth, buttonTop, hintLeft, hintRight,
            hintBottom, board == null ? information.bottom() + 4 : 38, hintScale);
        if (calculator.isVisible()) hints.setX(calculator.getX() - Math.round(4 * hintScale) - hints.getWidth());
    }

    private void renderHandling(GuiGraphicsExtractor graphics, RiichiView view, int mouseX, int mouseY) {
        if (immersive()) return;
        int index = TableHandling.action(view);
        if (index < 0) return;
        RiichiTableScene.Piece source = TableHandling.source(view, scene);
        if (source != null) {
            SeatedTableProjection.Point target = project(TableHandling.destination(view));
            if (handlingDrag != null) TableHandling.renderTarget(graphics, target, width, mouseX, mouseY);
        }
        Component help = Component.translatable(TableHandling.help(view));
        var lines = font.split(help, width - 24);
        int y = height - 29 - lines.size() * 10;
        for (var line : lines) {
            graphics.centeredText(font, line, width / 2, y, MahjongUi.ACCENT);
            y += 10;
        }
    }

    private void renderExitVote(GuiGraphicsExtractor graphics, RiichiView view) {
        var vote = view.exitVote();
        float scale = TableCanvas.interfaceScale(immersive());
        graphics.pose().pushMatrix();
        graphics.pose().scale(scale, scale);
        int layoutWidth = (int) (uiWidth() / scale), layoutHeight = (int) (uiHeight() / scale);
        int span = Math.min(360, layoutWidth - 24), left = (layoutWidth - span) / 2, top = layoutHeight / 2 - 64;
        graphics.fill(left - 6, top, left + span + 6, layoutHeight / 2 + 56, 0xf21a2a2e);
        graphics.outline(left - 6, top, span + 12, 120, 0xffc4a469);
        graphics.centeredText(font, Component.translatable("ui.mchjong.exit_title"), layoutWidth / 2, top + 9, 0xffffd487);
        int y = top + 25;
        Component requester = Component.translatable("ui.mchjong.exit_requester", playerName(view, vote.requester()));
        for (var line : font.split(requester, span - 12)) {
            if (y > top + 38) break;
            graphics.centeredText(font, line, layoutWidth / 2, y, 0xffe0eade); y += 10;
        }
        graphics.centeredText(font, CountedText.of("ui.mchjong.exit_status", 2, vote.agreed().size(), vote.required(), vote.secondsLeft()),
            layoutWidth / 2, top + 50, 0xffffd487);
        y = top + 65;
        for (var line : font.split(Component.translatable("ui.mchjong.exit_paused"), span - 12)) {
            graphics.centeredText(font, line, layoutWidth / 2, y, 0xffadd8c4); y += 10;
        }
        graphics.pose().popMatrix();
    }

    public static Component playerName(RiichiView view, int seat) {
        RiichiView.Seat player = view.seats().get(seat);
        if (!player.occupied()) return Component.translatable("ui.mchjong.empty");
        if (player.bot() && !player.entityBot()) return Component.translatable("ui.mchjong.bot", seat + 1);
        return player.entityBot() ? Component.translatable(player.name()) : Component.literal(player.name());
    }

    public static Component playerName(TableRoomView room, int seat) {
        var player = room.seats().get(seat).participant();
        if (player.id() == null) return Component.translatable("ui.mchjong.empty");
        if (player.bot() && !player.entityBot()) return Component.translatable("ui.mchjong.bot", seat + 1);
        return player.entityBot() ? Component.translatable(player.name()) : Component.literal(player.name());
    }

    private static void elbow(GuiGraphicsExtractor graphics, SeatedTableProjection.Point point, CalloutButton button, int color) {
        int x = (int) point.x(), y = (int) point.y();
        int endX = button.getX() - 4, endY = button.getY() + button.getHeight() / 2;
        int bendX = endX - 18;
        graphics.horizontalLine(Math.min(x, bendX), Math.max(x, bendX), y, color);
        graphics.verticalLine(bendX, Math.min(y, endY), Math.max(y, endY), color);
        graphics.horizontalLine(bendX, endX, endY, color);
        graphics.fill(x - 2, y - 2, x + 2, y + 2, color);
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y(); int button = event.button();
        if (immersive()) {
            if (!insideImmersiveCanvas(mouseX, mouseY)) return handleMouseShortcut(event);
            mouseX = canvasX(mouseX);
            mouseY = canvasY(mouseY);
        }
        if (overWidget(mouseX, mouseY)) {
            if (super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(mouseX, mouseY, event.buttonInfo()), doubleClick)) return true;
            handleMouseShortcut(event);
            return true;
        }
        if (handleMouseShortcut(event)) return true;
        if (overInformation(mouseX, mouseY)) return true;
        if (button == 1) { presentation.startDrag(); return true; }
        if (super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(mouseX, mouseY, event.buttonInfo()), doubleClick)) return true;
        if (button == 0) {
            if (decision.pending() || dealing()) return true;
            updateScene();
            boolean overHand = hand != null && hand.contains(mouseX, mouseY);
            if (!overHand && openDrawer(mouseX, mouseY)) return true;
            RiichiTableScene.Piece physical = overHand ? null : pickPhysical(mouseX, mouseY);
            if (physical != null) {
                handlingDrag = view();
                physicalDrag.begin(TableHandling.context(handlingDrag), tablePoint(mouseX, mouseY));
                setFocused(null);
                return true;
            }
            int tile = pick(mouseX, mouseY);
            if (tile >= 0) clearAdvice();
            if (tile >= 0 && choosingRiichi) {
                RiichiView snapshot = view();
                int action = tileAction(snapshot, tile, RiichiAction.Type.RIICHI);
                if (action >= 0) {
                    send(snapshot, action);
                    return true;
                }
            }
            RiichiView snapshot = view();
            if (tile >= 0 && !choosingRiichi && snapshot != null
                && snapshot.autoPlay() != null && !snapshot.autoPlay().sort()) {
                handDrag = snapshot;
                handDragTile = tile;
                handDragStartX = handDragX = mouseX;
                handDragStartY = handDragY = mouseY;
                handDragMoved = false;
                selectedTile = tile;
                setFocused(null);
                rebuild();
                return true;
            }
            if (tile >= 0 && !choosingRiichi && discardFromClick(tile)) return true;
            if (tile < 0 && snapshot != null && snapshot.exitVote() == null) presentation.holdPoints(pos);
            setFocused(null);
            rebuild();
            return true;
        }
        return false;
    }

    private boolean discardFromClick(int tile) {
        RiichiView view = view();
        if (view == null) return false;
        int action = discardAction(view, tile);
        if (action < 0) return false;
        long now = Util.getMillis();
        if (TableSettings.get().discardMode == TableSettings.DiscardMode.SINGLE_CLICK
            || lastClickedTile == tile && now - lastClickAt <= 450) send(view, action);
        else {
            lastClickedTile = selectedTile = tile;
            lastClickAt = now;
            rebuild(); setFocused(null);
        }
        return true;
    }

    private static int discardAction(RiichiView view, int tile) {
        return tileAction(view, tile, RiichiAction.Type.DISCARD);
    }

    private static int tileAction(RiichiView view, int tile, RiichiAction.Type type) {
        for (int i = 0; i < view.actions().size(); i++) {
            RiichiAction candidate = view.actions().get(i);
            if (candidate.type() == type && candidate.tiles().contains(tile)) return i;
        }
        return -1;
    }
    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double mouseX = event.x(), mouseY = event.y(); int button = event.button();
        if (button == 0) presentation.releasePointHold();
        if (immersive()) {
            if (!insideImmersiveCanvas(mouseX, mouseY) && handDrag == null) return false;
            mouseX = canvasX(mouseX);
            mouseY = canvasY(mouseY);
        }
        if (button == 0 && handDrag != null) {
            RiichiView snapshot = handDrag;
            int tile = handDragTile;
            boolean moved = handDragMoved || Math.hypot(mouseX - handDragStartX, mouseY - handDragStartY) > 4;
            double startY = handDragStartY;
            handDrag = null;
            handDragTile = Tile.ABSENT;
            selectedTile = Tile.ABSENT;
            RiichiView current = view();
            if (current == null || !snapshot.tableId().equals(current.tableId()) || snapshot.decision() != current.decision()
                || current.autoPlay() == null || current.autoPlay().sort()) return true;
            if (!moved) {
                discardFromClick(tile);
            } else if (mouseY <= startY - (immersive() ? 96 : 48)) {
                int action = discardAction(current, tile);
                if (action >= 0) send(current, action);
            } else {
                int target = pick(mouseX, mouseY);
                if (target >= 0 && target != tile && minecraft.getConnection() != null) {
                    double center = hand == null ? handTileCenterX(target) : hand.centerX(target);
                    minecraft.getConnection().send(PayloadPackets.serverbound(
                        new top.skyeyefast.mchjong.network.RiichiHandOrderPayload(pos, current.tableId(),
                            current.decision(), tile, target, mouseX > center)));
                }
            }
            return true;
        }
        if (button == 0 && handlingDrag != null) {
            RiichiView snapshot = handlingDrag;
            int action = physicalDrag.release(!overWidget(mouseX, mouseY) && !overInformation(mouseX, mouseY) ? tablePoint(mouseX, mouseY) : null);
            handlingDrag = null;
            if (view() != null && snapshot.tableId().equals(view().tableId()) && snapshot.decision() == view().decision()
                && action >= 0) send(snapshot, action);
            return true;
        }
        if (presentation.releaseDrag(button, this::cancelSelection)) return true;
        return super.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(mouseX, mouseY, event.buttonInfo()));
    }
    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dx, double dy) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (immersive()) {
            if (!insideImmersiveCanvas(mouseX, mouseY) && handDrag == null) return false;
            double scale = canvas().scale();
            mouseX = canvasX(mouseX);
            mouseY = canvasY(mouseY);
            dx /= scale;
            dy /= scale;
        }
        if (button == 0 && handDrag != null) {
            handDragX = mouseX;
            handDragY = mouseY;
            handDragMoved |= Math.hypot(mouseX - handDragStartX, mouseY - handDragStartY) > 4;
            return true;
        }
        if (button == 0 && handlingDrag != null) { physicalDrag.move(tablePoint(mouseX, mouseY)); return true; }
        if (presentation.drag(button, dx, dy, MahjongUi.shiftDown())) return true;
        return super.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(mouseX, mouseY, event.buttonInfo()), dx, dy);
    }
    private boolean triggerPass(RiichiView view) {
        if (view == null || decision.pending()) return false;
        for (int i = 0; i < view.actions().size(); i++) {
            if (view.actions().get(i).type() == RiichiAction.Type.PASS) {
                send(view, i);
                return true;
            }
        }
        return false;
    }

    private boolean handleMouseShortcut(net.minecraft.client.input.MouseButtonEvent event) {
        if (getFocused() instanceof net.minecraft.client.gui.components.EditBox) return false;
        RiichiView view = view();
        if (view != null && view.exitVote() != null) return false;
        if (TableKeyMappings.matchesMouse(TableKeyMappings.TOGGLE_VIEW, event)) {
            toggleView();
            return true;
        }
        if (TableKeyMappings.matchesMouse(TableKeyMappings.PASS, event) && triggerPass(view)) return true;
        String automationKey = TableKeyMappings.automationMouseKey(event);
        return automationKey != null && automation.trigger(automationKey);
    }

    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE && handlingDrag != null) { cancelHandling(); return true; }
        if (key == InputConstants.KEY_ESCAPE && (handDrag != null || choosingRiichi || selectedTile >= 0 || showingAdvice())) {
            cancelSelection();
            return true;
        }
        if (getFocused() instanceof net.minecraft.client.gui.components.EditBox) return super.keyPressed(event);
        RiichiView view = view();
        if (view != null && view.exitVote() != null) return super.keyPressed(event);
        if (TableKeyMappings.matches(TableKeyMappings.TOGGLE_VIEW, event)) {
            toggleView();
            return true;
        }
        if (TableKeyMappings.matches(TableKeyMappings.PASS, event) && triggerPass(view)) return true;
        String automationKey = TableKeyMappings.automationKey(event);
        if (automationKey != null && automation.trigger(automationKey)) return true;
        if (view != null && view.viewerSeat() >= 0 && view.viewerSeat() < view.seats().size()
            && (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT)) {
            var handTiles = view.seats().get(view.viewerSeat()).hand();
            var candidates = choosingRiichi
                ? handTiles.stream().filter(t -> tileAction(view, t, RiichiAction.Type.RIICHI) >= 0).toList()
                : handTiles;
            if (!candidates.isEmpty() && candidates.stream().noneMatch(t -> t < 0)) {
                clearAdvice();
                selectedTile = TableKeyMappings.cycleSelection(candidates, selectedTile, key == InputConstants.KEY_RIGHT ? 1 : -1);
                setFocused(null);
                rebuild();
                return true;
            }
        }
        if (view != null && getFocused() == null && selectedTile >= 0 && !decision.pending() && !dealing()
            && (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER)) {
            clearAdvice();
            int action = choosingRiichi ? tileAction(view, selectedTile, RiichiAction.Type.RIICHI) : discardAction(view, selectedTile);
            if (action >= 0) {
                send(view, action);
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (immersive()) {
            if (!insideImmersiveCanvas(x, y)) return false;
            x = canvasX(x);
            y = canvasY(y);
        }
        if (!overWidget(x, y) && presentation.scroll(vertical, MahjongUi.shiftDown())) return true;
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    private void toggleRiichi() {
        if (decision.pending() || dealing()) return;
        if (choosingRiichi) clearAdvice();
        choosingRiichi = !choosingRiichi;
        selectedTile = lastClickedTile = Tile.ABSENT;
        rebuild();
        setFocused(null);
    }

    private SeatedTableProjection.Point actionPoint(RiichiView view, RiichiAction action) {
        if (!immersive()) return project(anchor(view, action));
        int tile = view.focus() == null ? action.tiles().isEmpty() ? Tile.ABSENT : action.tiles().getFirst() : view.focus().tile();
        if (hand != null && hand.centerX(tile) >= 0) return new SeatedTableProjection.Point(hand.centerX(tile), hand.standingTop(), 1);
        var point = board == null ? null : board.point(tile);
        return point == null ? null : new SeatedTableProjection.Point(point.x(), point.y(), 1);
    }

    private void cancelSelection() {
        clearAdvice();
        handDrag = null;
        handDragTile = Tile.ABSENT;
        handDragMoved = false;
        choosingRiichi = false;
        hints.clear();
        selectedTile = lastClickedTile = Tile.ABSENT;
        rebuild();
        setFocused(null);
    }

    private final class CalloutButton extends MahjongButton {
        final RiichiAction action;
        CalloutButton(int x, int y, int w, int h, Component label, RiichiAction action, Runnable click) {
            super(x, y, w, h, label, ignored -> click.run());
            this.action = action;
            if (action.type() == RiichiAction.Type.RON || action.type() == RiichiAction.Type.TSUMO) primary();
        }
        @Override protected void extractContents(GuiGraphicsExtractor graphics) {
            renderSurface(graphics);
            RiichiView view = view();
            float scale = TableCanvas.interfaceScale(immersive());
            int icons = view != null && TableSettings.get().actionTiles ? Math.round(actionPreviewWidth(view, action) * scale) : 0;
            // On narrow Washizu buttons the two consumed tiles distinguish calls even when the full meld cannot fit.
            if (width < icons + (font.width(getMessage()) + 16) * scale) {
                if (icons > 0 && view.washizu() != null && (action.type() == RiichiAction.Type.CHI || action.type() == RiichiAction.Type.PON)) {
                    var appearance = tileAppearance(view);
                    int labelWidth = font.width(getMessage());
                    int tileWidth = Math.clamp((int) (width / scale - labelWidth - 6) / 2, 5, 9);
                    graphics.pose().pushMatrix();
                    graphics.pose().translate(getX() + (width - (labelWidth + 2 * tileWidth + 2) * scale) / 2,
                        getY() + height / 2f);
                    graphics.pose().scale(scale, scale);
                    graphics.text(font, getMessage(), 0, -4, style().caption(), false);
                    for (int i = 0; i < 2; i++) TileGui.tile3d(graphics, action.tiles().get(i), labelWidth + 2 + i * tileWidth,
                        -Math.round(tileWidth * TileDimensions.SMALL.ratio() / 2) - 1, tileWidth, false, false, false, false, 2, facePreset(), appearance);
                    graphics.pose().popMatrix();
                    captionFits(true);
                    return;
                }
                icons = 0;
            }
            boolean caption = true;
            // Paddings are interface units, like the fit check above, so the checked caption never wraps.
            int captionWidth = Math.max(16, (int) ((width - icons) / scale - 16));
            var wrapped = font.split(getMessage(), captionWidth);
            captionFits(wrapped.size() <= 2);
            var lines = caption ? wrapped.stream().limit(2).toList() : List.<net.minecraft.util.FormattedCharSequence>of();
            graphics.pose().pushMatrix();
            graphics.pose().translate(getX() + 8 * scale, getY() + height / 2f);
            graphics.pose().scale(scale, scale);
            int y = -lines.size() * font.lineHeight / 2;
            for (var line : lines) {
                graphics.text(font, line, (captionWidth - font.width(line)) / 2,
                    y, style().caption(), false);
                y += font.lineHeight;
            }
            graphics.pose().popMatrix();
            if (icons > 0 && view != null) {
                ActionPreview preview = ActionPreview.of(view, action);
                float x = getX() + (caption ? width - icons : (width - icons) / 2) + 3 * scale;
                graphics.pose().pushMatrix();
                graphics.pose().translate(x, getY() + (height - Math.round(14 * scale)) / 2);
                graphics.pose().scale(scale, scale);
                var appearance = tileAppearance(view);
                if (preview.meld() != null) {
                    var layout = immersive()
                        ? MeldLayout.onBoard(preview.meld(), view.viewerSeat(), view.viewerSeat(), view.rules().players(),
                            top.skyeyefast.mchjong.engine.MahjongVariant.RIICHI, false)
                        : MeldLayout.of(preview.meld(), view.viewerSeat());
                    // A body strip tells glass and opaque copies apart, which separate otherwise identical Washizu mahjong calls.
                    int depth = appearance.hasGlass() && appearance.hasOpaque() ? 2 : 0;
                    TileGui.meldArtwork(graphics, layout, 0, 0, 9, depth, facePreset(), appearance, TileMesh::face);
                }
                else for (int i = 0; i < preview.tiles().size(); i++)
                    TileGui.tile(graphics, preview.tiles().get(i), i * 13, 0, 9, false, false, false, false, facePreset(), appearance);
                graphics.pose().popMatrix();
            }
        }
    }
}
