package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.item.TileFacePreset;

/**
 * Table-oriented replay viewer. The table fills the screen like a match in progress: indicators at the top left,
 * each player's plate by their side of the table, the viewpoint's hand at the foot, and one control bar above it that
 * groups the wall, the hand, the decisions and the steps. Raw recorder details are hidden behind semantic steps.
 */
public final class ReplayScreen extends Screen {
    private static final double[] SPEEDS = {0.5, 1.0, 2.0, 4.0};
    private static final int BAR = 26, ARROW = 16, BAR_PADDING = 6, GROUP_GAP = 12;
    private TileFacePreset facePreset;
    private MahjongDropdown dropdown;
    private MahjongButton faceButton;
    /** The interface over the canvas, in units of {@link TableCanvas#interfaceScale} canvas pixels. */
    private float ui = 2;
    private int uiWidth = TableCanvas.WIDTH / 2, uiHeight = TableCanvas.HEIGHT / 2;
    /** Bounds in interface units; the opposite plate stays between the indicators and toolbar. */
    private ScreenRectangle corner;
    private int topButtonsLeft;
    private final Screen parent;
    private final ReplayMatch match;
    private final TileAppearance appearance;
    private final boolean holeWall;
    private int handIndex;
    private int cursor;
    private int viewer = -1;
    private int speedIndex = 1;
    private double playbackClock;
    private boolean playing;
    private boolean roundsOpen;
    private boolean wallOpen;
    private ReplayPresentation playback;
    private TableBoard board;
    private TableHand viewerHand;
    private MahjongButton play;
    private MahjongButton speedButton;
    private MahjongButton roundButton;
    private MahjongButton previousDecision;
    private MahjongButton nextDecision;
    private RoundList rounds;
    private TableResults result;
    private TableResults.Page resultPage;
    private boolean resultExpanded = true;
    private MahjongButton showResults;
    private final java.util.List<AbstractWidget> resultControls = new ArrayList<>();
    private ReplayWallPanel wallPanel;
    private final java.util.List<AbstractWidget> playbackControls = new ArrayList<>();
    /** The control bar's groove and the step counter inside it. */
    private int barX, barY, barWidth, barHeight = BAR, stepX, stepY, stepWidth;
    protected float framePartial;

    public ReplayScreen(Screen parent, ReplayMatch match) {
        super(Component.translatable("replay.mchjong.title"));
        this.parent = parent;
        this.match = match;
        this.appearance = TileAppearance.replay(match);
        this.holeWall = match.variant() == MahjongVariant.RIICHI
            && match.payload(top.skyeyefast.mchjong.engine.RiichiReplay.class).rules().holeWall();
        this.facePreset = defaultPreset(match.variant());
        playback = ReplayPresentation.of(match, 0);
    }

    static TileFacePreset defaultPreset(MahjongVariant variant) {
        String key = variant.key();
        return switch (key) {
            case "mcr", "hong_kong", "zung_jung" -> TileFacePreset.HONG_KONG;
            case "sichuan" -> TileFacePreset.SICHUAN;
            case "taiwan" -> TileFacePreset.TAIWAN;
            default -> TileFacePreset.KANSAI;
        };
    }

    public ReplayMatch match() { return match; }
    public int cursor() { return cursor; }
    public int handIndex() { return handIndex; }
    public int viewerSeat() { return viewer; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics) {}

    private ReplayPresentation.Frame frame() { return playback.frames().get(cursor); }
    private int steps() { return playback.frames().size() - 1; }
    private boolean resultShown() { return frame().settled() && resultExpanded && !wallOpen && !roundsOpen; }

    @Override protected void init() {
        ui = TableCanvas.interfaceScale(true);
        uiWidth = (int) (TableCanvas.WIDTH / ui);
        uiHeight = (int) (TableCanvas.HEIGHT / ui);
        playbackControls.clear(); resultControls.clear();
        if (viewer < 0) viewer = localViewer();
        if (playback == null) playback = ReplayPresentation.of(match, handIndex);
        if (resultPage == null) {
            var result = playback.result();
            resultPage = result.wins().isEmpty() && !result.drawWaits().isEmpty() ? TableResults.Page.POINTS : TableResults.Page.HAND;
        }
        cursor = Math.clamp(cursor, 0, steps());
        // Keep at least the opposite portrait between the corner panel and the toolbar.
        corner = cornerBounds();
        int toolbarLeft = oppositeLeft() + TableCanvas.PORTRAIT + 4;
        int toolbarRight = ResultFrame.contentEnd(uiWidth, 1);
        int buttonSpace = Math.max(3, toolbarRight - toolbarLeft - 2 * 4);
        var pages = new java.util.ArrayList<TableResults.Page>();
        pages.add(TableResults.Page.HAND); pages.add(TableResults.Page.POINTS);
        if (playback.result().washizu() != null) pages.add(TableResults.Page.STAKES);
        if (match.complete() && handIndex + 1 == match.handCount()) pages.add(TableResults.Page.MATCH);
        if (!playback.result().payments().isEmpty()) pages.add(TableResults.Page.PAYMENTS);
        // The same Back button shares its row with the result tabs when the hand ends.
        int backWidth = Math.min(buttonSpace / 3, Math.max(uiWidth < 360 ? 40 : 56, font.width(Component.translatable("gui.back")) + 16));
        int backX = toolbarRight - backWidth, topButtonHeight = 18;
        var faceLabel = TileFacePresets.label(facePreset);
        int faceLabelWidth = font.width(faceLabel) + MahjongButton.CAPTION_PADDING + 16;
        int faceWidth = Math.clamp(faceLabelWidth + 2, 62, 110);
        var exportLabel = Component.translatable(top.skyeyefast.mchjong.engine.TenhouReplay.supports(match) ? "replay.mchjong.export" : "replay.mchjong.export_native");
        int remaining = buttonSpace - backWidth;
        int exportWidth = Math.min(font.width(exportLabel) + 20, Math.max(remaining / 2, remaining - faceWidth));
        faceWidth = Math.min(faceWidth, remaining - exportWidth);
        var frame = new ResultFrame(uiWidth, uiHeight, 1, backX).fitTabs(font, pages);
        addRenderableWidget(MahjongButton.create(Component.translatable("gui.back"), ignored -> onClose())
            .bounds(backX, frame.top(), backWidth, topButtonHeight).build());
        int exportX = backX - 4 - exportWidth;
        playbackControls.add(addRenderableWidget(MahjongButton.create(exportLabel, ignored -> export())
            .bounds(exportX, frame.top(), exportWidth, topButtonHeight).build()));
        topButtonsLeft = exportX - 4 - faceWidth;
        var faceTip = Component.translatable("replay.mchjong.face_preset");
        if (faceWidth < faceLabelWidth) faceTip.append("\n").append(faceLabel);
        dropdown = new MahjongDropdown(this, Component.translatable("replay.mchjong.face_preset"),
            () -> { if (faceButton != null) setFocused(faceButton); });
        faceButton = addRenderableWidget(MahjongButton.create(faceLabel, ignored -> openFacePresets())
            .bounds(topButtonsLeft, frame.top(), faceWidth, topButtonHeight)
            .tooltip(Tooltip.create(faceTip)).build().dropdown());
        playbackControls.add(faceButton);

        // The control bar: wall | hand | decisions | steps and speed, laid out to fit the uiWidth.
        var wallLabel = Component.translatable(holeWall ? "ui.mchjong.result_indicators" : "replay.mchjong.wall");
        int wallWidth = font.width(wallLabel) + 16;
        int roundWidth = 0;
        for (int i = 0; i < match.handCount(); i++) roundWidth = Math.max(roundWidth, font.width(roundLabel(i)) + 16);
        roundWidth = Math.clamp(roundWidth, 60, 110);
        stepWidth = font.width(Component.translatable("replay.mchjong.step", steps(), steps())) + 10;
        int speedWidth = font.width(Component.translatable("replay.mchjong.speed", "0.5")) + 12;
        int playWidth = Math.max(font.width(Component.translatable("replay.mchjong.play")), font.width(Component.translatable("replay.mchjong.pause"))) + 20;
        // Wrap only if the required controls do not fit. Give the end buttons priority over speed.
        int arrowPair = 2 * (ARROW + 2);
        int handSpan = wallWidth + GROUP_GAP + arrowPair + roundWidth;
        int playSpan = arrowPair + stepWidth + GROUP_GAP + arrowPair + playWidth + 2;
        int rowWidth = uiWidth - 16 - 2 * BAR_PADDING;
        int inlineWidth = rowWidth - handSpan - GROUP_GAP;
        boolean split = playSpan > inlineWidth;
        int room = split ? rowWidth : inlineWidth;
        boolean ends = playSpan + arrowPair <= room;
        if (ends) playSpan += arrowPair;
        boolean speed = (split || ends) && playSpan + speedWidth <= room;
        if (speed) playSpan += speedWidth;
        barWidth = 2 * BAR_PADDING + (split ? Math.max(handSpan, playSpan) : handSpan + GROUP_GAP + playSpan);
        barHeight = split ? 2 * BAR : BAR;
        barX = (uiWidth - barWidth) / 2;
        // The hand can grow taller after a kong or a viewpoint change without rebuilding the controls.
        barY = (int) (TableHand.railTop(TableCanvas.WIDTH) / ui) - barHeight - 4;
        int x = split ? barX + (barWidth - handSpan) / 2 : barX + BAR_PADDING, y = barY + (BAR - 20) / 2;
        var wallButton = addRenderableWidget(MahjongButton.create(wallLabel, ignored -> toggleWall()).bounds(x, y, wallWidth, 20).build());
        wallButton.setTooltip(Tooltip.create(holeWall
            ? TableKeyMappings.withKeyText(wallLabel, "W")
            : TableKeyMappings.withKeyText(wallLabel, "W").copy()
                .append("\n").append(Component.translatable("replay.mchjong.wall_help"))));
        playbackControls.add(wallButton);
        x += wallWidth + GROUP_GAP;
        var previousHand = addRenderableWidget(new ArrowButton(x, y, -1, 1, false, "replay.mchjong.previous_hand", "[", () -> changeHand(-1)));
        previousHand.active = handIndex > 0;
        playbackControls.add(previousHand);
        x += ARROW + 2;
        roundButton = addRenderableWidget(MahjongButton.create(roundLabel(handIndex), ignored -> toggleRounds()).bounds(x, y, roundWidth, 20).build());
        roundButton.setTooltip(Tooltip.create(TableKeyMappings.withKeyText(Component.translatable("replay.mchjong.rounds"), "R")));
        playbackControls.add(roundButton);
        x += roundWidth + 2;
        var nextHand = addRenderableWidget(new ArrowButton(x, y, 1, 1, false, "replay.mchjong.next_hand", "]", () -> changeHand(1)));
        nextHand.active = handIndex + 1 < match.handCount();
        playbackControls.add(nextHand);
        x += ARROW + GROUP_GAP;
        if (split) {
            x = barX + (barWidth - playSpan) / 2;
            y += BAR;
        }
        stepY = y + 6;
        previousDecision = addRenderableWidget(new ArrowButton(x, y, -1, 2, false, "replay.mchjong.previous_decision", ",", () -> jumpDecision(-1)));
        playbackControls.add(previousDecision);
        x += ARROW + 2;
        stepX = x;
        x += stepWidth + 2;
        nextDecision = addRenderableWidget(new ArrowButton(x, y, 1, 2, false, "replay.mchjong.next_decision", ".", () -> jumpDecision(1)));
        playbackControls.add(nextDecision);
        x += ARROW + GROUP_GAP;
        if (ends) {
            playbackControls.add(addRenderableWidget(new ArrowButton(x, y, -1, 1, true, "replay.mchjong.first_step", null, () -> seek(0))));
            x += ARROW + 2;
        }
        playbackControls.add(addRenderableWidget(new ArrowButton(x, y, -1, 1, false, "replay.mchjong.previous_step", "←", () -> seek(cursor - 1))));
        x += ARROW + 2;
        play = addRenderableWidget(MahjongButton.create(Component.empty(), ignored -> togglePlay()).bounds(x, y, playWidth, 20).build().primary());
        playbackControls.add(play);
        x += playWidth + 2;
        playbackControls.add(addRenderableWidget(new ArrowButton(x, y, 1, 1, false, "replay.mchjong.next_step", "→", () -> seek(cursor + 1))));
        x += ARROW + 2;
        if (ends) {
            playbackControls.add(addRenderableWidget(new ArrowButton(x, y, 1, 1, true, "replay.mchjong.last_step", null, () -> seek(steps()))));
            x += ARROW + 2;
        }
        speedButton = MahjongButton.create(Component.empty(), ignored -> cycleSpeed()).bounds(x, y, speedWidth, 20).build();
        if (speed) playbackControls.add(addRenderableWidget(speedButton));

        // The settlement takes the same frame as at the table, with the next hand as its primary action.
        var body = frame.body();
        int winner = result == null ? 0 : result.selectedWinner();
        result = addRenderableWidget(new TableResults(font, playback.result(), facePreset, appearance,
            body.left(), body.top(), body.width(), body.height(), winner, resultPage, 0, 1)
            .artwork(this::artwork).participantIds(seat -> match.participants().get(seat).id()));
        int tabWidth = frame.tabWidth(font, pages, 1);
        for (int i = 0; i < pages.size(); i++) { var page = pages.get(i);
            resultControls.add(addRenderableWidget(MahjongButton.create(ResultFrame.tabLabel(page), ignored -> {
                resultPage = page; resultExpanded = true; rebuildWidgets();
            }).bounds(frame.tabX(i, tabWidth), frame.tabTop(), tabWidth, frame.tabHeight()).build()
                .shortCaption(ResultFrame.shortTabLabel(page)).selected(page == resultPage)));
        }
        var calculatorLabel = Component.translatable("calculator.mchjong.open");
        var footer = frame.buttons(playback.result().wins().isEmpty() ? 0 : font.width(calculatorLabel) + 20, 0);
        var tableButton = footer.table();
        var viewTable = addRenderableWidget(MahjongButton.create(Component.translatable("ui.mchjong.view_table"), ignored -> {
            resultExpanded = false; rebuildWidgets();
        }).bounds(tableButton.left(), tableButton.top(), tableButton.width(), tableButton.height()).build());
        viewTable.setTooltip(Tooltip.create(TableKeyMappings.withKeyText(Component.translatable("ui.mchjong.view_table"), "H")));
        resultControls.add(viewTable);
        var calculator = footer.calculator();
        if (calculator != null) {
            resultControls.add(addRenderableWidget(MahjongButton.create(calculatorLabel, ignored -> {
                var inputs = top.skyeyefast.mchjong.engine.CalculatorImports.fromReplay(match, handIndex);
                if (inputs.isEmpty()) return;
                int index = result.selectedWinner();
                CalculatorScreen.open(this, inputs.get(index < inputs.size() ? index : 0));
            }).bounds(calculator.left(), calculator.top(), calculator.width(), calculator.height()).build()
                .shortCaption(Component.translatable("calculator.mchjong.open.short"))));
        }
        var primary = footer.primary();
        boolean last = handIndex + 1 >= match.handCount();
        resultControls.add(addRenderableWidget(MahjongButton.create(Component.translatable(last ? "gui.back" : "replay.mchjong.next_hand"),
            ignored -> { if (last) onClose(); else changeHand(1); })
            .bounds(primary.left(), primary.top(), primary.width(), primary.height()).build().primary()));
        // Over the table at a settled step, one button brings the settlement back.
        var resultsLabel = Component.translatable("ui.mchjong.view_results");
        int resultsWidth = font.width(resultsLabel) + 20;
        // Below export and back, so the opposite seat keeps the top middle.
        showResults = addRenderableWidget(MahjongButton.create(resultsLabel, ignored -> { resultExpanded = true; rebuildWidgets(); })
            .bounds(frame.right() - resultsWidth, frame.top() + topButtonHeight + 4, resultsWidth, 22).build());
        showResults.setTooltip(Tooltip.create(TableKeyMappings.withKeyText(resultsLabel, "H")));

        // Both overlays must fit between the toolbar and the controls, even when the controls wrap.
        int overlayTop = Math.max(corner.bottom(), frame.top() + topButtonHeight) + 2;
        int overlayBottom = barY - 4;
        int overlayHeight = Math.max(1, overlayBottom - overlayTop);
        wallPanel = addRenderableWidget(new ReplayWallPanel(font, match, playback, facePreset, appearance, holeWall, 8, overlayTop, uiWidth - 16, overlayHeight));
        int listWidth = Math.min(200, uiWidth - 28);
        int listHeight = Math.min(190, overlayHeight);
        rounds = addRenderableWidget(new RoundList(Math.clamp(roundButton.getX() + roundWidth / 2 - listWidth / 2, 8, uiWidth - 8 - listWidth),
            overlayBottom - listHeight, listWidth, listHeight));
        addWidget(dropdown);
        refresh();
    }

    private int localViewer() {
        if (minecraft != null && minecraft.player != null) {
            var id = minecraft.player.getUUID();
            for (int seat = 0; seat < match.participants().size(); seat++)
                if (match.participants().get(seat).id().equals(id)) return seat;
        }
        return 0;
    }

    /** The viewpoint's hand on the rail along the foot of the immersive table. */
    private void layoutHand() {
        var replay = frame().board().replay(viewer);
        var player = replay.seats().get(viewer);
        viewerHand = new TableHand(player.hand(), player.drawn(), player.melds(), player.norths(), viewer, replay.players(),
            TableCanvas.WIDTH, TableCanvas.HEIGHT - 30, TableHand.IMMERSIVE_TILE_WIDTH, true, match.variant(), player.exposed(),
            TableCanvas.toggleColumnRight());
    }

    private TableCanvas canvas() { return new TableCanvas(width, height, true); }

    private void layoutFrame() {
        var frame = frame();
        layoutHand();
        board = new TableBoard(frame.board().replay(viewer), 20, TableCanvas.WIDTH - 20, 68,
            Math.max(300, Math.round(barY * ui) - 12), TableCanvas.HEIGHT, true).holeWall(holeWall);
        boolean shown = resultShown();
        result.setVisible(result.active = shown);
        result.setViewer(viewer);
        for (var control : resultControls) control.setVisible(control.active = shown);
        wallPanel.show(frame);
        wallPanel.setVisible(wallPanel.active = wallOpen);
    }

    private void refresh() {
        layoutFrame();
        var playLabel = Component.translatable(playing ? "replay.mchjong.pause" : "replay.mchjong.play");
        play.setMessage(playLabel);
        play.setTooltip(Tooltip.create(TableKeyMappings.withKeyText(playLabel, "Space")));
        speedButton.setMessage(Component.literal(speedText() + "x"));
        speedButton.setTooltip(Tooltip.create(Component.translatable("replay.mchjong.speed", speedText())));
        roundButton.setMessage(roundLabel(handIndex));
        rounds.setVisible(rounds.active = roundsOpen);
        boolean shown = resultShown();
        for (var control : playbackControls) control.setVisible(!shown);
        if (shown && dropdown != null) dropdown.dismiss();
        showResults.setVisible(!wallOpen && !roundsOpen && frame().settled() && !resultExpanded);
        previousDecision.active = !wallOpen && hasDecision(-1);
        nextDecision.active = !wallOpen && hasDecision(1);
    }

    private boolean reviewable(ReplayPresentation.Decision decision) { return decision.seat() == viewer; }
    private int decisionCursor(ReplayPresentation.Decision decision) { return decision.cursor(); }

    private boolean hasDecision(int direction) {
        for (var decision : playback.decisions()) if (reviewable(decision)) {
            int target = decisionCursor(decision);
            if (direction < 0 ? target < cursor : target > cursor) return true;
        }
        return false;
    }

    private void jumpDecision(int direction) {
        int target = direction < 0 ? -1 : Integer.MAX_VALUE;
        for (var decision : playback.decisions()) if (reviewable(decision)) {
            int candidate = decisionCursor(decision);
            if (direction < 0 && candidate < cursor) target = Math.max(target, candidate);
            if (direction > 0 && candidate > cursor) target = Math.min(target, candidate);
        }
        if (target < 0 || target == Integer.MAX_VALUE) return;
        wallOpen = roundsOpen = playing = false;
        playbackClock = 0;
        cursor = target;
        refresh();
    }

    public void seek(int step) {
        playing = false;
        playbackClock = 0;
        cursor = Math.clamp(step, 0, steps());
        refresh();
    }

    private void advance() {
        if (cursor < steps()) cursor++;
        if (cursor >= steps()) playing = false;
        refresh();
    }

    private void changeHand(int offset) { changeHandTo(handIndex + offset); }

    private void changeHandTo(int index) {
        int next = Math.clamp(index, 0, match.handCount() - 1);
        if (next == handIndex && playback != null) { roundsOpen = false; refresh(); return; }
        result = null; resultPage = null; resultExpanded = true;
        handIndex = next; playback = null;
        cursor = 0;
        playing = false;
        playbackClock = 0;
        roundsOpen = false;
        wallOpen = false;
        rebuildWidgets();
    }

    private void openFacePresets() {
        if (dropdown == null || faceButton == null) return;
        if (dropdown.isVisible()) {
            dropdown.dismiss();
            return;
        }
        var choices = TileFacePresets.choices();
        var labels = choices.stream().map(TileFacePresets::label).toList();
        dropdown.open(faceButton, labels, choices.indexOf(facePreset), choice -> {
            facePreset = choices.get(choice);
            rebuildWidgets();
        }, null, 8, 4, uiHeight - 8);
    }

    @Override public void removed() {
        if (dropdown != null) dropdown.dismiss();
    }

    private void toggleRounds() {
        wallOpen = false;
        roundsOpen = !roundsOpen;
        refresh();
    }

    private void toggleWall() {
        roundsOpen = false;
        rounds.setVisible(rounds.active = false);
        wallOpen = !wallOpen;
        playing = false;
        playbackClock = 0;
        refresh();
    }

    private void cycleSpeed() {
        speedIndex = (speedIndex + 1) % SPEEDS.length;
        refresh();
    }

    private String speedText() {
        double speed = SPEEDS[speedIndex];
        return speed == Math.rint(speed) ? Integer.toString((int) speed) : String.format(Locale.ROOT, "%.1f", speed);
    }

    private void togglePlay() {
        if (cursor == steps()) cursor = 0;
        playing = !playing;
        playbackClock = 0;
        refresh();
    }

    @Override public void tick() {
        if (!playing) return;
        playbackClock += SPEEDS[speedIndex] * 0.1;
        while (playing && playbackClock >= 1) {
            playbackClock -= 1;
            advance();
        }
    }

    private void export() {
        try {
            var path = ClientReplays.export(match);
            minecraft.gui.hud.getChat().addClientSystemMessage(Component.translatable("replay.mchjong.export_path", path.toString()));
        } catch (java.io.IOException | RuntimeException failure) {
            org.slf4j.LoggerFactory.getLogger("mchjong").error("Cannot export replay {}", match.id(), failure);
            minecraft.gui.hud.getChat().addClientSystemMessage(Component.translatable("replay.mchjong.export_failed"));
        }
    }

    private Component roundLabel(int index) { return ReplayPresentation.roundLabel(match, index); }

    /**
     * The table and the hand are drawn on the immersive canvas with its perspective; the interface above them is laid
     * out in interface units and drawn at the interface scale, so both share one letterboxed transform.
     */
    @Override public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        var canvas = canvas();
        double tableX = canvas.localX(mouseX), tableY = canvas.localY(mouseY);
        int interfaceX = (int) Math.floor(tableX / ui), interfaceY = (int) Math.floor(tableY / ui);
        canvas.begin(graphics);
        try {
            graphics.fill(0, 0, TableCanvas.WIDTH, TableCanvas.HEIGHT, MahjongUi.INPUT);
            boolean shown = resultShown();
            if (!shown) {
                if (!wallOpen) {
                    var state = frame().board().replay(viewer);
                    // Keep the far hand below the toolbar without moving the replay controls or the player's hand.
                    int boardTop = ResultFrame.contentStart(ui);
                    float scale = 1 - boardTop / (float) TableCanvas.HEIGHT;
                    graphics.pose().pushMatrix();
                    graphics.pose().translate(TableCanvas.WIDTH * (1 - scale) / 2, boardTop);
                    graphics.pose().scale(scale, scale);
                    board.render(graphics, state, facePreset, Tile.ABSENT, appearance, null, null, 0, this::artwork, true);
                    graphics.pose().popMatrix();
                    renderPlayerPlates(graphics, state, tableX, tableY, mouseX, mouseY);
                }
                viewerHand.render(graphics, Tile.ABSENT, Tile.ABSENT, ignored -> 0, Tile.ABSENT, facePreset, appearance,
                    null, null, 0, this::artwork);
            }
            graphics.pose().pushMatrix();
            graphics.pose().scale(ui, ui);
            if (shown) new ResultFrame(uiWidth, uiHeight, 1).paint(graphics, resultPage);
            else {
                var current = frame();
                boolean dora = hasDora(current), deposits = hasDeposits(current);
                if (dora || deposits) {
                    var state = current.board();
                    graphics.pose().pushMatrix();
                    graphics.pose().translate(corner.left(), corner.top());
                    RiichiHud.cornerHeader(font, graphics, current.dora(), state.honba(), state.riichiSticks(),
                        dora, deposits, facePreset, appearance);
                    graphics.pose().popMatrix();
                }
                MahjongUi.groove(graphics, barX, barY, barWidth, barHeight);
                var step = Component.translatable("replay.mchjong.step", cursor, steps());
                graphics.text(font, step, stepX + (stepWidth - font.width(step)) / 2, stepY, MahjongUi.TEXT, true);
            }
            int widgetMouseX = dropdown != null && dropdown.isVisible() ? -1 : interfaceX;
            int widgetMouseY = dropdown != null && dropdown.isVisible() ? -1 : interfaceY;
            MahjongUi.withMouse(graphics, widgetMouseX, widgetMouseY, () -> super.extractRenderState(graphics));
            canvas.fixWidgetTooltip(graphics, this, mouseX, mouseY, widgetMouseX, widgetMouseY, ui);
            if (dropdown != null) MahjongUi.withMouse(graphics, interfaceX, interfaceY, () -> dropdown.extractRenderState(graphics));
            graphics.pose().popMatrix();
        } finally {
            canvas.end(graphics);
        }
    }

    private boolean hasDora(ReplayPresentation.Frame frame) {
        return match.variant() == MahjongVariant.RIICHI || !frame.dora().isEmpty();
    }

    private boolean hasDeposits(ReplayPresentation.Frame frame) {
        var state = frame.board();
        return match.variant() == MahjongVariant.RIICHI || state.honba() != 0 || state.riichiSticks() != 0;
    }

    /** Reserve the largest panel in the hand so scrubbing across a new deposit cannot move the controls. */
    private ScreenRectangle cornerBounds() {
        int width = 0, height = 0;
        for (var step : playback.frames()) {
            boolean dora = hasDora(step), deposits = hasDeposits(step);
            if (!dora && !deposits) continue;
            var board = step.board();
            width = Math.max(width, RiichiHud.cornerWidth(font, board.honba(), board.riichiSticks(), dora, deposits));
            height = Math.max(height, RiichiHud.cornerHeight(dora, deposits));
        }
        return new ScreenRectangle(4, 4, width, height);
    }

    private int oppositeLeft() { return corner.right() + (corner.width() > 0 ? 4 : 0); }

    /**
     * A player's plate on the canvas, where the immersive table places that side's seat plate. The viewpoint's plate
     * stands above the control bar, which covers the foot of the canvas, the right plate below the buttons at
     * the top right, and the opposite plate between the corner panel and those buttons.
     */
    private net.minecraft.client.gui.navigation.ScreenRectangle plate(int seat) {
        int side = TableBoard.side(seat, viewer, match.participants().size());
        var card = TableCanvas.card(side);
        return switch (side) {
            case 0 -> new net.minecraft.client.gui.navigation.ScreenRectangle(
                card.left() + Math.round((TableCanvas.PORTRAIT + 4) * ui), Math.round((barY - 4) * ui) - card.height(),
                card.width(), card.height());
            case 1 -> {
                int top = TableCanvas.labelsOnCards() ? 44 : 60;
                if (showResults.isVisible()) top = Math.max(top, showResults.getBottom() + 4);
                yield TableCanvas.sideSeat(true, Math.round(top * ui));
            }
            case 2 -> TableCanvas.oppositeSeat(Math.round(oppositeLeft() * ui), Math.round((topButtonsLeft - 4) * ui));
            default -> card;
        };
    }

    private static boolean contains(net.minecraft.client.gui.navigation.ScreenRectangle box, double x, double y) {
        return x >= box.left() && x < box.right() && y >= box.top() && y < box.bottom();
    }

    /** Player plates show the viewpoint in red and allow switching to another seat. */
    private void renderPlayerPlates(GuiGraphicsExtractor graphics, TableBoardState state, double mouseX, double mouseY,
                                    int rawMouseX, int rawMouseY) {
        var settings = TableSettings.get();
        boolean labelsOnCards = settings.panelText == TableSettings.PanelText.VIEWER;
        for (int seat = 0; seat < match.participants().size(); seat++) {
            var box = plate(seat);
            var participant = match.participants().get(seat);
            boolean own = seat == viewer, hover = contains(box, mouseX, mouseY);
            boolean opposite = TableBoard.side(seat, viewer, match.participants().size()) == 2;
            boolean turn = labelsOnCards && seat == state.turn() && settings.show(TableSettings.Information.TURN);
            Component label = labelsOnCards ? TableBoard.panelSeatLabel(state, settings, seat) : Component.empty();
            Component name = RoomMembers.name(participant.name());
            boolean shortened = TableHud.immersiveSeat(graphics, font, box, name, label, hover && !own ? MahjongUi.ACCENT : MahjongUi.TEXT,
                own, turn, opposite, (x, y, size) -> PlayerPortrait.drawReplay(graphics, participant.id(), participant.bot(), participant.name(), x, y, size));
            if (hover && (!own || shortened || holeWall)) {
                Component tip = own ? name : TableKeyMappings.withKeyText(Component.translatable("replay.mchjong.view", name), "V");
                if (holeWall) tip = tip.copy().append("\n").append(RiichiClientDefinition.washizuRole(seat));
                graphics.setTooltipForNextFrame(font, tip, rawMouseX, rawMouseY);
            }
        }
    }

    private int artwork(int tile) {
        return ClientVariantDefinitions.get(match.variant()).replayArtwork(tile);
    }

    // Pointer events reach the interface in its own coordinates and the plates in canvas coordinates.
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        var canvas = canvas();
        if (!canvas.contains(event.x(), event.y())) return false;
        double tableX = canvas.localX(event.x()), tableY = canvas.localY(event.y());
        if (dropdown != null && dropdown.isVisible()) {
            var localEvent = new net.minecraft.client.input.MouseButtonEvent(tableX / ui, tableY / ui, event.buttonInfo());
            if (dropdown.mouseClicked(localEvent, doubleClick)) return true;
            dropdown.dismiss();
            if (faceButton != null && faceButton.isMouseOver(tableX / ui, tableY / ui)) return true;
        }
        if (super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(tableX / ui, tableY / ui, event.buttonInfo()), doubleClick)) return true;
        if (event.button() == 0 && !resultShown() && !wallOpen) {
            for (int seat = 0; seat < match.participants().size(); seat++) {
                if (contains(plate(seat), tableX, tableY)) {
                    viewer = seat;
                    refresh();
                    return true;
                }
            }
        }
        return false;
    }

    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        var canvas = canvas();
        return super.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(canvas.localX(event.x()) / ui, canvas.localY(event.y()) / ui, event.buttonInfo()));
    }

    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dragX, double dragY) {
        var canvas = canvas();
        double scale = canvas.scale() * ui;
        return super.mouseDragged(new net.minecraft.client.input.MouseButtonEvent(canvas.localX(event.x()) / ui, canvas.localY(event.y()) / ui, event.buttonInfo()),
            dragX / scale, dragY / scale);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        var canvas = canvas();
        double lx = canvas.localX(mouseX) / ui, ly = canvas.localY(mouseY) / ui;
        if (dropdown != null && dropdown.mouseScrolled(lx, ly, horizontal, vertical)) return true;
        return super.mouseScrolled(lx, ly, horizontal, vertical);
    }

    @Override public void mouseMoved(double mouseX, double mouseY) {
        var canvas = canvas();
        super.mouseMoved(canvas.localX(mouseX) / ui, canvas.localY(mouseY) / ui);
    }

    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            if (dropdown != null && dropdown.dismiss()) return true;
            if (wallOpen) { toggleWall(); return true; }
            if (roundsOpen) { toggleRounds(); return true; }
            return super.keyPressed(event);
        }
        if (dropdown != null && dropdown.isVisible()) return dropdown.keyPressed(event);
        switch (key) {
            case InputConstants.KEY_SPACE -> { if (!wallOpen && !roundsOpen) { togglePlay(); return true; } }
            case InputConstants.KEY_LEFT -> {
                if (!wallOpen && !roundsOpen) {
                    if (MahjongUi.shiftDown()) jumpDecision(-1); else seek(cursor - 1);
                    return true;
                }
            }
            case InputConstants.KEY_RIGHT -> {
                if (!wallOpen && !roundsOpen) {
                    if (MahjongUi.shiftDown()) jumpDecision(1); else seek(cursor + 1);
                    return true;
                }
            }
            case InputConstants.KEY_COMMA -> { if (!wallOpen && !roundsOpen) { jumpDecision(-1); return true; } }
            case InputConstants.KEY_PERIOD -> { if (!wallOpen && !roundsOpen) { jumpDecision(1); return true; } }
            case InputConstants.KEY_LBRACKET, InputConstants.KEY_PAGEUP -> { if (handIndex > 0) { changeHand(-1); return true; } }
            case InputConstants.KEY_RBRACKET, InputConstants.KEY_PAGEDOWN -> { if (handIndex + 1 < match.handCount()) { changeHand(1); return true; } }
            case InputConstants.KEY_W -> { toggleWall(); return true; }
            case InputConstants.KEY_R -> { toggleRounds(); return true; }
            case InputConstants.KEY_H -> {
                if (frame().settled() && !wallOpen && !roundsOpen) {
                    resultExpanded = !resultExpanded;
                    rebuildWidgets();
                    return true;
                }
            }
            case InputConstants.KEY_V -> {
                if (!resultShown() && !wallOpen && !roundsOpen) {
                    viewer = (viewer + 1) % match.participants().size();
                    refresh();
                    return true;
                }
            }
            default -> {}
        }
        return super.keyPressed(event);
    }

    @Override public void onClose() { minecraft.gui.setScreen(minecraft.level == null ? null : parent); }

    /**
     * A narrow tile with a drawn arrow icon: one or two triangles pointing left or right, or one beside a bar for the
     * first and last step. Its full name is the tooltip and narration.
     */
    private static final class ArrowButton extends MahjongButton {
        private final int direction, count;
        private final boolean bar;

        ArrowButton(int x, int y, int direction, int count, boolean bar, String key, String shortcut, Runnable action) {
            super(x, y, ARROW, 20, Component.translatable(key), ignored -> action.run());
            this.direction = direction; this.count = count; this.bar = bar;
            setTooltip(Tooltip.create(TableKeyMappings.withKeyText(Component.translatable(key), shortcut)));
        }

        @Override protected void extractContents(GuiGraphicsExtractor graphics) {
            renderSurface(graphics);
            String name = bar ? direction < 0 ? "first" : "last" : (count == 2 ? "double_" : "arrow_") + (direction < 0 ? "left" : "right");
            int iconWidth = bar ? 6 : count == 2 ? 9 : 4;
            MahjongUi.icon(graphics, name, getX() + (getWidth() - iconWidth) / 2, MahjongUi.faceCenter(getY(), getHeight(), false),
                iconWidth, 7, style().caption());
        }
    }

    private final class RoundList extends AbstractWidget {
        private static final int ROW = 22;
        private int scroll;
        RoundList(int x, int y, int width, int height) {
            super(x, y, width, height, Component.translatable("replay.mchjong.rounds"));
        }

        @Override public void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
            MahjongUi.panel(graphics, getX(), getY(), width, height);
            MahjongUi.scissor(graphics, getX() + 4, getY() + 4, getX() + width - 4, getY() + height - 4);
            for (int i = 0; i < match.handCount(); i++) {
                int y = getY() + 4 + i * ROW - scroll;
                if (y + ROW < getY() || y > getY() + height) continue;
                if (i > 0) graphics.fill(getX() + 8, y, getX() + width - 8, y + 1, MahjongUi.INPUT);
                if (i == handIndex) graphics.fill(getX() + 4, y + 1, getX() + width - 4, y + ROW, MahjongUi.HOVER);
                MahjongUi.text(graphics, font, roundLabel(i), getX() + 10, y + (ROW - 8) / 2, width - 24,
                    i == handIndex ? MahjongUi.ACCENT : MahjongUi.TEXT, false, true);
            }
            graphics.disableScissor();
            int content = match.handCount() * ROW, inner = height - 8;
            if (content > inner) {
                int thumb = Math.max(14, inner * inner / content);
                MahjongUi.scrollThumb(graphics, getX() + width - 7, getY() + 4, inner, getY() + 4 + scroll * (inner - thumb) / (content - inner), thumb);
            }
        }

        @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y(); int button = event.button();
            if (button != 0 || !isMouseOver(mouseX, mouseY)) return false;
            int entry = (int) (mouseY - getY() - 4 + scroll) / ROW;
            if (entry >= 0 && entry < match.handCount()) changeHandTo(entry);
            return true;
        }

        @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
            if (!isMouseOver(mouseX, mouseY)) return false;
            scroll = Math.clamp(scroll - (int) Math.round(vertical * ROW), 0, Math.max(0, match.handCount() * ROW - (height - 8)));
            return true;
        }

        @Override protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, getMessage());
        }
    }
}
