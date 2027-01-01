package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.StringDecomposer;
import org.lwjgl.glfw.GLFW;
import top.skyeyefast.mchjong.engine.CalculatorField;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.CalculatorResult;
import top.skyeyefast.mchjong.engine.CalculatorScore;
import top.skyeyefast.mchjong.engine.CalculatorSetup;
import top.skyeyefast.mchjong.engine.CalculatorStandings;
import top.skyeyefast.mchjong.engine.FuBreakdown;
import top.skyeyefast.mchjong.engine.HandCalculator;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.HandScore;
import top.skyeyefast.mchjong.engine.HongKongDefinition;
import top.skyeyefast.mchjong.engine.HongKongHandScore;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.McrHandScore;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.NextHan;
import top.skyeyefast.mchjong.engine.RiichiCalculatorDetails;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.ScoreAnnouncements;
import top.skyeyefast.mchjong.engine.SichuanRules;
import top.skyeyefast.mchjong.engine.SichuanSettlement;
import top.skyeyefast.mchjong.engine.TaiwanGameState;
import top.skyeyefast.mchjong.engine.TaiwanHandAnalyzer;
import top.skyeyefast.mchjong.engine.TaiwanRules;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.ZungJungHandScore;
import top.skyeyefast.mchjong.item.TileData;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.network.CalculatorContext;

/**
 * The mahjong calculator: a hand entered from a palette of tiles, the circumstances of the win, and the waits or the
 * score of that hand under one variant's rules. Clicking a tile of the hand takes it back. Scoring runs off the render
 * thread because a hand with many interpretations can take longer than a frame.
 */
public final class CalculatorScreen extends Screen implements TableChildScreen {
    private static final int GAP = 6, PAD = 5, GRID_PAD = 2, HEADER_HEIGHT = 22, TOOL_HEIGHT = 18,
        SUMMARY_BAR_HEIGHT = 18, SCROLLBAR = 6, MIN_GRID_ROW = 16, MAX_GRID_ROW = 22,
        CHECK_FLOW_INSET = 6,
        MIN_FULL_TILE = 16, MAX_PALETTE_TILE = 26, MIN_PALETTE_TILE = 10, THREE_COL_MIN = 190;
    static final List<String> WINDS = List.of("east", "south", "west", "north");
    /** The last calculation, restored when the calculator next opens away from a table. */
    private static Draft last;

    private enum Target {
        HAND(null, 1), SEQUENCE(Meld.Type.SEQUENCE, 3), TRIPLET(Meld.Type.TRIPLET, 3), OPEN_KONG(Meld.Type.OPEN_QUAD, 4),
        CONCEALED_KONG(Meld.Type.CONCEALED_QUAD, 4), DORA(null, 1), URA(null, 1), NORTH(null, 1);

        final Meld.Type meld;
        final int tiles;
        Target(Meld.Type meld, int tiles) { this.meld = meld; this.tiles = tiles; }
        String key() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    /** A meld as entered; an open meld's supplier is stored relative to the owner (-1 for the player on the left). */
    private record MeldEntry(Meld.Type type, List<Integer> tiles, int called, int supplier) {}
    private record Draft(MahjongVariant variant, Object rules, Object matchRules, List<Integer> concealed, List<MeldEntry> melds,
                         Integer winning, List<Integer> dora, List<Integer> ura, List<Integer> norths, List<Integer> flowers,
                         Map<String, String> situation, Target target, List<Long> points) {}
    /** One tile of the palette: an ordinary kind, its red five, or one flower. */
    private record Entry(int kind, boolean red, int flower) {
        int tile() { return flower >= 0 ? flower : red ? Tile.id(kind, 0, true) : kind * 4; }
        boolean matches(int tile) {
            return flower >= 0 ? tile == flower : !Tile.isFlower(tile) && Tile.kind(tile) == kind && Tile.red(tile) == red;
        }
    }
    private record Hit(int x, int y, int width, int height, Runnable action, Component tooltip) {
        boolean contains(double px, double py) { return px >= x && px < x + width && py >= y && py < y + height; }
    }
    private record Group(Component caption, List<Integer> tiles, int capacity, Target target) {}
    /** Drawn label and optional value for an inline-choice cell or stepper cell in the situation grid. */
    private record GridText(int x, int y, int width, int height, Component label, int labelWidth,
                            Component value, int valueX, int valueWidth, boolean active) {}
    /** Cut-off line peeking at the bottom of a scrolling situation area: a grid cell label or a check item. */
    private record PeekItem(int x, int y, int width, int height, Component label, boolean active, Boolean checked) {}
    /** Active count row that responds to the mouse wheel. */
    private record CountRow(int x, int y, int width, int height, CalculatorField field, int value, int max) {
        boolean contains(double px, double py) { return px >= x && px < x + width && py >= y && py < y + height; }
    }
    /** A result with the Riichi details of a qualifying Riichi win, which are null otherwise. */
    private record Evaluation(CalculatorResult result, NextHan nextHan, FuBreakdown fu) {}
    private record Glyph(int codePoint, Style style) {}

    private final Screen parent;
    /** The player's hand at the table the calculator was opened from, offered again by the import button; null elsewhere. */
    private Supplier<CalculatorInput> current;
    /** Seat points at the table the calculator was opened from, offered by the standings screen; null elsewhere. */
    private Supplier<List<Long>> tablePoints;
    /** Variant of the table supplying {@link #tablePoints}, so switching variants hides stale points. */
    private MahjongVariant tableVariant;
    /** Every seat's points in wind order as edited on the standings screen; null until it first opens. */
    private List<Long> points;
    private HandCalculator calculator;
    private Object rules;
    /** Rules of the table or match the calculator was opened from, offered before the presets; null otherwise. */
    private Object matchRules;
    private CalculatorSetup setup;
    private final List<Integer> concealed = new ArrayList<>(), dora = new ArrayList<>(), ura = new ArrayList<>(),
        norths = new ArrayList<>(), flowers = new ArrayList<>();
    /** Tiles seen elsewhere at the table, such as discards; they are out of the palette and of every remaining count. */
    private final List<Integer> seen = new ArrayList<>();
    private final List<MeldEntry> melds = new ArrayList<>();
    private Integer winning;
    private final Map<String, String> situation = new HashMap<>();
    private Target target = Target.HAND;
    private CalculatorResult result;
    private NextHan nextHan;
    private FuBreakdown fu;
    private CalculatorInput evaluated;
    private int generation;
    /** Active page in compact mode; survives rebuilds and resizing while the screen stays open. */
    private boolean situationPage;
    private int situationRowFirst, maxSituationScroll, resultsScroll, maxResultsScroll, resultsContentHeight;
    private boolean draggingResults, draggingSituation;
    private final List<Hit> hits = new ArrayList<>();
    private final List<GridText> gridTexts = new ArrayList<>();
    private final List<PeekItem> gridPeekItems = new ArrayList<>();
    private final List<CountRow> countRows = new ArrayList<>();
    private final KeyedFocus focus = new KeyedFocus();

    private int panelX, panelY, panelWidth, panelHeight, left, span, titleRoom, handTop, handHeight, handTile,
        bodyTop, toolTop, areaTop, areaHeight, inputWidth, paletteTile, paletteGap, paletteHeight,
        gridX, gridY, gridWidth, gridHeight, situationTotalHeight,
        summaryBarY, resultsX, resultsWidth, resultsBoxY, resultsBoxHeight;
    private boolean bigTitle, compact, showGrid, showTiles, bonusSecondLine;

    private CalculatorScreen(Screen parent) {
        super(Component.translatable("item.mchjong.mahjong_calculator"));
        this.parent = parent;
    }

    /** Opens the calculator from the item, starting from the table's situation when the player belongs to one. */
    public static void open(CalculatorContext context) {
        open(null, context, null, null);
    }

    /** Opens the calculator from a table screen with table context and optional live hand/score suppliers. */
    public static void open(Screen parent, CalculatorContext context, Supplier<CalculatorInput> current,
                            Supplier<List<Long>> points) {
        var screen = new CalculatorScreen(parent);
        screen.current = current;
        var table = context == null ? null : context.table();
        if (table != null) {
            screen.select(table.variant(), table.rules(), true);
            screen.situation.put("seat_wind", WINDS.get(table.seatWind()));
            screen.situation.put("round_wind", WINDS.get(table.roundWind()));
            if (table.variant() == MahjongVariant.TAIWAN) {
                screen.situation.put("continuation", Integer.toString(table.honba()));
            } else {
                screen.situation.put("honba", Integer.toString(table.honba()));
                screen.situation.put("deposits", Integer.toString(table.deposits()));
            }
            screen.tablePoints = points != null ? points : table::points;
            screen.tableVariant = table.variant();
        } else if (last != null) screen.restore(last);
        else {
            var riichi = HandCalculators.get(MahjongVariant.RIICHI).orElseThrow();
            screen.select(MahjongVariant.RIICHI, riichi.presets().getFirst().rules(), false);
        }
        screen.evaluate();
        Minecraft.getInstance().setScreen(screen);
    }

    /** Opens a hand, such as a winning position from a settlement or replay; closing returns to {@code parent}. */
    public static void open(Screen parent, CalculatorInput input) { open(parent, input, null, null); }

    /**
     * Opens the player's own hand at a table; closing returns to {@code parent}. {@code current} and {@code points}
     * supply the hand and seat points as they stand later, or null when the table has none to offer.
     */
    public static void open(Screen parent, CalculatorInput input, Supplier<CalculatorInput> current,
                            Supplier<List<Long>> points) {
        var screen = new CalculatorScreen(parent);
        screen.current = current;
        screen.tablePoints = points;
        screen.tableVariant = points == null ? null : input.variant();
        screen.load(input);
        screen.evaluate();
        Minecraft.getInstance().setScreen(screen);
    }

    @Override public Screen parent() { return parent; }

    /** Replaces everything entered with {@code input}. */
    private void load(CalculatorInput input) {
        concealed.clear(); melds.clear(); dora.clear(); ura.clear(); norths.clear(); flowers.clear(); seen.clear();
        situation.clear();
        select(input.variant(), input.rules(), true);
        situation.putAll(input.situation());
        int seats = seats(), owner = owner();
        concealed.addAll(input.concealed());
        for (var meld : input.melds()) {
            int supplier = 0;
            if (!meld.closed()) {
                int rel = Math.floorMod(meld.fromSeat() - owner, seats);
                supplier = rel == 0 || rel == seats - 1 ? -1 : rel;
            }
            melds.add(new MeldEntry(meld.type(), meld.tiles(), meld.closed() ? Tile.ABSENT : meld.calledTile(), supplier));
        }
        winning = input.winningTile();
        dora.addAll(input.doraIndicators());
        ura.addAll(input.uraIndicators());
        norths.addAll(input.norths());
        flowers.addAll(input.flowers());
        seen.addAll(input.seen());
        target = Target.HAND;
        situationRowFirst = 0;
        resultsScroll = 0;
        fit();
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}

    MahjongVariant variant() { return calculator.variant(); }
    Object rules() { return rules; }
    Map<String, String> situation() { return situation; }
    List<Long> points() { return points; }
    private String variantKey() { return variant().key(); }
    int seats() { return rules instanceof RiichiRules riichi ? riichi.players() : 4; }
    List<Long> livePoints() {
        if (tableVariant != variant() || tablePoints == null) return null;
        var live = tablePoints.get();
        return live != null && live.size() == seats() ? live : null;
    }
    private TileFacePreset preset() { return preset(variant()); }
    private TileFacePreset preset(MahjongVariant variant) { return ReplayScreen.defaultPreset(variant); }
    private IntUnaryOperator artwork() { return artwork(variant()); }
    private IntUnaryOperator artwork(MahjongVariant variant) { return ClientVariantDefinitions.get(variant)::replayArtwork; }
    private float ratio() { return TileDimensions.of(variant()).ratio(); }

    /**
     * A calculator text: the variant's own wording under {@code calculator.mchjong.<variant>.*} where its terms differ,
     * otherwise the shared key.
     */
    Component text(String key, Object... arguments) {
        String specific = key.replaceFirst("^calculator\\.mchjong\\.", "calculator.mchjong." + variantKey() + ".");
        return Component.translatable(Language.getInstance().has(specific) ? specific : key, arguments);
    }

    private void select(MahjongVariant variant, Object rules, boolean fromMatch) {
        // Points of one variant mean nothing in another; a different player count is caught when the standings open.
        if (calculator != null && calculator.variant() != variant) points = null;
        calculator = HandCalculators.get(variant).orElseThrow();
        if (fromMatch) matchRules = calculator.presets().stream().anyMatch(p -> sameRules(p.rules(), rules)) ? null : rules;
        this.rules = rules;
        setup = calculator.setup(rules);
        clearResult();
        fit();
    }

    private void clearResult() {
        result = null;
        nextHan = null;
        fu = null;
        evaluated = null;
    }

    private void restore(Draft draft) {
        calculator = HandCalculators.get(draft.variant()).orElseThrow();
        matchRules = draft.matchRules();
        rules = draft.rules();
        setup = calculator.setup(rules);
        concealed.addAll(draft.concealed());
        melds.addAll(draft.melds());
        winning = draft.winning();
        dora.addAll(draft.dora());
        ura.addAll(draft.ura());
        norths.addAll(draft.norths());
        flowers.addAll(draft.flowers());
        situation.putAll(draft.situation());
        target = draft.target();
        points = draft.points() == null ? null : new ArrayList<>(draft.points());
        fit();
    }

    /** Drops what the current rules cannot hold, such as red fives without red fives or sequences in Sichuan mahjong. */
    private void fit() {
        var pool = new HashSet<>(setup.tiles());
        concealed.removeIf(tile -> !pool.contains(tile) || Tile.isFlower(tile));
        melds.removeIf(meld -> !setup.meldTypes().contains(meld.type()) || !pool.containsAll(meld.tiles()));
        dora.removeIf(tile -> !pool.contains(tile));
        ura.removeIf(tile -> !pool.contains(tile));
        norths.removeIf(tile -> !pool.contains(tile));
        if (!setup.flowersAsTiles()) flowers.clear();
        flowers.removeIf(tile -> !pool.contains(tile));
        boolean hongKongFlowerWin = variant() == HongKongDefinition.HONG_KONG
            && winning != null && Tile.isFlower(winning) && flowers.contains(winning);
        if (winning != null && (!pool.contains(winning) || Tile.isFlower(winning) && !hongKongFlowerWin)) winning = null;
        seen.removeIf(tile -> !pool.contains(tile) || Tile.isFlower(tile));
        while (dora.size() > setup.maxDoraIndicators()) dora.removeLast();
        while (ura.size() > Math.min(setup.maxUraIndicators(), dora.size())) ura.removeLast();
        while (norths.size() > setup.maxNorths()) norths.removeLast();
        while (melds.size() * 3 > setup.handSize()) melds.removeLast();
        while (handCount() > setup.handSize()) concealed.removeLast();
        if (!targets().contains(target)) target = Target.HAND;
        if (target.meld != null && handCount() + 3 > setup.handSize()) target = Target.HAND;
        if (bonusFull(target)) target = Target.HAND;
    }

    private boolean bonusFull(Target value) {
        return switch (value) {
            case DORA -> dora.size() >= setup.maxDoraIndicators();
            case URA -> ura.size() >= Math.min(setup.maxUraIndicators(), dora.size());
            case NORTH -> norths.size() >= setup.maxNorths();
            default -> false;
        };
    }

    private Draft draft() {
        return new Draft(variant(), rules, matchRules, List.copyOf(concealed), List.copyOf(melds), winning, List.copyOf(dora),
            List.copyOf(ura), List.copyOf(norths), List.copyOf(flowers), Map.copyOf(situation), target,
            points == null ? null : List.copyOf(points));
    }

    private int handCount() { return concealed.size() + 3 * melds.size(); }

    private List<Target> targets() {
        var targets = new ArrayList<Target>();
        for (var value : Target.values()) {
            boolean offered = switch (value) {
                case HAND -> true;
                case DORA -> setup.maxDoraIndicators() > 0;
                case URA -> setup.maxUraIndicators() > 0;
                case NORTH -> setup.maxNorths() > 0;
                default -> setup.meldTypes().contains(value.meld);
            };
            if (offered) targets.add(value);
        }
        return targets;
    }

    private List<Target> meldTargets() {
        var list = new ArrayList<Target>();
        for (var value : Target.values()) {
            if (value.meld != null && setup.meldTypes().contains(value.meld)) list.add(value);
        }
        return list;
    }

    /** The tiles in play, so the palette offers only unused copies. */
    private Set<Integer> used() {
        var used = new HashSet<>(concealed);
        for (var meld : melds) used.addAll(meld.tiles());
        if (winning != null) used.add(winning);
        used.addAll(dora); used.addAll(ura); used.addAll(norths); used.addAll(flowers); used.addAll(seen);
        return used;
    }

    /** Unused copies matching {@code entry}, ordinary copies first. */
    private List<Integer> free(Entry entry, Set<Integer> used) {
        return setup.tiles().stream().filter(tile -> entry.matches(tile) && !used.contains(tile)).toList();
    }

    /** Unused copies of {@code kind}, ordinary copies before the red five. */
    private List<Integer> free(int kind, Set<Integer> used) {
        return setup.tiles().stream().filter(tile -> !Tile.isFlower(tile) && Tile.kind(tile) == kind && !used.contains(tile))
            .sorted(Comparator.comparing(Tile::red)).toList();
    }

    /** The copies a click on {@code entry} would place for the current target, or null when it cannot be placed. */
    private List<Integer> placement(Entry entry, Set<Integer> used) {
        var own = free(entry, used);
        if (own.isEmpty()) return null;
        if (entry.flower() >= 0) return List.of(own.getFirst());
        int kind = entry.kind();
        var tiles = new ArrayList<Integer>();
        tiles.add(own.getFirst());
        switch (target) {
            case HAND -> { return tiles; }
            case DORA -> { return dora.size() < setup.maxDoraIndicators() ? tiles : null; }
            case URA -> { return ura.size() < Math.min(setup.maxUraIndicators(), dora.size()) ? tiles : null; }
            case NORTH -> { return kind == Tile.NORTH && norths.size() < setup.maxNorths() ? tiles : null; }
            default -> {}
        }
        if (handCount() + 3 > setup.handSize()) return null;
        if (target == Target.SEQUENCE) {
            if (kind >= 27 || kind % 9 > 6) return null;
            for (int next = kind + 1; next <= kind + 2; next++) {
                var copies = free(next, used);
                if (copies.isEmpty()) return null;
                tiles.add(copies.getFirst());
            }
            return tiles;
        }
        var others = new ArrayList<>(free(kind, used));
        others.remove(own.getFirst());
        if (others.size() < target.tiles - 1) return null;
        tiles.addAll(others.subList(0, target.tiles - 1));
        return tiles;
    }

    private void place(Entry entry) {
        var tiles = placement(entry, used());
        if (tiles == null) return;
        if (entry.flower() >= 0) {
            flowers.add(tiles.getFirst());
            flowers.sort(null);
        } else switch (target) {
            case HAND -> {
                if (handCount() < setup.handSize()) concealed.add(tiles.getFirst());
                else winning = tiles.getFirst();
            }
            case DORA -> dora.add(tiles.getFirst());
            case URA -> ura.add(tiles.getFirst());
            case NORTH -> norths.add(tiles.getFirst());
            default -> {
                melds.add(new MeldEntry(target.meld, List.copyOf(tiles),
                    target.meld == Meld.Type.CONCEALED_QUAD ? Tile.ABSENT : tiles.getFirst(),
                    target.meld == Meld.Type.CONCEALED_QUAD ? 0 : -1));
                // Each meld button adds one meld, then returns input focus to the hand.
                target = Target.HAND;
            }
        }
        changed();
    }

    private void clearHand() {
        concealed.clear(); melds.clear(); winning = null;
        dora.clear(); ura.clear(); norths.clear(); flowers.clear(); seen.clear();
        target = Target.HAND;
        resultsScroll = 0;
        changed();
    }

    private void changed() {
        if (target.meld != null && handCount() + 3 > setup.handSize()) target = Target.HAND;
        if (bonusFull(target)) target = Target.HAND;
        evaluate();
        if (minecraft != null && minecraft.screen == this) rebuildWidgets();
    }

    private List<Meld> melds(int owner) {
        int seats = seats(), left = (owner + seats - 1) % seats;
        return melds.stream().map(meld -> meld.type() == Meld.Type.CONCEALED_QUAD
            ? new Meld(meld.type(), meld.tiles(), owner, Tile.ABSENT)
            : new Meld(meld.type(), meld.tiles(),
                meld.supplier() <= 0 || meld.supplier() >= seats ? left : (owner + meld.supplier()) % seats,
                meld.called())).toList();
    }

    int owner() { return Math.max(0, WINDS.indexOf(setup.constrain(situation).values().get("seat_wind"))); }

    private CalculatorInput input() {
        return new CalculatorInput(variant(), rules, concealed, melds(owner()), winning, dora, ura, flowers, norths, situation, seen);
    }

    private void evaluate() {
        int ticket = ++generation;
        var input = input();
        var scorer = calculator;
        CompletableFuture.supplyAsync(() -> {
                var value = scorer.evaluate(input);
                return value instanceof CalculatorResult.Complete complete && complete.score().qualifies()
                    && complete.score().nativeScore() instanceof HandScore
                    ? new Evaluation(value, RiichiCalculatorDetails.nextHan(input), RiichiCalculatorDetails.fu(input))
                    : new Evaluation(value, null, null);
            }, Util.backgroundExecutor())
            .exceptionally(failure -> {
                org.slf4j.LoggerFactory.getLogger("mchjong").error("Cannot evaluate a calculator hand", failure);
                return new Evaluation(new CalculatorResult.Invalid("error"), null, null);
            })
            .thenAcceptAsync(value -> {
                if (ticket != generation) return;
                if (result == null || result.getClass() != value.result().getClass()) resultsScroll = 0;
                result = value.result();
                nextHan = value.nextHan();
                fu = value.fu();
                evaluated = input;
                if (minecraft != null && minecraft.screen == this) rebuildWidgets();
            }, Minecraft.getInstance());
    }

    // Layout and widgets.

    @Override protected void rebuildWidgets() {
        String focusedKey = focus.beforeRebuild(this);
        super.rebuildWidgets();
        focus.restore(this, focusedKey, CalculatorScreen::stepperFallback);
    }

    private void scrollSituation(int next) {
        if (next == situationRowFirst) return;
        situationRowFirst = next;
        rebuildWidgets();
    }

    private <T extends AbstractWidget> T addKeyedWidget(String key, T widget) {
        return addRenderableWidget(focus.track(key, widget));
    }

    private static String stepperFallback(String key) {
        if (key != null && key.startsWith("count:")) {
            if (key.endsWith(":-")) return key.substring(0, key.length() - 1) + "+";
            if (key.endsWith(":+")) return key.substring(0, key.length() - 1) + "-";
        }
        return null;
    }

    @Override protected void init() {
        focus.clear();
        gridTexts.clear();
        gridPeekItems.clear();
        countRows.clear();

        int margin = MahjongUi.PANEL_MARGIN;
        panelWidth = Math.min(width - 2 * margin, 720 + 2 * MahjongUi.INSET);
        panelHeight = Math.min(height - 2 * margin, 420);
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        left = panelX + MahjongUi.INSET;
        span = panelWidth - 2 * MahjongUi.INSET;

        int contentTop = panelY + MahjongUi.INSET + HEADER_HEIGHT;
        int bottom = panelY + panelHeight - MahjongUi.INSET;
        handTile = Math.clamp(span / 28, 16, 24);
        int handTileH = Math.round(handTile * ratio());
        int handDepth = Math.max(2, handTile / 8);
        int smallTile = Math.max(9, handTile * 3 / 4);
        int smallH = Math.round(smallTile * ratio());
        int smallDepth = Math.max(2, smallTile / 8);
        bonusSecondLine = !bonusGroupsFitBesideHand(smallTile);
        int singleHandH = Math.max(handTileH + handDepth + 2 * PAD + 2, smallH + 14 + PAD + 2);
        int twoLineHandH = PAD + (handTileH + handDepth + 3) + 2 + (smallH + Math.max(smallDepth, 3)) + PAD - 1;
        handHeight = bonusSecondLine ? twoLineHandH : singleHandH;
        handTop = contentTop;
        bodyTop = handTop + handHeight + GAP;
        toolTop = bodyTop;
        areaTop = toolTop + TOOL_HEIGHT + GAP;
        areaHeight = bottom - areaTop;

        compact = !fitsFullMode();
        headerControls();

        showTiles = !compact || !situationPage;
        showGrid = !compact || situationPage;

        if (showTiles) {
            toolRow();
            layoutInputAndResults();
        }
        if (showGrid) {
            if (compact) {
                summaryBarY = bottom - SUMMARY_BAR_HEIGHT;
                gridX = left;
                gridY = bodyTop;
                gridWidth = span;
                gridHeight = summaryBarY - 4 - gridY;
            }
            buildSituationGrid();
        } else {
            maxSituationScroll = 0;
        }
        if (showTiles) resultsFooterControls();
    }

    /**
     * Full mode holds the tool row, the palette at tiles at least {@link #MIN_FULL_TILE} wide, and every situation field
     * of the variant in the input area. The layout depends only on the variant's fields, their labels and the available
     * size so editing a field never switches between full mode and compact mode.
     */
    private boolean fitsFullMode() {
        int fullInputW = Math.max(paletteNaturalWidth(MIN_FULL_TILE, 2), span * 56 / 100);
        if (fullInputW < 280 || span - fullInputW - GAP < 150) return false;
        int minGridH = minSituationHeight(fullInputW);
        int minPaletteH = paletteHeight(MIN_FULL_TILE, paletteRows().size());
        return minPaletteH + GAP + minGridH <= areaHeight;
    }

    private int gridColumns(int width) {
        return (width - 2 * GRID_PAD - 2 * GAP) / 3 >= THREE_COL_MIN ? 3 : 2;
    }

    private int checkFlowWidth(int areaWidth, int scrollW) {
        return Math.max(1, areaWidth - 2 * GRID_PAD - scrollW - 2 * CHECK_FLOW_INSET);
    }

    private int minSituationHeight(int width) {
        int nonToggles = 0;
        var toggleLabels = new ArrayList<Component>();
        for (var field : setup.fields()) {
            if (field.type() == CalculatorField.Type.TOGGLE) toggleLabels.add(toggleLabel(field));
            else nonToggles++;
        }
        int cols = gridColumns(width);
        int gridRows = nonToggles == 0 ? 0 : (nonToggles + cols - 1) / cols;
        int checkLines = CheckFlow.layout(font, toggleLabels, checkFlowWidth(width, 0)).lines();
        return gridRows * MIN_GRID_ROW + checkLines * CheckFlow.LINE_HEIGHT + 2 * GRID_PAD;
    }

    private void headerControls() {
        int rowY = panelY + MahjongUi.INSET - 1, height = 18;
        var calculators = HandCalculators.all();
        var variantLabels = calculators.stream().map(c -> ClientVariantDefinitions.get(c.variant()).name()).toList();
        int variantIndex = calculators.indexOf(calculator);
        int variantWidth = font.width(variantLabels.get(variantIndex)) + 26;
        var ruleLabels = ruleLabels();
        int ruleIndex = ruleIndex();
        int rulesIdeal = font.width(ruleLabels.get(ruleIndex)) + 26;

        var tilesLabel = text("calculator.mchjong.page.tiles");
        var situationLabel = text("calculator.mchjong.page.situation");
        int tilesTabW = font.width(tilesLabel) + 12;
        int situationTabW = font.width(situationLabel) + 12;
        int tabsWidth = compact ? tilesTabW + 4 + situationTabW : 0;
        int gaps = compact ? 6 + 6 + 4 : 8 + 4;

        int fullTitle = font.width(title);
        boolean allowBig = panelHeight >= 300;
        bigTitle = allowBig && fullTitle * 2 + tabsWidth + variantWidth + rulesIdeal + gaps <= span;

        int rulesWidth;
        if (bigTitle) {
            titleRoom = fullTitle * 2;
            rulesWidth = rulesIdeal;
        } else {
            int avail = span - tabsWidth - variantWidth - gaps;
            if (fullTitle + rulesIdeal <= avail) {
                titleRoom = fullTitle;
                rulesWidth = rulesIdeal;
            } else {
                // Omit the title rather than truncating it, freeing its width and gap for the rest of the header.
                titleRoom = 0;
                int availNoTitle = span - tabsWidth - variantWidth - (compact ? 6 + 4 : 4);
                int minRules = Math.min(rulesIdeal, 52);
                rulesWidth = Math.min(rulesIdeal, Math.max(minRules, availNoTitle));
            }
        }

        if (compact) {
            int tabsX = left + (titleRoom > 0 ? titleRoom + 6 : 0);
            addKeyedWidget("page:tiles", MahjongButton.create(tilesLabel, ignored -> {
                if (!situationPage) return;
                situationPage = false;
                rebuildWidgets();
            }).bounds(tabsX, rowY, tilesTabW, height).build().selected(!situationPage));
            addKeyedWidget("page:situation", MahjongButton.create(situationLabel, ignored -> {
                if (situationPage) return;
                situationPage = true;
                rebuildWidgets();
            }).bounds(tabsX + tilesTabW + 4, rowY, situationTabW, height).build().selected(situationPage));
        }

        int rulesX = left + span - rulesWidth;
        int maxVariantW = Math.max(26, rulesX - 4 - (compact ? left + tabsWidth + 6 : left));
        variantWidth = Math.min(variantWidth, maxVariantW);
        int variantX = rulesX - 4 - variantWidth;

        addKeyedWidget("variant", MahjongButton.create(variantLabels.get(variantIndex), pressed -> MahjongDropdown.open(this,
                (MahjongButton) pressed, Component.translatable("calculator.mchjong.variant"), variantLabels, variantIndex, index -> {
                    var chosen = calculators.get(index);
                    if (chosen == calculator) return;
                    matchRules = null;
                    seen.clear();
                    situationRowFirst = 0;
                    resultsScroll = 0;
                    select(chosen.variant(), chosen.presets().getFirst().rules(), false);
                    evaluate();
                }, index -> null))
            .bounds(variantX, rowY, variantWidth, height).build().dropdown());
        addKeyedWidget("rules", MahjongButton.create(ruleLabels.get(ruleIndex), pressed -> MahjongDropdown.open(this,
                (MahjongButton) pressed, Component.translatable("calculator.mchjong.rules"), ruleLabels, ruleIndex, this::chooseRules,
                index -> null))
            .bounds(rulesX, rowY, rulesWidth, height).build().dropdown());
    }

    private void toolRow() {
        var clearFull = Component.translatable("calculator.mchjong.clear");
        var clearShort = Component.translatable("calculator.mchjong.clear.short");
        var loadFull = Component.translatable("calculator.mchjong.import_hand");
        var loadShort = Component.translatable("calculator.mchjong.import_hand.short");

        int clearFullW = font.width(clearFull) + 14;
        int clearShortW = font.width(clearShort) + 14;
        int loadFullW = current == null ? 0 : font.width(loadFull) + 14;
        int loadShortW = current == null ? 0 : font.width(loadShort) + 14;
        int actionsFullW = clearFullW + (current == null ? 0 : loadFullW + 4);
        int actionsShortW = clearShortW + (current == null ? 0 : loadShortW + 4);

        var meldsOffered = meldTargets();
        var meldLabels = meldsOffered.stream().map(t -> text("calculator.mchjong.target." + t.key())).toList();
        int[] meldWidths = new int[meldsOffered.size()];
        int meldsW = 0;
        for (int i = 0; i < meldsOffered.size(); i++) {
            meldWidths[i] = Math.max(26, font.width(meldLabels.get(i)) + 12);
            meldsW += meldWidths[i] + (i > 0 ? 4 : 0);
        }

        boolean shortActions;
        boolean collapseMelds;
        if (meldsW + 8 + actionsFullW <= span) {
            shortActions = false;
            collapseMelds = false;
        } else if (meldsW + 8 + actionsShortW <= span) {
            shortActions = true;
            collapseMelds = false;
        } else {
            shortActions = true;
            collapseMelds = true;
        }

        int clearW = shortActions ? clearShortW : clearFullW;
        int loadW = shortActions ? loadShortW : loadFullW;
        int clearX = left + span - clearW;
        int loadX = clearX - 4 - loadW;
        int actionsLeft = current != null ? loadX : clearX;

        boolean canAddMeld = handCount() + 3 <= setup.handSize();
        if (!collapseMelds) {
            int mx = left;
            for (int i = 0; i < meldsOffered.size(); i++) {
                var value = meldsOffered.get(i);
                var btn = MahjongButton.create(meldLabels.get(i), ignored -> {
                    target = target == value ? Target.HAND : value;
                    rebuildWidgets();
                }).bounds(mx, toolTop, meldWidths[i], TOOL_HEIGHT).build().selected(target == value);
                btn.active = canAddMeld || target == value;
                addKeyedWidget("meld:" + value.key(), btn);
                mx += meldWidths[i] + 4;
            }
        } else {
            var offered = targets().stream()
                .filter(t -> t == Target.HAND || t == target
                    || (t.meld != null ? canAddMeld : !bonusFull(t)))
                .toList();
            var labels = offered.stream().map(t -> text("calculator.mchjong.target." + t.key())).toList();
            var label = Component.translatable("calculator.mchjong.target");
            int index = offered.indexOf(target);
            int dropdownW = Math.max(60, actionsLeft - 8 - left);
            addKeyedWidget("target", MahjongButton.create(labels.get(index),
                    pressed -> MahjongDropdown.open(this, (MahjongButton) pressed, label, labels, index, chosen -> {
                        target = offered.get(chosen);
                        rebuildWidgets();
                    }, i -> null))
                .bounds(left, toolTop, dropdownW, TOOL_HEIGHT).build().dropdown());
        }

        if (current != null) {
            var loadBtn = MahjongButton.create(loadFull, ignored -> {
                var hand = current.get();
                if (hand == null) return;
                load(hand);
                changed();
            }).bounds(loadX, toolTop, loadW, TOOL_HEIGHT).build();
            if (shortActions) loadBtn.shortCaption(loadShort);
            addKeyedWidget("load", loadBtn);
        }

        var clearBtn = MahjongButton.create(clearFull, ignored -> clearHand())
            .bounds(clearX, toolTop, clearW, TOOL_HEIGHT).build();
        if (shortActions) clearBtn.shortCaption(clearShort);
        addKeyedWidget("clear", clearBtn);
    }

    private void layoutInputAndResults() {
        var rows = paletteRows();
        int rowCount = rows.size(), columns = hasRed() ? 10 : 9, redGap = hasRed() ? 4 : 0;
        if (!compact) {
            int targetInputW = Math.max(paletteNaturalWidth(MIN_FULL_TILE, 2), span * 56 / 100);
            int minGridH = minSituationHeight(targetInputW);
            int maxPaletteH = areaHeight - GAP - minGridH;
            int fromH = paletteTileForHeight(maxPaletteH, rowCount);
            int fromW = (targetInputW - 2 * PAD - (columns - 1) * 2 - redGap) / columns;
            paletteTile = Math.clamp(Math.min(fromH, fromW), MIN_FULL_TILE, MAX_PALETTE_TILE);
            paletteHeight = paletteHeight(paletteTile, rowCount);
            inputWidth = Math.max(paletteNaturalWidth(paletteTile, 2), targetInputW);
            paletteGap = Math.clamp((inputWidth - 2 * PAD - columns * paletteTile - redGap) / Math.max(1, columns - 1), 2, 6);

            gridX = left;
            gridY = areaTop + paletteHeight + GAP;
            gridWidth = inputWidth;
            gridHeight = areaTop + areaHeight - gridY;
        } else {
            int maxInputW = span * 55 / 100;
            int fromH = paletteTileForHeight(areaHeight, rowCount);
            int fromW = (maxInputW - 2 * PAD - (columns - 1) * 2 - redGap) / columns;
            paletteTile = Math.clamp(Math.min(fromH, fromW), MIN_PALETTE_TILE, MAX_PALETTE_TILE);
            paletteGap = 2;
            inputWidth = paletteNaturalWidth(paletteTile, paletteGap);
            paletteHeight = areaHeight;
        }
        resultsX = left + inputWidth + GAP;
        resultsWidth = span - inputWidth - GAP;
    }

    private void resultsFooterControls() {
        boolean hasDetails = result instanceof CalculatorResult.Complete complete && complete.score().qualifies() && evaluated != null;
        int btnH = areaHeight >= 180 ? 20 : 18;
        var standingsLabel = text("calculator.mchjong.standings");
        var detailsLabel = Component.translatable("calculator.mchjong.details");
        int standingsNeed = font.width(standingsLabel) + MahjongButton.CAPTION_PADDING + 4;
        int detailsNeed = font.width(detailsLabel) + MahjongButton.CAPTION_PADDING + 4;

        int footerBottom = areaTop + areaHeight;
        int footerTop;
        if (!hasDetails) {
            footerTop = footerBottom - btnH;
            addKeyedWidget("standings", MahjongButton.create(standingsLabel, ignored -> openStandings())
                .bounds(resultsX, footerTop, resultsWidth, btnH).build());
        } else if (standingsNeed + 4 + detailsNeed <= resultsWidth) {
            footerTop = footerBottom - btnH;
            int extra = resultsWidth - 4 - standingsNeed - detailsNeed;
            int sw = standingsNeed + extra / 2;
            int dw = resultsWidth - 4 - sw;
            addKeyedWidget("standings", MahjongButton.create(standingsLabel, ignored -> openStandings())
                .bounds(resultsX, footerTop, sw, btnH).build());
            addKeyedWidget("details", detailsButton(detailsLabel, resultsX + sw + 4, footerTop, dw, btnH));
        } else {
            footerTop = footerBottom - 2 * btnH - 4;
            addKeyedWidget("details", detailsButton(detailsLabel, resultsX, footerTop, resultsWidth, btnH));
            addKeyedWidget("standings", MahjongButton.create(standingsLabel, ignored -> openStandings())
                .bounds(resultsX, footerTop + btnH + 4, resultsWidth, btnH).build());
        }
        resultsBoxY = areaTop;
        resultsBoxHeight = Math.max(24, footerTop - 4 - resultsBoxY);
    }

    private MahjongButton detailsButton(Component label, int x, int y, int width, int height) {
        var score = ((CalculatorResult.Complete) result).score();
        var input = evaluated;
        var breakdown = fu;
        return MahjongButton.create(label, ignored -> {
            var details = details(input, score);
            minecraft.setScreen(new Details(this, details, breakdown == null ? null : fuDetails(details, breakdown),
                preset(input.variant()), artwork(input.variant())));
        }).bounds(x, y, width, height).build();
    }

    private void buildSituationGrid() {
        var gridFields = new ArrayList<CalculatorField>();
        var toggleFields = new ArrayList<CalculatorField>();
        for (var field : setup.fields()) {
            if (field.type() == CalculatorField.Type.TOGGLE) toggleFields.add(field);
            else gridFields.add(field);
        }
        var currentMelds = melds(owner());
        var constrained = setup.constrain(situation, currentMelds);
        int gridCols = gridColumns(gridWidth);
        int gridRows = gridFields.isEmpty() ? 0 : (gridFields.size() + gridCols - 1) / gridCols;
        int innerH = Math.max(1, gridHeight - 2 * GRID_PAD);

        var toggleLabels = toggleFields.stream().map(this::toggleLabel).toList();
        var checkFlow = CheckFlow.layout(font, toggleLabels, checkFlowWidth(gridWidth, 0));
        int minTotalH = gridRows * MIN_GRID_ROW + checkFlow.lines() * CheckFlow.LINE_HEIGHT;

        int scrollW;
        int gridRowHeight;
        if (minTotalH <= innerH) {
            scrollW = 0;
            gridRowHeight = gridRows == 0 ? MIN_GRID_ROW
                : Math.clamp((innerH - checkFlow.lines() * CheckFlow.LINE_HEIGHT) / gridRows, MIN_GRID_ROW, MAX_GRID_ROW);
            situationTotalHeight = gridRows * gridRowHeight + checkFlow.lines() * CheckFlow.LINE_HEIGHT;
            maxSituationScroll = 0;
            situationRowFirst = 0;
        } else {
            scrollW = SCROLLBAR;
            checkFlow = CheckFlow.layout(font, toggleLabels, checkFlowWidth(gridWidth, scrollW));
            gridRowHeight = MIN_GRID_ROW;
            int totalLines = gridRows + checkFlow.lines();
            situationTotalHeight = gridRows * gridRowHeight + checkFlow.lines() * CheckFlow.LINE_HEIGHT;
            int sum = 0;
            int maxFirst = Math.max(0, totalLines - 1);
            for (int line = totalLines - 1; line >= 0; line--) {
                int h = line < gridRows ? gridRowHeight : CheckFlow.LINE_HEIGHT;
                if (sum + h > innerH) break;
                sum += h;
                maxFirst = line;
            }
            maxSituationScroll = Math.max(0, maxFirst);
            situationRowFirst = Math.clamp(situationRowFirst, 0, maxSituationScroll);
        }

        int totalLines = gridRows + checkFlow.lines();
        if (totalLines == 0) return;

        int usedH = 0;
        int lastLine = situationRowFirst;
        for (int line = situationRowFirst; line < totalLines; line++) {
            int h = line < gridRows ? gridRowHeight : CheckFlow.LINE_HEIGHT;
            if (line > situationRowFirst && usedH + h > innerH) break;
            usedH += h;
            lastLine = line;
        }
        int peekLine = lastLine + 1;

        int colW = (gridWidth - 2 * GRID_PAD - scrollW - (gridCols - 1) * GAP) / gridCols;
        int flowX = gridX + GRID_PAD + CHECK_FLOW_INSET;
        int y = gridY + GRID_PAD;

        for (int line = situationRowFirst; line <= Math.min(totalLines - 1, peekLine); line++) {
            boolean peek = line == peekLine;
            if (peek && y >= gridY + gridHeight - GRID_PAD) break;
            if (line < gridRows) {
                int start = line * gridCols;
                int end = Math.min(gridFields.size(), start + gridCols);
                for (int index = start; index < end; index++) {
                    int col = index - start;
                    int cellX = gridX + GRID_PAD + col * (colW + GAP);
                    int cellW = col == gridCols - 1 ? gridWidth - 2 * GRID_PAD - scrollW - col * (colW + GAP) : colW;
                    var field = gridFields.get(index);
                    String value = constrained.values().get(field.id());
                    boolean applicable = !constrained.inapplicable().contains(field.id());
                    if (!peek) {
                        addSituationField(field, value, applicable, constrained, currentMelds, cellX, y, cellW, gridRowHeight);
                    } else {
                        var label = text("calculator.mchjong.field." + field.id());
                        boolean peekActive = field.type() == CalculatorField.Type.CHOICE
                            ? countValidOptions(field, choiceOptions(field, constrained), currentMelds) >= 2
                            : applicable;
                        gridPeekItems.add(new PeekItem(cellX, y, cellW, gridRowHeight, label, peekActive, null));
                    }
                }
                y += gridRowHeight;
            } else {
                int checkLine = line - gridRows;
                for (int i = 0; i < toggleFields.size(); i++) {
                    var place = checkFlow.items().get(i);
                    if (place.line() != checkLine) continue;
                    var field = toggleFields.get(i);
                    String id = field.id();
                    var label = toggleLabels.get(i);
                    boolean on = constrained.values().get(id).equals("true");
                    boolean applicable = !constrained.inapplicable().contains(id);
                    int itemX = flowX + place.x();
                    if (!peek) {
                        var btn = MahjongButton.create(Component.translatable("settings.mchjong.toggle", label,
                                Component.translatable(on ? "options.on" : "options.off")), ignored -> {
                                situation.put(id, Boolean.toString(!on));
                                changed();
                            }).bounds(itemX, y, place.width(), CheckFlow.LINE_HEIGHT).build().check(label, on);
                        btn.active = applicable;
                        addKeyedWidget("toggle:" + id, btn);
                    } else {
                        gridPeekItems.add(new PeekItem(itemX, y, place.width(), CheckFlow.LINE_HEIGHT, label, applicable, on));
                    }
                }
                y += CheckFlow.LINE_HEIGHT;
            }
        }
    }

    private Map<String, String> withOption(String id, String option) {
        var probe = new HashMap<>(situation);
        probe.put(id, option);
        return probe;
    }

    private static boolean seatChoiceField(String id) {
        return id.equals("discarder") || id.equals("flower_payer") || id.equals("responsible_seat");
    }

    private int tileWidth(Component label) {
        return Math.max(18, font.width(label) + MahjongButton.CAPTION_PADDING + 2);
    }

    private int maxWindTileWidth(CalculatorField field) {
        int max = 18;
        for (var opt : field.options()) {
            if (WINDS.contains(opt)) max = Math.max(max, tileWidth(option(field, opt)));
        }
        return max;
    }

    private List<String> choiceOptions(CalculatorField field, CalculatorSetup.Constrained constrained) {
        String id = field.id();
        // A seat chosen as discarder, flower payer or liable player is never the winner's own.
        String own = constrained.values().get("seat_wind");
        return !seatChoiceField(id) ? field.options() : field.options().stream()
            .filter(option -> !option.equals(own) && (id.equals("responsible_seat") || !option.equals("none"))).toList();
    }

    private int countValidOptions(CalculatorField field, List<String> options, List<Meld> currentMelds) {
        String id = field.id();
        int valid = 0;
        for (var opt : options) {
            if (!setup.constrain(withOption(id, opt), currentMelds).inapplicable().contains(id)) valid++;
        }
        return valid;
    }

    private void addSituationField(CalculatorField field, String value, boolean applicable,
                                   CalculatorSetup.Constrained constrained, List<Meld> currentMelds,
                                   int x, int y, int width, int height) {
        String id = field.id();
        var label = text("calculator.mchjong.field." + id);
        if (field.type() == CalculatorField.Type.COUNT) {
            int effectiveMax = applicable
                ? parseCount(setup.constrain(withOption(id, Integer.toString(field.max())), currentMelds).values().get(id),
                    field.min(), field.max())
                : field.max();
            int currentVal = parseCount(value, field.min(), effectiveMax);
            int btnH = Math.max(14, Math.min(height - 2, 18));
            int btnW = Math.max(15, btnH);
            int btnY = y + (height - btnH) / 2;
            var valueText = Component.literal(Integer.toString(currentVal));
            int valueW = Math.max(18, font.width(valueText) + 8);
            int plusX = x + width - 2 - btnW;
            int valueX = plusX - valueW;
            int minusX = valueX - btnW;
            int labelW = Math.max(0, minusX - (x + 8) - 4);

            var countNarration = Component.translatable("settings.mchjong.toggle", label, valueText);
            var minus = MahjongButton.create(Component.literal("-"), ignored ->
                stepCount(field, currentVal, -(MahjongUi.shiftDown() ? 10 : 1), effectiveMax))
                .bounds(minusX, btnY, btnW, btnH).build()
                .narration(CommonComponents.joinForNarration(countNarration, Component.literal("-")));
            minus.active = applicable && currentVal > field.min();
            addKeyedWidget("count:" + id + ":-", minus);

            var plus = MahjongButton.create(Component.literal("+"), ignored ->
                stepCount(field, currentVal, MahjongUi.shiftDown() ? 10 : 1, effectiveMax))
                .bounds(plusX, btnY, btnW, btnH).build()
                .narration(CommonComponents.joinForNarration(countNarration, Component.literal("+")));
            plus.active = applicable && currentVal < effectiveMax;
            addKeyedWidget("count:" + id + ":+", plus);

            gridTexts.add(new GridText(x, y, width, height, label, labelW, valueText, valueX, valueW, applicable));
            if (applicable) countRows.add(new CountRow(minusX, btnY, plusX + btnW - minusX, btnH, field, currentVal, effectiveMax));
            return;
        }

        var options = choiceOptions(field, constrained);
        boolean[] optApplicable = new boolean[options.size()];
        int validCount = 0;
        for (int i = 0; i < options.size(); i++) {
            optApplicable[i] = !setup.constrain(withOption(id, options.get(i)), currentMelds).inapplicable().contains(id);
            if (optApplicable[i]) validCount++;
        }
        boolean rowApplicable = validCount >= 2;
        var labels = options.stream().map(opt -> option(field, opt)).toList();

        if (options.size() >= 2 && options.size() <= 4) {
            boolean seatField = seatChoiceField(id);
            int maxSeatWindW = seatField ? maxWindTileWidth(field) : 0;
            int[] tileWidths = new int[options.size()];
            int totalTilesW = 0;
            for (int i = 0; i < options.size(); i++) {
                tileWidths[i] = seatField && WINDS.contains(options.get(i))
                    ? maxSeatWindW
                    : tileWidth(labels.get(i));
                totalTilesW += tileWidths[i] + (i > 0 ? 2 : 0);
            }
            int labelW = font.width(label);
            if (8 + labelW + 6 + totalTilesW + 2 <= width) {
                int btnH = Math.max(14, Math.min(height - 2, 18));
                int btnY = y + Math.max(2, (height - btnH) / 2 + 1);
                int tx = x + width - 2 - totalTilesW;
                for (int i = 0; i < options.size(); i++) {
                    int idx = i;
                    var btn = MahjongButton.create(labels.get(i), ignored -> {
                        situation.put(id, options.get(idx));
                        changed();
                    }).bounds(tx, btnY, tileWidths[i], btnH).build()
                        .selected(options.get(i).equals(value))
                        .narration(Component.translatable("settings.mchjong.toggle", label, labels.get(i)));
                    btn.active = rowApplicable && optApplicable[i];
                    addKeyedWidget("choice:" + id + ":" + options.get(i), btn);
                    tx += tileWidths[i] + 2;
                }
                gridTexts.add(new GridText(x, y, width, height, label, width - 2 - totalTilesW - 12,
                    Component.empty(), 0, 0, rowApplicable));
                return;
            }
        }

        var dropdownOptions = new ArrayList<String>();
        var dropdownLabels = new ArrayList<Component>();
        for (int i = 0; i < options.size(); i++) {
            if (optApplicable[i] || options.get(i).equals(value)) {
                dropdownOptions.add(options.get(i));
                dropdownLabels.add(labels.get(i));
            }
        }
        int index = dropdownOptions.indexOf(value);
        Component shownValue = index >= 0 ? dropdownLabels.get(index)
            : "none".equals(value) ? Component.translatable("settings.mchjong.none")
            : option(field, value);
        int dropdownSelected = Math.max(0, index);
        var dropdown = MahjongButton.create(Component.translatable("settings.mchjong.toggle", label, shownValue),
                pressed -> MahjongDropdown.open(this, (MahjongButton) pressed, label, dropdownLabels, dropdownSelected, chosen -> {
                    situation.put(id, dropdownOptions.get(chosen));
                    evaluate();
                }, i -> null))
            .bounds(x, y, width, height).build().option(label, shownValue).dropdown();
        dropdown.active = rowApplicable;
        addKeyedWidget("choice:" + id, dropdown);
    }

    private int parseCount(String value, int min, int max) {
        try {
            return (int) Math.clamp(Long.parseLong(value), min, max);
        } catch (NumberFormatException ignored) {
            return min;
        }
    }

    private boolean stepCount(CalculatorField field, int currentVal, int delta, int max) {
        int next = (int) Math.clamp((long) currentVal + delta, field.min(), max);
        if (next == currentVal) return false;
        situation.put(field.id(), Integer.toString(next));
        changed();
        return true;
    }

    /** Opens the point differences, starting from the table's points or the rules' starting points the first time. */
    private void openStandings() {
        if (points == null || points.size() != seats()) {
            var live = livePoints();
            points = live != null ? new ArrayList<>(live)
                : new ArrayList<>(Collections.nCopies(seats(), CalculatorStandings.startingPoints(variant(), rules)));
        }
        minecraft.setScreen(new CalculatorStandingsScreen(this));
    }

    private List<Component> ruleLabels() {
        var labels = new ArrayList<Component>();
        if (matchRules != null) labels.add(Component.translatable("calculator.mchjong.rules.table"));
        for (var preset : calculator.presets()) labels.add(Component.translatable(preset.translationKey()));
        return labels;
    }

    private int ruleIndex() {
        if (matchRules != null && rules == matchRules) return 0;
        int offset = matchRules == null ? 0 : 1;
        var presets = calculator.presets();
        for (int i = 0; i < presets.size(); i++) if (sameRules(presets.get(i).rules(), rules)) return i + offset;
        return 0;
    }

    /** Taiwanese rules only compare by value as their {@link TaiwanGameState.Rules} snapshot. */
    private static boolean sameRules(Object first, Object second) {
        return first instanceof TaiwanRules a && second instanceof TaiwanRules b
            ? TaiwanGameState.Rules.of(a).equals(TaiwanGameState.Rules.of(b)) : Objects.equals(first, second);
    }

    private void chooseRules(int index) {
        int offset = matchRules == null ? 0 : 1;
        rules = index < offset ? matchRules : calculator.presets().get(index - offset).rules();
        setup = calculator.setup(rules);
        situationRowFirst = 0;
        resultsScroll = 0;
        clearResult();
        fit();
        changed();
    }

    /** A win on the last tile is a single fact, but the name of its scoring pattern depends on the winning method. */
    private Component toggleLabel(CalculatorField field) {
        boolean discard = field.id().equals("last_tile") && !"self_draw".equals(situation.getOrDefault("method", "self_draw"));
        return text("calculator.mchjong.field." + field.id() + (discard ? ".discard" : ""));
    }

    private Component option(CalculatorField field, String option) {
        if (field.type() == CalculatorField.Type.COUNT) return Component.literal(option);
        if (WINDS.contains(option)) return Component.translatable("wind.mchjong." + option);
        return text("calculator.mchjong.field." + field.id() + "." + option);
    }

    // The palette.

    private List<List<Entry>> paletteRows() {
        var pool = setup.tiles();
        var rows = new ArrayList<List<Entry>>();
        for (int suit = 0; suit < 4; suit++) {
            int first = suit * 9, last = suit == 3 ? 33 : first + 8;
            var row = new ArrayList<Entry>();
            boolean any = false;
            for (int kind = first; kind <= last; kind++) {
                int k = kind;
                boolean present = pool.stream().anyMatch(t -> !Tile.isFlower(t) && Tile.kind(t) == k && !Tile.red(t));
                row.add(present ? new Entry(kind, false, -1) : null);
                any |= present;
            }
            if (suit < 3) {
                int five = first + 4;
                row.add(pool.stream().anyMatch(t -> !Tile.isFlower(t) && Tile.kind(t) == five && Tile.red(t))
                    ? new Entry(five, true, -1) : null);
            }
            if (any) rows.add(row);
        }
        if (setup.flowersAsTiles()) rows.add(pool.stream().filter(Tile::isFlower).sorted().map(t -> new Entry(-1, false, t)).toList());
        return rows;
    }

    private boolean hasRed() { return setup.tiles().stream().anyMatch(Tile::red); }

    private int paletteNaturalWidth(int tileWidth, int gap) {
        int columns = hasRed() ? 10 : 9, redGap = hasRed() ? 4 : 0;
        return 2 * PAD + columns * tileWidth + (columns - 1) * gap + redGap;
    }

    private int paletteHeight(int tileWidth, int rowCount) {
        int tileH = Math.round(tileWidth * ratio());
        int depth = Math.max(2, tileWidth / 8);
        return 2 * PAD + rowCount * (tileH + depth + 2) - 2;
    }

    private int paletteTileForHeight(int availableHeight, int rowCount) {
        for (int tile = MAX_PALETTE_TILE; tile >= MIN_PALETTE_TILE; tile--) {
            if (paletteHeight(tile, rowCount) <= availableHeight) return tile;
        }
        return MIN_PALETTE_TILE;
    }

    // Drawing.

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        hits.clear();
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        MahjongUi.panel(graphics, panelX, panelY, panelWidth, panelHeight);
        int titleTop = panelY + MahjongUi.INSET;
        if (bigTitle) {
            MahjongUi.big(graphics, font, title, left, titleTop - 1, MahjongUi.TEXT, 2, -1);
        } else if (titleRoom > 0) {
            MahjongUi.text(graphics, font, title, left, titleTop + 4, titleRoom, MahjongUi.TEXT, false, true);
        }
        renderHand(graphics, mouseX, mouseY);
        if (showTiles) {
            renderPalette(graphics, mouseX, mouseY);
            renderResults(graphics, mouseX, mouseY);
        }
        if (showGrid) {
            renderSituationGrid(graphics);
            if (compact) renderCompactSummary(graphics);
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        for (var hit : hits) if (hit.tooltip() != null && hit.contains(mouseX, mouseY)) {
            graphics.setTooltipForNextFrame(font, font.split(hit.tooltip(), Math.min(360, width - 24)), mouseX, mouseY);
            break;
        }
    }

    private Component tileName(int tile) {
        var data = Tile.isFlower(tile) ? new TileData(TileData.FIRST_FLOWER + tile - 136, TileMaterial.BONE, false)
            : new TileData(Tile.kind(tile), TileMaterial.BONE, Tile.red(tile));
        return data.label(false, preset());
    }

    private void drawTile(GuiGraphicsExtractor graphics, int tile, int x, int y, int width, boolean marked, boolean dimmed, boolean hover) {
        int depth = Math.max(2, width / 8);
        TileGui.tileArtwork(graphics, tile, x, y, width, false, false, marked, dimmed, depth, preset(), TileMaterial.BONE, null,
            TileBackPresets.DEFAULT, artwork(), TileDimensions.of(variant()));
        if (hover) graphics.fill(x + 1, y + 1, x + width - 1, y + Math.round(width * ratio()) - 1, 0x38ffffff);
    }

    /** An empty place for a tile: the deepest groove color, without an outline. */
    private void slot(GuiGraphicsExtractor graphics, int x, int y, int width) {
        graphics.fill(x, y, x + width, y + Math.round(width * ratio()), MahjongUi.INPUT);
    }

    private void focusBar(GuiGraphicsExtractor graphics, int x, int y, int width) {
        graphics.fill(x, y, x + width, y + 2, MahjongUi.BRASS);
    }

    private static boolean over(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    private List<Group> bonusGroups() {
        return bonusGroups(false);
    }

    private List<Group> bonusGroupCapacities() {
        return bonusGroups(true);
    }

    private List<Group> bonusGroups(boolean fullCapacity) {
        var groups = new ArrayList<Group>();
        if (setup.maxDoraIndicators() > 0) groups.add(new Group(text("calculator.mchjong.target.dora"), dora, setup.maxDoraIndicators(), Target.DORA));
        if (setup.maxUraIndicators() > 0) groups.add(new Group(text("calculator.mchjong.target.ura"), ura,
            fullCapacity ? setup.maxUraIndicators() : Math.min(setup.maxUraIndicators(), Math.max(1, dora.size())), Target.URA));
        if (setup.maxNorths() > 0) groups.add(new Group(text("calculator.mchjong.target.north"), norths, setup.maxNorths(), Target.NORTH));
        if (setup.flowersAsTiles()) groups.add(new Group(Component.translatable("calculator.mchjong.flowers"), flowers, 8, null));
        return groups;
    }

    private boolean bonusGroupsFitBesideHand(int smallTile) {
        var groups = bonusGroupCapacities();
        if (groups.isEmpty()) return true;
        int minHandTile = Math.min(handTile, 13);
        int availWidth = span - 2 * PAD - 2;
        int captionCap = span >= 500 ? 110 : 64;
        int bonusWidth = 0;
        for (var group : groups) {
            int tilesWidth = group.capacity() * (smallTile + 1) - 1;
            int groupWidth = Math.max(tilesWidth, Math.min(font.width(group.caption()), captionCap));
            bonusWidth += groupWidth + 10;
        }
        return handWidth(minHandTile, setup.handSize(), List.of(), 0, 0) <= availWidth - bonusWidth;
    }

    private void renderHand(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        MahjongUi.groove(graphics, left, handTop, span, handHeight);
        int small = Math.max(9, handTile * 3 / 4), smallHeight = Math.round(small * ratio());
        int right = left + span - PAD - 2;
        var groups = bonusGroups();
        if (!bonusSecondLine) {
            // Bonus tiles stand at the right in groups, each under its caption, with one empty place while there is room.
            for (int g = groups.size() - 1; g >= 0; g--) {
                var group = groups.get(g);
                int places = Math.max(1, Math.min(group.capacity(), group.tiles().size() + 1));
                int tilesWidth = places * (small + 1) - 1;
                int groupWidth = Math.max(tilesWidth, Math.min(font.width(group.caption()), span >= 500 ? 110 : 64));
                int x = right - groupWidth;
                int y = handTop + handHeight - PAD - 2 - smallHeight;
                renderBonusCaption(graphics, group, x, handTop + 3, groupWidth, handTop + 2, 10);
                renderBonusPlaces(graphics, mouseX, mouseY, group, x, y, small, smallHeight, places);
                right = x - 10;
            }
        } else if (!groups.isEmpty()) {
            int line2Y = handTop + PAD + Math.round(handTile * ratio()) + Math.max(2, handTile / 8) + 5;
            renderSecondLineBonusGroups(graphics, mouseX, mouseY, groups, left + PAD + 1, line2Y,
                right - (left + PAD + 1), small, smallHeight);
        }

        // The hand: concealed tiles in order with empty places, the winning tile apart, then the melds and any pending meld.
        int owner = owner();
        var built = melds(owner);
        var sorted = concealed.stream().sorted(Tile.ORDER).toList();
        int empty = Math.max(0, setup.handSize() - handCount());
        int pendingMeld = target.meld != null && empty >= 3 ? target.tiles : 0;
        int concealedEmpty = pendingMeld > 0 ? empty - 3 : empty;
        int tile = handTile;
        while (tile > 8 && handWidth(tile, sorted.size() + concealedEmpty, built, pendingMeld, owner) > right - left - PAD) tile--;
        int separation = Math.max(3, tile / 3), tileHeight = Math.round(tile * ratio()), depth = Math.max(2, tile / 8);
        int line1Height = bonusSecondLine
            ? Math.round(handTile * ratio()) + Math.max(2, handTile / 8) + 2
            : handHeight;
        int y = handTop + (bonusSecondLine ? PAD : 0) + (line1Height - tileHeight - depth - 2) / 2, x = left + PAD + 1;
        for (int t : sorted) {
            boolean hover = over(mouseX, mouseY, x, y, tile, tileHeight);
            drawTile(graphics, t, x, y, tile, false, false, hover);
            hits.add(new Hit(x, y, tile, tileHeight, () -> remove(concealed, t), tileName(t)));
            x += tile;
        }
        boolean canFocusHand = target != Target.HAND || compact && situationPage;
        for (int i = 0; i < concealedEmpty; i++, x += tile) {
            slot(graphics, x + 1, y, tile - 2);
            if (canFocusHand && over(mouseX, mouseY, x + 1, y, tile - 2, tileHeight))
                graphics.fill(x + 1, y, x + tile - 1, y + tileHeight, 0x24ffffff);
            if (target == Target.HAND && i == 0) focusBar(graphics, x + 1, y + tileHeight + 1, tile - 2);
            if (canFocusHand) {
                hits.add(new Hit(x + 1, y, tile - 2, tileHeight, () -> {
                    target = Target.HAND;
                    if (compact && situationPage) situationPage = false;
                    rebuildWidgets();
                }, null));
            }
        }
        x += separation;
        if (winning != null) {
            int t = winning;
            boolean hover = over(mouseX, mouseY, x, y, tile, tileHeight);
            drawTile(graphics, t, x, y, tile, true, false, hover);
            if (target == Target.HAND && empty == 0) focusBar(graphics, x + 1, y + tileHeight + depth + 1, tile - 2);
            hits.add(new Hit(x, y, tile, tileHeight, () -> { winning = null; changed(); }, tileName(t)));
        } else {
            slot(graphics, x + 1, y, tile - 2);
            if (canFocusHand && over(mouseX, mouseY, x + 1, y, tile - 2, tileHeight))
                graphics.fill(x + 1, y, x + tile - 1, y + tileHeight, 0x24ffffff);
            if (target == Target.HAND && empty == 0) focusBar(graphics, x + 1, y + tileHeight + 1, tile - 2);
            if (canFocusHand) {
                hits.add(new Hit(x + 1, y, tile - 2, tileHeight, () -> {
                    target = Target.HAND;
                    if (compact && situationPage) situationPage = false;
                    rebuildWidgets();
                }, null));
            }
        }
        x += tile;
        for (int i = 0; i < built.size(); i++) {
            x += separation;
            var layout = MeldLayout.of(built.get(i), owner, variant(), true);
            int meldWidth = TileGui.meldWidth(layout, tile);
            TileGui.meldArtwork(graphics, layout, x, y, tile, depth, preset(), TileMaterial.BONE, null, TileBackPresets.DEFAULT, artwork());
            if (over(mouseX, mouseY, x, y, meldWidth, tileHeight))
                graphics.fill(x + 1, y + 1, x + meldWidth - 1, y + tileHeight - 1, 0x38ffffff);
            var entry = melds.get(i);
            hits.add(new Hit(x, y, meldWidth, tileHeight, () -> { melds.remove(entry); changed(); }, null));
            x += meldWidth;
        }
        if (pendingMeld > 0) {
            x += separation;
            int pendingWidth = pendingMeld * tile;
            boolean hover = over(mouseX, mouseY, x, y, pendingWidth, tileHeight);
            for (int p = 0; p < pendingMeld; p++) {
                int sx = x + p * tile + 1;
                slot(graphics, sx, y, tile - 2);
                if (hover) graphics.fill(sx, y, sx + tile - 2, y + tileHeight, 0x24ffffff);
            }
            focusBar(graphics, x + 1, y + tileHeight + 1, pendingWidth - 2);
            hits.add(new Hit(x, y, pendingWidth, tileHeight, () -> {
                if (compact && situationPage) situationPage = false;
                else target = Target.HAND;
                rebuildWidgets();
            }, null));
        }
    }

    private void renderSecondLineBonusGroups(GuiGraphicsExtractor graphics, int mouseX, int mouseY, List<Group> groups,
                                             int startX, int y, int availWidth, int small, int smallHeight) {
        int[] places = new int[groups.size()];
        int[] capW = new int[groups.size()];
        int fixedWidth = 10 * (groups.size() - 1);
        int idealCapSum = 0;
        for (int g = 0; g < groups.size(); g++) {
            var group = groups.get(g);
            places[g] = Math.max(1, Math.min(group.capacity(), group.tiles().size() + 1));
            int tilesWidth = places[g] * (small + 1) - 1;
            capW[g] = font.width(group.caption());
            idealCapSum += capW[g];
            fixedWidth += tilesWidth + (capW[g] > 0 ? 4 : 0);
        }
        int captionsAvail = Math.max(0, availWidth - fixedWidth);
        if (idealCapSum > captionsAvail) {
            int excess = idealCapSum - captionsAvail;
            // Shrink only the widest captions first so shorter captions remain full whenever possible.
            while (excess > 0) {
                int max = 0;
                for (int w : capW) if (w > max) max = w;
                if (max == 0) break;
                int second = 0, count = 0;
                for (int w : capW) {
                    if (w == max) count++;
                    else if (w > second) second = w;
                }
                int drop = Math.min(max - second, (excess + count - 1) / count);
                for (int g = 0; g < capW.length && excess > 0; g++) {
                    if (capW[g] == max) {
                        int d = Math.min(drop, excess);
                        capW[g] -= d;
                        excess -= d;
                    }
                }
            }
        }
        int captionY = y + (smallHeight - 8) / 2;
        int gx = startX;
        for (int g = 0; g < groups.size(); g++) {
            var group = groups.get(g);
            if (capW[g] > 0) {
                renderBonusCaption(graphics, group, gx, captionY, capW[g], y, smallHeight);
                gx += capW[g] + 4;
            }
            renderBonusPlaces(graphics, mouseX, mouseY, group, gx, y, small, smallHeight, places[g]);
            gx += places[g] * (small + 1) - 1 + 10;
        }
    }

    private void renderBonusCaption(GuiGraphicsExtractor graphics, Group group, int x, int textY, int width, int hitY, int hitHeight) {
        if (width <= 0) return;
        var groupTarget = group.target();
        int captionColor = groupTarget != null && groupTarget == target ? MahjongUi.ACCENT : MahjongUi.MUTED;
        Component captionTip = font.width(group.caption()) > width ? group.caption() : null;
        var caption = captionTip == null ? group.caption() : groupTarget == Target.DORA ? Component.translatable("ui.mchjong.dora.short")
            : groupTarget == Target.URA ? Component.translatable("ui.mchjong.ura.short") : group.caption();
        MahjongUi.text(graphics, font, caption, x, textY, width, captionColor, false);
        boolean canTarget = groupTarget != null && (target == groupTarget || !bonusFull(groupTarget));
        if (canTarget || captionTip != null) {
            hits.add(new Hit(x, hitY, width, hitHeight, !canTarget ? null : () -> {
                if (compact && situationPage) {
                    target = groupTarget;
                    situationPage = false;
                } else {
                    target = target == groupTarget ? Target.HAND : groupTarget;
                }
                rebuildWidgets();
            }, captionTip));
        }
    }

    private void renderBonusPlaces(GuiGraphicsExtractor graphics, int mouseX, int mouseY, Group group, int x, int y,
                                   int small, int smallHeight, int places) {
        for (int i = 0; i < places; i++) {
            int tx = x + i * (small + 1);
            if (i < group.tiles().size()) {
                int tile = group.tiles().get(i);
                boolean hover = over(mouseX, mouseY, tx, y, small, smallHeight);
                drawTile(graphics, tile, tx, y, small, false, false, hover);
                var list = group.tiles();
                hits.add(new Hit(tx, y, small, smallHeight, () -> remove(list, tile), tileName(tile)));
            } else {
                slot(graphics, tx, y, small);
                if (group.target() != null) {
                    var groupTarget = group.target();
                    boolean canTarget = target == groupTarget || !bonusFull(groupTarget);
                    if (canTarget && over(mouseX, mouseY, tx, y, small, smallHeight) && (compact && situationPage || target != groupTarget))
                        graphics.fill(tx, y, tx + small, y + smallHeight, 0x24ffffff);
                    if (groupTarget == target && i == group.tiles().size())
                        focusBar(graphics, tx, y + smallHeight + 1, small);
                    if (canTarget) {
                        hits.add(new Hit(tx, y, small, smallHeight, () -> {
                            if (compact && situationPage) {
                                target = groupTarget;
                                situationPage = false;
                            } else {
                                target = target == groupTarget ? Target.HAND : groupTarget;
                            }
                            rebuildWidgets();
                        }, null));
                    }
                }
            }
        }
    }

    private int handWidth(int tile, int places, List<Meld> built, int pendingMeld, int owner) {
        int separation = Math.max(3, tile / 3);
        int width = places * tile + separation + tile;
        for (var meld : built) width += separation + TileGui.meldWidth(MeldLayout.of(meld, owner, variant(), true), tile);
        if (pendingMeld > 0) width += separation + pendingMeld * tile;
        return width;
    }

    private void remove(List<Integer> tiles, int tile) {
        tiles.remove(Integer.valueOf(tile));
        if (tiles == dora) while (ura.size() > dora.size()) ura.removeLast();
        if (tiles == flowers && winning != null && winning == tile) winning = null;
        changed();
    }

    private void renderPalette(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        MahjongUi.groove(graphics, left, areaTop, inputWidth, paletteHeight);
        var rows = paletteRows();
        var used = used();
        int columns = hasRed() ? 10 : 9, redGap = hasRed() ? 4 : 0;
        int contentW = columns * paletteTile + (columns - 1) * paletteGap + redGap;
        int startX = left + (inputWidth - contentW) / 2;
        int tileHeight = Math.round(paletteTile * ratio()), depth = Math.max(2, paletteTile / 8);
        int step = tileHeight + depth + 2;
        int top = areaTop + (paletteHeight - (rows.size() * step - 2)) / 2;
        for (int r = 0; r < rows.size(); r++) {
            var row = rows.get(r);
            int y = top + r * step;
            for (int c = 0; c < row.size(); c++) {
                var entry = row.get(c);
                if (entry == null) continue;
                int x = startX + c * (paletteTile + paletteGap) + (c == 9 ? redGap : 0);
                boolean possible = placement(entry, used) != null;
                boolean hover = possible && over(mouseX, mouseY, x, y, paletteTile, tileHeight);
                drawTile(graphics, entry.tile(), x, y, paletteTile, false, !possible, hover);
                hits.add(new Hit(x, y, paletteTile, tileHeight, possible ? () -> place(entry) : null, tileName(entry.tile())));
            }
        }
    }

    private void renderSituationGrid(GuiGraphicsExtractor graphics) {
        MahjongUi.groove(graphics, gridX, gridY, gridWidth, gridHeight);
        for (var text : gridTexts) {
            int labelColor = text.active() ? MahjongUi.TEXT : MahjongUi.DISABLED;
            int ty = text.y() + (text.height() - 8) / 2;
            graphics.fill(text.x() + 4, text.y() + text.height() - 1, text.x() + text.width() - 4, text.y() + text.height(), MahjongUi.INPUT);
            MahjongUi.text(graphics, font, text.label(), text.x() + 8, ty, text.labelWidth(), labelColor, false, true);
            if (font.width(text.label()) > text.labelWidth() && text.labelWidth() > 0)
                hits.add(new Hit(text.x() + 8, text.y(), text.labelWidth(), text.height(), null, text.label()));
            if (!text.value().getString().isEmpty())
                MahjongUi.text(graphics, font, text.value(), text.valueX(), ty, text.valueWidth(), labelColor, true, true);
        }
        if (maxSituationScroll > 0) {
            if (!gridPeekItems.isEmpty()) {
                MahjongUi.scissor(graphics, gridX + 1, gridY + 1, gridX + gridWidth - SCROLLBAR - 1, gridY + gridHeight - 1);
                for (var peek : gridPeekItems) {
                    int ty = peek.y() + (peek.height() - 8) / 2;
                    int color = peek.active() ? MahjongUi.MUTED : MahjongUi.DISABLED;
                    if (peek.checked() != null) {
                        int cy = peek.y() + (peek.height() - 10) / 2;
                        MahjongButton.checkbox(graphics, peek.x() + MahjongButton.CHECK_PAD, cy, peek.checked(), peek.active());
                        MahjongUi.text(graphics, font, peek.label(), peek.x() + MahjongButton.CHECK_PAD + 14, ty,
                            Math.max(0, peek.width() - MahjongButton.CHECK_OVERHEAD), color, false, true);
                    } else {
                        MahjongUi.text(graphics, font, peek.label(), peek.x() + 8, ty, Math.max(0, peek.width() - 8), color, false, true);
                    }
                }
                graphics.disableScissor();
            }
            int trackY = gridY + GRID_PAD, trackH = Math.max(12, gridHeight - 2 * GRID_PAD);
            int thumbH = situationThumbHeight(trackH);
            int thumbY = trackY + situationRowFirst * (trackH - thumbH) / maxSituationScroll;
            MahjongUi.scrollThumb(graphics, gridX + gridWidth - 4, trackY, trackH, thumbY, thumbH);
        }
    }

    private int situationThumbHeight(int trackH) {
        return Math.min(trackH, Math.max(12, trackH * Math.max(1, gridHeight - 2 * GRID_PAD) / Math.max(1, situationTotalHeight)));
    }

    private void renderCompactSummary(GuiGraphicsExtractor graphics) {
        MahjongUi.groove(graphics, left, summaryBarY, span, SUMMARY_BAR_HEIGHT);
        int x = left + 6, y = summaryBarY + (SUMMARY_BAR_HEIGHT - 8) / 2, w = span - 12;
        switch (result) {
            case null -> {}
            case CalculatorResult.Invalid invalid -> drawSummaryLine(graphics, invalidText(invalid), x, y, w, MahjongUi.NEGATIVE);
            case CalculatorResult.Incomplete ignored -> drawSummaryLine(graphics,
                text("calculator.mchjong.incomplete", Math.max(1, setup.handSize() - handCount())), x, y, w, MahjongUi.MUTED);
            case CalculatorResult.NotReady progress -> drawSummaryPair(graphics, state(progress.shanten()), effective(progress.effective()), x, y, w);
            case CalculatorResult.NotWinning choices when choices.discards().isEmpty() ->
                drawSummaryLine(graphics, text("calculator.mchjong.not_winning"), x, y, w, MahjongUi.NEGATIVE);
            case CalculatorResult.NotWinning choices -> drawSummaryPair(graphics, text("calculator.mchjong.discards"),
                text("calculator.mchjong.discards.best", state(choices.discards().getFirst().shanten())), x, y, w);
            case CalculatorResult.Ready ready -> {
                int total = ready.waits().stream().mapToInt(CalculatorResult.Wait::remaining).sum();
                drawSummaryLine(graphics, waits(ready.waits().size(), total), x, y, w, MahjongUi.ACCENT);
            }
            case CalculatorResult.Complete complete -> {
                var score = complete.score();
                var headline = headline(score.nativeScore());
                int minW = font.width("…");
                if (!score.qualifies()) {
                    var unqualified = text("calculator.mchjong.unqualified");
                    boolean incomplete = false;
                    int cx = x;
                    if (headline != null) {
                        int hw = font.width(headline);
                        if (hw <= w) {
                            graphics.text(font, headline, cx, y, MahjongUi.MUTED, true);
                            cx += hw + 10;
                        } else {
                            if (w >= minW) MahjongUi.text(graphics, font, headline, cx, y, w, MahjongUi.MUTED, false, true);
                            cx = x + w;
                            incomplete = true;
                        }
                    }
                    int rem = x + w - cx;
                    if (rem >= minW) {
                        MahjongUi.text(graphics, font, unqualified, cx, y, rem, MahjongUi.NEGATIVE, false, true);
                        if (font.width(unqualified) > rem) incomplete = true;
                    } else {
                        incomplete = true;
                    }
                    if (incomplete) {
                        var full = headline != null ? headline.copy().append("  ").append(unqualified) : unqualified;
                        hits.add(new Hit(left, summaryBarY, span, SUMMARY_BAR_HEIGHT, null, full));
                    }
                } else {
                    var grade = score.nativeScore() instanceof HandScore riichi
                        ? TableResultState.riichiGrade(riichi, owner() == 0) : Component.empty();
                    var description = Component.empty();
                    if (headline != null) description.append(headline);
                    if (!grade.getString().isEmpty()) {
                        if (headline != null) description.append("  ");
                        description.append(grade.copy().withColor(MahjongUi.ACCENT));
                    }

                    long gain = score.winnerGain();
                    var gainLabel = Component.literal((gain > 0 ? "+" : "") + gain);
                    int gainW = font.width(gainLabel);
                    if (gainW <= w) MahjongUi.delta(graphics, font, gain, x, y, 1, -1);
                    else if (w >= minW) MahjongUi.text(graphics, font, gainLabel, x, y, w, MahjongUi.TEXT, false, true);
                    int rest = w - gainW - 8;
                    if (rest >= minW) MahjongUi.text(graphics, font, description, x + gainW + 8, y, rest, MahjongUi.TEXT, false, true);
                    boolean clipped = !description.getString().isEmpty() && (rest < minW || font.width(description) > rest);
                    if (gainW > w || clipped) {
                        var full = gainLabel.copy();
                        if (!description.getString().isEmpty()) full.append("  ").append(description);
                        hits.add(new Hit(left, summaryBarY, span, SUMMARY_BAR_HEIGHT, null, full));
                    }
                }
            }
        }
    }

    private void drawSummaryLine(GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int color) {
        if (width >= font.width("…")) MahjongUi.text(graphics, font, text, x, y, width, color, false, true);
        if (font.width(text) > width) hits.add(new Hit(left, summaryBarY, span, SUMMARY_BAR_HEIGHT, null, text));
    }

    private void drawSummaryPair(GuiGraphicsExtractor graphics, Component first, Component second, int x, int y, int width) {
        int minW = font.width("…");
        int shift = font.width(first) + 10;
        if (shift + minW <= width) {
            graphics.text(font, first, x, y, MahjongUi.ACCENT, true);
            int rem = width - shift;
            MahjongUi.text(graphics, font, second, x + shift, y, rem, MahjongUi.MUTED, false, true);
            if (font.width(second) > rem) {
                hits.add(new Hit(left, summaryBarY, span, SUMMARY_BAR_HEIGHT, null, first.copy().append("  ").append(second)));
            }
        } else {
            if (width >= minW) MahjongUi.text(graphics, font, first, x, y, width, MahjongUi.ACCENT, false, true);
            hits.add(new Hit(left, summaryBarY, span, SUMMARY_BAR_HEIGHT, null, first.copy().append("  ").append(second)));
        }
    }

    private Component invalidText(CalculatorResult.Invalid invalid) {
        return text(switch (invalid.reason()) {
            case "void_suit", "flower_event" -> "calculator.mchjong.invalid." + invalid.reason();
            default -> "calculator.mchjong.invalid";
        });
    }

    // Results column.

    private void renderResults(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        MahjongUi.groove(graphics, resultsX, resultsBoxY, resultsWidth, resultsBoxHeight);
        int innerX = resultsX + PAD, innerY = resultsBoxY + PAD;
        int innerH = Math.max(1, resultsBoxHeight - 2 * PAD);
        int innerW = Math.max(1, resultsWidth - 2 * PAD);

        int measured = measureResults(innerW, innerH);
        if (measured > innerH) {
            innerW = Math.max(1, resultsWidth - 2 * PAD - SCROLLBAR);
            measured = measureResults(innerW, innerH);
        }
        resultsContentHeight = measured;
        maxResultsScroll = Math.max(0, resultsContentHeight - innerH);
        resultsScroll = Math.clamp(resultsScroll, 0, maxResultsScroll);

        int clipTop = resultsBoxY + 1, clipBottom = resultsBoxY + resultsBoxHeight - 1;
        int clipRight = resultsX + resultsWidth - (maxResultsScroll > 0 ? SCROLLBAR : 1);
        MahjongUi.scissor(graphics, resultsX + 1, clipTop, clipRight, clipBottom);
        drawResultsContent(graphics, innerX, innerY - resultsScroll, innerW, innerH, clipTop, clipBottom, mouseX, mouseY);
        graphics.disableScissor();

        if (maxResultsScroll > 0) {
            int trackY = resultsBoxY + 3, trackH = Math.max(12, resultsBoxHeight - 6);
            int thumbH = Math.max(12, trackH * innerH / resultsContentHeight);
            int thumbY = trackY + resultsScroll * (trackH - thumbH) / maxResultsScroll;
            MahjongUi.scrollThumb(graphics, resultsX + resultsWidth - 4, trackY, trackH, thumbY, thumbH);
        }
    }

    private int measureResults(int width, int viewportH) {
        return drawResultsContent(null, 0, 0, width, viewportH, 0, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE);
    }

    /** Draws (when {@code graphics != null}) and returns the height of the results column content. */
    private int drawResultsContent(GuiGraphicsExtractor graphics, int x, int startY, int width, int viewportH,
                                   int clipTop, int clipBottom, int mouseX, int mouseY) {
        return switch (result) {
            case null -> 0;
            case CalculatorResult.Invalid invalid -> drawWrapped(graphics, invalidText(invalid), x, startY, width, MahjongUi.NEGATIVE) - startY;
            case CalculatorResult.Incomplete ignored -> drawWrapped(graphics,
                text("calculator.mchjong.incomplete", Math.max(1, setup.handSize() - handCount())), x, startY, width, MahjongUi.MUTED) - startY;
            case CalculatorResult.NotReady progress -> drawNotReady(graphics, progress, x, startY, width, clipTop, clipBottom, mouseX, mouseY) - startY;
            case CalculatorResult.NotWinning choices when choices.discards().isEmpty() ->
                drawWrapped(graphics, text("calculator.mchjong.not_winning"), x, startY, width, MahjongUi.NEGATIVE) - startY;
            case CalculatorResult.NotWinning choices -> drawDiscards(graphics, choices, x, startY, width, clipTop, clipBottom, mouseX, mouseY) - startY;
            case CalculatorResult.Ready ready -> drawWaits(graphics, ready, x, startY, width, clipTop, clipBottom, mouseX, mouseY) - startY;
            case CalculatorResult.Complete complete -> drawScore(graphics, complete.score(), x, startY, width, viewportH, clipTop, clipBottom) - startY;
        };
    }

    private int drawWrapped(GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int color) {
        List<FormattedCharSequence> lines = splitPreservingNumbers(text, Math.max(20, width));
        for (var line : lines) {
            if (graphics != null) graphics.text(font, line, x, y, color, true);
            y += 10;
        }
        return y;
    }

    private List<FormattedCharSequence> splitPreservingNumbers(Component text, int maxWidth) {
        var glyphs = new ArrayList<Glyph>();
        text.visit((style, part) -> {
            StringDecomposer.iterateFormatted(part, style, (index, resolved, codePoint) -> {
                glyphs.add(new Glyph(codePoint, resolved));
                return true;
            });
            return Optional.empty();
        }, Style.EMPTY);
        if (glyphs.isEmpty()) return List.of();

        var lines = new ArrayList<FormattedCharSequence>();
        int pos = 0, n = glyphs.size();
        while (pos < n) {
            var rawLines = font.split(subText(glyphs, pos), maxWidth);
            if (rawLines.size() <= 1) {
                if (!rawLines.isEmpty()) lines.add(rawLines.getFirst());
                break;
            }
            int firstLen = codePointCount(rawLines.getFirst());
            int end = pos + firstLen;
            if (end > pos && end < n
                    && isNumberPart(glyphs.get(end - 1).codePoint())
                    && isNumberPart(glyphs.get(end).codePoint())) {
                int runStart = end - 1;
                while (runStart > pos && isNumberPart(glyphs.get(runStart - 1).codePoint())) runStart--;
                int runEnd = end + 1;
                while (runEnd < n && isNumberPart(glyphs.get(runEnd).codePoint())) runEnd++;
                if (hasDigit(glyphs, runStart, runEnd)) {
                    if (runStart > pos) {
                        lines.add(sliceGlyphs(glyphs, pos, runStart));
                        pos = runStart;
                    } else {
                        lines.add(sliceGlyphs(glyphs, pos, runEnd));
                        pos = runEnd;
                        while (pos < n && glyphs.get(pos).codePoint() == ' ') pos++;
                    }
                    continue;
                }
            }
            lines.add(rawLines.getFirst());
            int nextPos = advanceAfterSplit(glyphs, end, rawLines.get(1));
            pos = nextPos > pos ? nextPos : pos + 1;
        }
        return lines;
    }

    private static FormattedText subText(List<Glyph> glyphs, int start) {
        return new FormattedText() {
            @Override public <T> Optional<T> visit(ContentConsumer<T> consumer) {
                var sb = new StringBuilder();
                for (int i = start; i < glyphs.size(); i++) sb.appendCodePoint(glyphs.get(i).codePoint());
                return consumer.accept(sb.toString());
            }

            @Override public <T> Optional<T> visit(StyledContentConsumer<T> consumer, Style base) {
                int i = start;
                while (i < glyphs.size()) {
                    var style = glyphs.get(i).style();
                    var sb = new StringBuilder();
                    while (i < glyphs.size() && Objects.equals(glyphs.get(i).style(), style)) {
                        sb.appendCodePoint(glyphs.get(i).codePoint());
                        i++;
                    }
                    var out = consumer.accept(style, sb.toString());
                    if (out.isPresent()) return out;
                }
                return Optional.empty();
            }
        };
    }

    private static FormattedCharSequence sliceGlyphs(List<Glyph> glyphs, int start, int end) {
        return sink -> {
            for (int i = start; i < end; i++) {
                var glyph = glyphs.get(i);
                if (!sink.accept(i - start, glyph.style(), glyph.codePoint())) return false;
            }
            return true;
        };
    }

    private static int codePointCount(FormattedCharSequence line) {
        int[] count = {0};
        line.accept((index, style, codePoint) -> {
            count[0]++;
            return true;
        });
        return count[0];
    }

    private static int advanceAfterSplit(List<Glyph> glyphs, int end, FormattedCharSequence nextLine) {
        int n = glyphs.size();
        if (end < n && glyphs.get(end).codePoint() == '\n') return end + 1;
        var leading = new boolean[] {true};
        int[] nextLeadingSpaces = {0};
        nextLine.accept((index, style, codePoint) -> {
            if (leading[0] && codePoint == ' ') {
                nextLeadingSpaces[0]++;
                return true;
            }
            leading[0] = false;
            return false;
        });
        int totalSpaces = 0;
        while (end + totalSpaces < n && glyphs.get(end + totalSpaces).codePoint() == ' ') totalSpaces++;
        return end + Math.max(0, totalSpaces - nextLeadingSpaces[0]);
    }

    private static boolean isNumberPart(int cp) {
        return Character.isDigit(cp) || cp == '+' || cp == '-' || cp == ',' || cp == '.';
    }

    private static boolean hasDigit(List<Glyph> glyphs, int start, int end) {
        for (int i = start; i < end; i++) if (Character.isDigit(glyphs.get(i).codePoint())) return true;
        return false;
    }

    private int drawWaits(GuiGraphicsExtractor graphics, CalculatorResult.Ready ready, int x, int y, int width,
                          int clipTop, int clipBottom, int mouseX, int mouseY) {
        var waits = ready.waits();
        int total = waits.stream().mapToInt(CalculatorResult.Wait::remaining).sum();
        y = drawWrapped(graphics, waits(waits.size(), total), x, y, width, MahjongUi.ACCENT) + 2;

        var used = used();
        var definition = ClientVariantDefinitions.get(variant());
        int tileW = width >= 180 ? 16 : 14;
        int tileH = Math.round(tileW * ratio()), depth = Math.max(2, tileW / 8);
        int rowH = Math.max(tileH + depth + 4, 24);
        int countW = font.width("4") + 5;

        var discardMethod = definition.discardWin();
        var selfDrawMethod = definition.selfDraw();
        for (var wait : waits) {
            var copies = free(wait.kind(), used);
            int shown = copies.isEmpty() ? wait.kind() * 4 : copies.getFirst();
            var discardValue = waitValue(wait.discardWin());
            var selfDrawValue = waitValue(wait.selfDraw());
            boolean clickable = !copies.isEmpty();
            boolean insideClip = mouseY >= clipTop && mouseY < clipBottom;
            boolean hover = clickable && insideClip && over(mouseX, mouseY, x, y, width, rowH);
            if (graphics != null) {
                if (hover) graphics.fill(x, y, x + width, y + rowH - 1, MahjongUi.HOVER);
                graphics.fill(x + 2, y + rowH - 1, x + width - 2, y + rowH, MahjongUi.INPUT);
                int ty = y + (rowH - tileH - depth) / 2;
                drawTile(graphics, shown, x + 2, ty, tileW, false, wait.remaining() == 0, hover);
                int countX = x + 2 + tileW + 3;
                graphics.text(font, Integer.toString(wait.remaining()), countX, y + (rowH - 8) / 2,
                    wait.remaining() == 0 ? MahjongUi.NEGATIVE : MahjongUi.TEXT, true);
                int textX = countX + countW;
                int textW = Math.max(0, x + width - textX - 2);
                int topLineY = y + (rowH - 18) / 2;
                boolean discardClipped = drawWaitLine(graphics, discardMethod, discardValue, textX, topLineY, textW,
                    wait.discardWin() != null ? MahjongUi.TEXT : MahjongUi.MUTED);
                boolean selfDrawClipped = drawWaitLine(graphics, selfDrawMethod, selfDrawValue, textX, topLineY + 10, textW,
                    wait.selfDraw() != null ? MahjongUi.TEXT : MahjongUi.MUTED);
                var tip = discardClipped || selfDrawClipped
                    ? tileName(shown).copy().append("\n")
                        .append(text("calculator.mchjong.wait.line", discardMethod, discardValue)).append("\n")
                        .append(text("calculator.mchjong.wait.line", selfDrawMethod, selfDrawValue))
                    : tileName(shown);
                addClippedHit(x, y, width, rowH, clipTop, clipBottom, clickable ? () -> {
                    winning = copies.getFirst();
                    changed();
                } : null, tip);
            }
            y += rowH;
        }
        return y;
    }

    private int drawNotReady(GuiGraphicsExtractor graphics, CalculatorResult.NotReady progress, int x, int y, int width,
                             int clipTop, int clipBottom, int mouseX, int mouseY) {
        y = drawWrapped(graphics, state(progress.shanten()), x, y, width, MahjongUi.ACCENT);
        y = drawWrapped(graphics, effective(progress.effective()), x, y, width, MahjongUi.MUTED) + 4;
        var used = used();
        int tileW = 14, tileH = Math.round(tileW * ratio()), depth = Math.max(2, tileW / 8);
        int countW = font.width("4") + 3;
        int cellW = tileW + 2 + countW + 4;
        int cellH = tileH + depth + 4;
        int perRow = Math.max(1, (width + 4) / cellW);
        int col = 0;
        boolean insideClip = mouseY >= clipTop && mouseY < clipBottom;

        for (var tile : progress.effective()) {
            if (col >= perRow) { col = 0; y += cellH; }
            int cx = x + col * cellW;
            var copies = free(tile.kind(), used);
            int shown = copies.isEmpty() ? tile.kind() * 4 : copies.getFirst();
            boolean clickable = !copies.isEmpty();
            boolean hover = clickable && insideClip && over(mouseX, mouseY, cx, y, cellW - 4, tileH + depth);
            if (graphics != null) {
                drawTile(graphics, shown, cx, y, tileW, false, tile.remaining() == 0, hover);
                graphics.text(font, Integer.toString(tile.remaining()), cx + tileW + 2, y + tileH - 8,
                    tile.remaining() == 0 ? MahjongUi.NEGATIVE : MahjongUi.TEXT, true);
                addClippedHit(cx, y, cellW - 4, tileH + depth, clipTop, clipBottom, clickable ? () -> {
                    winning = copies.getFirst();
                    changed();
                } : null, tileName(shown));
            }
            col++;
        }
        return progress.effective().isEmpty() ? y : y + cellH;
    }

    private int drawDiscards(GuiGraphicsExtractor graphics, CalculatorResult.NotWinning choices, int x, int y, int width,
                             int clipTop, int clipBottom, int mouseX, int mouseY) {
        var discards = choices.discards();
        int best = discards.getFirst().shanten();
        y = drawWrapped(graphics, text("calculator.mchjong.discards"), x, y, width, MahjongUi.ACCENT);
        y = drawWrapped(graphics, text("calculator.mchjong.discards.best", state(best)), x, y, width, MahjongUi.MUTED) + 2;

        var held = new ArrayList<>(evaluated.concealed());
        if (evaluated.winningTile() != null) held.add(evaluated.winningTile());
        int tileW = width >= 180 ? 16 : 14;
        int tileH = Math.round(tileW * ratio()), depth = Math.max(2, tileW / 8);
        int rowH = Math.max(tileH + depth + 4, 24);
        boolean insideClip = mouseY >= clipTop && mouseY < clipBottom;

        for (var choice : discards) {
            int tile = held.stream().filter(t -> Tile.kind(t) == choice.kind()).min(Comparator.comparing(Tile::red)).orElseThrow();
            int count = choice.effective().stream().mapToInt(CalculatorResult.Effective::remaining).sum();
            boolean dimmed = choice.shanten() > best;
            var stateLine = state(choice.shanten());
            var summaryLine = choice.shanten() == 0
                ? waits(choice.effective().size(), count)
                : effective(choice.effective());
            boolean hover = insideClip && over(mouseX, mouseY, x, y, width, rowH);
            if (graphics != null) {
                if (hover) graphics.fill(x, y, x + width, y + rowH - 1, MahjongUi.HOVER);
                graphics.fill(x + 2, y + rowH - 1, x + width - 2, y + rowH, MahjongUi.INPUT);
                drawTile(graphics, tile, x + 2, y + (rowH - tileH - depth) / 2, tileW, false, dimmed, hover);
                int textX = x + 2 + tileW + 5;
                int textW = Math.max(0, x + width - textX - 2);
                int topLineY = y + (rowH - 18) / 2;
                MahjongUi.text(graphics, font, stateLine, textX, topLineY, textW, dimmed ? MahjongUi.MUTED : MahjongUi.ACCENT, false, true);
                MahjongUi.text(graphics, font, summaryLine, textX, topLineY + 10, textW, dimmed ? MahjongUi.DISABLED : MahjongUi.TEXT, false, true);
                boolean truncated = font.width(stateLine) > textW || font.width(summaryLine) > textW;
                var tip = text("calculator.mchjong.discard", tileName(tile)).copy();
                if (truncated) tip.append("\n").append(stateLine).append("\n").append(summaryLine);
                addClippedHit(x, y, width, rowH, clipTop, clipBottom, () -> discard(tile), tip);
            }
            y += rowH;
        }
        return y;
    }

    private int drawScore(GuiGraphicsExtractor graphics, CalculatorScore score, int x, int y, int width, int viewportH,
                          int clipTop, int clipBottom) {
        var headline = headline(score.nativeScore());
        if (!score.qualifies()) {
            if (headline != null) {
                if (font.width(headline) > width) {
                    y = drawWrapped(graphics, headline, x, y, width, MahjongUi.MUTED) + 2;
                } else {
                    int scale = font.width(headline) * 2 <= width ? 2 : 1;
                    if (graphics != null) MahjongUi.big(graphics, font, headline, x, y, MahjongUi.MUTED, scale, -1);
                    y += scale * 8 + 4;
                }
            }
            return drawWrapped(graphics, text("calculator.mchjong.unqualified"), x, y, width, MahjongUi.NEGATIVE);
        }

        String gainText = (score.winnerGain() > 0 ? "+" : "") + score.winnerGain();
        int gainScale = font.width(gainText) * 2 <= width && viewportH >= 96 ? 2 : 1;
        if (graphics != null) MahjongUi.delta(graphics, font, score.winnerGain(), x, y, gainScale, -1);
        y += gainScale * 8 + 4;

        var grade = score.nativeScore() instanceof HandScore riichi
            ? TableResultState.riichiGrade(riichi, owner() == 0) : Component.empty();
        boolean hasGrade = !grade.getString().isEmpty();

        if (headline != null) {
            if (font.width(headline) > width) {
                y = drawWrapped(graphics, headline, x, y, width, MahjongUi.TEXT) + 2;
            } else {
                int headScale = font.width(headline) * 2 <= width ? 2 : 1;
                int headW = MahjongUi.big(graphics, font, headline, x, y, MahjongUi.TEXT, headScale, -1);
                if (hasGrade && headW + 8 + font.width(grade) <= width) {
                    if (graphics != null) graphics.text(font, grade, x + headW + 8, y + (headScale == 2 ? 6 : 0), MahjongUi.ACCENT, true);
                    hasGrade = false;
                }
                y += headScale * 8 + 4;
            }
        }
        if (hasGrade) {
            y = drawWrapped(graphics, grade, x, y, width, MahjongUi.ACCENT) + 2;
        }

        if (nextHan != null) {
            var limit = nextHan.limit() == null ? Component.translatable("ui.mchjong.han_fu", nextHan.han(), nextHan.fu())
                : Component.translatable(ScoreAnnouncements.SUBTITLES.get(nextHan.limit()));
            var next = Component.translatable("calculator.mchjong.next_han", limit, nextHan.gain());
            y = drawWrapped(graphics, next, x, y, width, MahjongUi.MUTED) + 2;
        }

        if (graphics != null) graphics.fill(x, y, x + width, y + 1, MahjongUi.INPUT);
        y += 5;

        int owner = owner();
        int seatStep = viewportH >= 110 ? 12 : 10;
        for (int seat = 0; seat < score.deltas().size(); seat++) {
            var name = Component.translatable("calculator.mchjong.seat", Component.translatable("wind.mchjong." + WINDS.get(seat)));
            int deltaW = MahjongUi.delta(null, font, score.deltas().get(seat), 0, 0, 1, 1);
            int nameW = Math.max(0, width - deltaW - 4);
            if (graphics != null) {
                MahjongUi.text(graphics, font, name, x, y, nameW, seat == owner ? MahjongUi.ACCENT : MahjongUi.MUTED, false, true);
                if (font.width(name) > nameW && nameW > 0) addClippedHit(x, y, nameW, 10, clipTop, clipBottom, null, name);
                MahjongUi.delta(graphics, font, score.deltas().get(seat), x + width, y, 1, 1);
            }
            y += seat == score.deltas().size() - 1 ? 9 : seatStep;
        }
        return y;
    }

    private void addClippedHit(int x, int y, int width, int height, int clipTop, int clipBottom, Runnable action, Component tooltip) {
        int top = Math.max(y, clipTop);
        int bottom = Math.min(y + height, clipBottom);
        if (bottom > top) hits.add(new Hit(x, top, width, bottom - top, action, tooltip));
    }

    /** A ready hand or the distance from one, in the variant's words. */
    private Component state(int shanten) {
        return shanten == 0 ? text("calculator.mchjong.ready")
            : text("calculator.mchjong.shanten." + (shanten == 1 ? "one" : "other"), shanten);
    }

    private Component waits(int kinds, int remaining) {
        return text("calculator.mchjong.waits." + (kinds == 1 ? "one" : "other"), kinds, remaining);
    }

    private Component effective(List<CalculatorResult.Effective> effective) {
        int kinds = effective.size();
        return text("calculator.mchjong.effective." + (kinds == 1 ? "one" : "other"),
            kinds, effective.stream().mapToInt(CalculatorResult.Effective::remaining).sum());
    }

    /** Discards {@code tile}: it joins the tiles seen elsewhere, and a winning tile kept instead joins the hand. */
    private void discard(int tile) {
        if (winning != null && winning == tile) winning = null;
        else if (concealed.contains(tile)) {
            concealed.remove(Integer.valueOf(tile));
            if (winning != null) concealed.add(winning);
            winning = null;
        } else return;
        seen.add(tile);
        changed();
    }

    private boolean drawWaitLine(GuiGraphicsExtractor graphics, Component method, Component value, int x, int y, int width, int color) {
        int rawValueW = font.width(value);
        int valueW = Math.max(0, Math.min(width, rawValueW));
        int methodW = Math.max(0, width - valueW - 4);
        MahjongUi.text(graphics, font, method, x, y, methodW, color, false, true);
        MahjongUi.text(graphics, font, value, x + width - valueW, y, valueW, color, false, true);
        return font.width(method) > methodW || rawValueW > valueW;
    }

    /** The winner's gain as a bare signed number, as the seat rows under the score show it. */
    private Component waitValue(CalculatorScore score) {
        if (score == null) return text("calculator.mchjong.wait.no_win");
        long gain = score.winnerGain();
        return Component.literal(gain > 0 ? "+" + gain : Long.toString(gain));
    }

    /** The hand's value in the variant's own unit, or null when the scorer kept no score. */
    private Component headline(Object score) {
        return switch (score) {
            case HandScore riichi when riichi.yakuman() == 0 -> TableResultState.riichiSubtotal(riichi);
            case McrHandScore mcr -> McrTableAdapter.total(mcr);
            case SichuanSettlement.Score sichuan -> SichuanTableAdapter.total(sichuan);
            case TaiwanHandAnalyzer.Score taiwan -> Component.translatable("taiwan.mchjong.tai", taiwan.getTai());
            case TaiwanHandAnalyzer.FlowerScore flower -> Component.translatable("taiwan.mchjong.tai", flower.getTai());
            case HongKongHandScore hongKong -> HongKongTableAdapter.faan(hongKong.faan());
            case ZungJungHandScore zungJung -> ZungJungTableAdapter.points(zungJung.points());
            case null, default -> null;
        };
    }

    // The scoring details reuse the settlement's receipt.

    private TableResultState details(CalculatorInput input, CalculatorScore score) {
        var inputSetup = HandCalculators.get(input.variant()).orElseThrow().setup(input.rules());
        var facts = inputSetup.constrain(input.situation(), input.melds()).values();
        int winner = Math.max(0, WINDS.indexOf(facts.get("seat_wind")));
        int supplier = WINDS.indexOf(facts.get("discarder"));
        String method = facts.get("method");
        int seats = input.rules() instanceof RiichiRules riichi ? riichi.players() : 4;
        var names = new ArrayList<Component>();
        for (int seat = 0; seat < seats; seat++)
            names.add(Component.translatable("calculator.mchjong.seat", Component.translatable("wind.mchjong." + WINDS.get(seat))));
        var hand = new ArrayList<>(input.concealed().stream().sorted(Tile.ORDER).toList());
        int tile = input.winningTile() == null ? Tile.ABSENT : input.winningTile();
        if (tile >= 0 && !Tile.isFlower(tile)) hand.add(tile);
        var seatList = new ArrayList<TableResultState.Seat>();
        for (int seat = 0; seat < seats; seat++) {
            boolean own = seat == winner;
            seatList.add(new TableResultState.Seat(0, own ? hand : List.of(), own ? input.melds() : List.of(), own, names.get(seat),
                false, false, false, Component.empty(), input.variant()));
        }
        Component source = score.nativeScore() instanceof HongKongHandScore faan && faan.shape() == null
            ? Component.translatable("hong_kong.mchjong.action.flower_win")
            : source(input.variant(), method, supplier >= 0 ? names.get(supplier) : Component.empty());
        List<TableResultState.Row> rows;
        Component grade = Component.empty();
        List<Integer> indicators = List.of(), uraIndicators = List.of();
        List<Component> notes = List.of();
        switch (score.nativeScore()) {
            case HandScore riichi -> {
                var riichiRules = (RiichiRules) input.rules();
                indicators = input.doraIndicators();
                if (!"none".equals(facts.get("riichi")) && input.melds().stream().allMatch(Meld::closed))
                    uraIndicators = input.uraIndicators();
                // The bonus tiles are counted as the settlement counts them, so both receipts split the same dora rows.
                int red = 0, north = 0, ura = 0;
                if (riichi.yakuman() == 0 && riichi.dora() > 0) {
                    var tiles = new ArrayList<>(hand);
                    input.melds().forEach(meld -> tiles.addAll(meld.tiles()));
                    tiles.addAll(input.norths());
                    red = (int) tiles.stream().filter(Tile::red).count();
                    north = input.norths().size();
                    for (int indicator : uraIndicators) {
                        int kind = Tile.doraAfter(Tile.kind(indicator), riichiRules.sanma());
                        ura += (int) tiles.stream().filter(owned -> Tile.kind(owned) == kind).count();
                    }
                }
                rows = TableResultState.riichiRows(riichiRules.yakuSelection(), ScoreAnnouncements.rows(riichi,
                    riichi.dora() - red - north - ura, red, north, ura, winner, Math.max(0, WINDS.indexOf(facts.get("round_wind")))));
                grade = TableResultState.riichiGrade(riichi, winner == 0);
                notes = TableResultState.riichiNotes(Long.parseLong(facts.get("honba")) * 100 * (seats - 1),
                    Long.parseLong(facts.get("deposits")) * 1000);
            }
            case McrHandScore mcr -> rows = McrTableAdapter.rows(mcr);
            case SichuanSettlement.Score sichuan -> rows = SichuanTableAdapter.rows((SichuanRules) input.rules(), sichuan);
            case TaiwanHandAnalyzer.Score taiwan -> rows = TaiwanTableAdapter.rows(taiwan.getAwards(), ((TaiwanRules) input.rules()).getYakuSelection());
            case TaiwanHandAnalyzer.FlowerScore flower -> {
                var awards = new ArrayList<TaiwanHandAnalyzer.Award>();
                if (flower.getHandScore() != null) awards.addAll(flower.getHandScore().getAwards());
                awards.add(flower.getAward());
                rows = TaiwanTableAdapter.rows(awards, ((TaiwanRules) input.rules()).getYakuSelection());
            }
            case HongKongHandScore hongKong -> rows = HongKongTableAdapter.rows(hongKong);
            case ZungJungHandScore zungJung -> rows = ZungJungTableAdapter.rows(zungJung);
            case null, default -> rows = List.of();
        }
        var win = new TableResultState.Win(winner, tile >= 0 ? tile : Tile.ABSENT, source,
            Objects.requireNonNullElse(headline(score.nativeScore()), Component.empty()), rows, grade, null, indicators, uraIndicators,
            score.winnerGain(), notes);
        return new TableResultState(Component.translatable("calculator.mchjong.details"), winner, seatList, List.of(win), List.of(),
            score.deltas(), List.of(), List.of(), List.of(), List.of(), List.of(), 0, 0, false);
    }

    /**
     * Returns {@code details} with the fu items as its rows and the raw and scored fu as the receipt total, keeping
     * the original limit seal.
     */
    private static TableResultState fuDetails(TableResultState details, FuBreakdown breakdown) {
        var rows = new ArrayList<TableResultState.Row>();
        for (var item : breakdown.items()) {
            rows.add(new TableResultState.Row(
                Component.translatable("calculator.mchjong.fu." + item.kind().name().toLowerCase(java.util.Locale.ROOT)),
                Component.translatable("calculator.mchjong.fu", item.fu()), null));
        }
        var win = details.wins().getFirst();
        var total = breakdown.fu() > breakdown.raw()
            ? Component.translatable("calculator.mchjong.fu.rounded", breakdown.raw(), breakdown.fu())
            : Component.translatable("calculator.mchjong.fu", breakdown.fu());
        var fuWin = new TableResultState.Win(win.seat(), win.tile(), win.source(), total, rows, win.grade(), null,
            win.indicators(), win.ura(), win.points(), win.notes());
        return new TableResultState(details.heading(), details.viewerSeat(), details.seats(), List.of(fuWin), details.drawWaits(),
            details.deltas(), details.finalRanks(), details.finalUma(), details.finalScores(), details.payments(), details.transfers(),
            details.dealer(), details.firstDealer(), details.sharedRanks());
    }

    /** How the hand was won, in the words the variant's settlement uses. */
    private static Component source(MahjongVariant variant, String method, Component supplier) {
        String key = variant.key();
        if (method.equals("self_draw")) return Component.translatable(switch (key) {
            case "riichi" -> "result.mchjong.tsumo";
            case "mcr" -> "mcr.mchjong.action.self_drawn";
            case "taiwan" -> "taiwan.mchjong.action.self_drawn";
            case "hong_kong" -> "hong_kong.mchjong.action.self_drawn";
            case "zung_jung" -> "zung_jung.mchjong.action.self_drawn";
            default -> "sichuan.mchjong.self_draw";
        });
        boolean discard = method.equals("discard");
        return switch (key) {
            case "hong_kong" -> Component.translatable(discard ? "hong_kong.mchjong.win_from_discard" : "hong_kong.mchjong.win_from_kong", supplier);
            case "zung_jung" -> Component.translatable(discard ? "zung_jung.mchjong.win_from_discard" : "zung_jung.mchjong.win_from_kong", supplier);
            case "sichuan" -> discard ? Component.translatable("calculator.mchjong.sichuan.discard_win", supplier)
                : Component.translatable("sichuan.mchjong.robbing_kong").append("  ").append(supplier);
            case "mcr" -> Component.translatable("mcr.mchjong.win_from", supplier);
            case "taiwan" -> Component.translatable("taiwan.mchjong.win_from", supplier);
            default -> Component.translatable("ui.mchjong.ron_from", supplier);
        };
    }

    // Input.

    private void scrollResultsAt(double y) {
        int trackY = resultsBoxY + 3, trackH = Math.max(12, resultsBoxHeight - 6);
        int innerH = Math.max(1, resultsBoxHeight - 2 * PAD);
        int thumbH = Math.max(12, trackH * innerH / Math.max(1, resultsContentHeight));
        if (trackH <= thumbH) return;
        resultsScroll = Math.clamp((int) Math.round((y - trackY - thumbH / 2.0) * maxResultsScroll / (trackH - thumbH)),
            0, maxResultsScroll);
    }

    private void scrollSituationAt(double y) {
        int trackY = gridY + GRID_PAD, trackH = Math.max(12, gridHeight - 2 * GRID_PAD);
        int thumbH = situationThumbHeight(trackH);
        if (trackH <= thumbH) return;
        int next = Math.clamp((int) Math.round((y - trackY - thumbH / 2.0) * maxSituationScroll / (trackH - thumbH)),
            0, maxSituationScroll);
        scrollSituation(next);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) {
            focus.afterClick(this, CalculatorScreen::stepperFallback);
            return true;
        }
        if (event.button() != 0) return false;
        double x = event.x(), y = event.y();
        if (showTiles && maxResultsScroll > 0 && x >= resultsX + resultsWidth - SCROLLBAR && x < resultsX + resultsWidth
            && y >= resultsBoxY && y < resultsBoxY + resultsBoxHeight) {
            draggingResults = true;
            scrollResultsAt(y);
            return true;
        }
        if (showGrid && maxSituationScroll > 0 && x >= gridX + gridWidth - SCROLLBAR && x < gridX + gridWidth
            && y >= gridY && y < gridY + gridHeight) {
            draggingSituation = true;
            scrollSituationAt(y);
            return true;
        }
        if (showGrid && maxSituationScroll > 0 && !gridPeekItems.isEmpty()
            && x >= gridX && x < gridX + gridWidth - SCROLLBAR
            && y >= gridPeekItems.getFirst().y() && y < gridY + gridHeight) {
            scrollSituation(Math.min(maxSituationScroll, situationRowFirst + 1));
            return true;
        }
        for (var hit : List.copyOf(hits)) if (hit.action() != null && hit.contains(x, y)) {
            hit.action().run();
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
            return true;
        }
        return false;
    }

    @Override public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (event.button() == 0 && draggingResults && maxResultsScroll > 0) {
            scrollResultsAt(event.y());
            return true;
        }
        if (event.button() == 0 && draggingSituation && maxSituationScroll > 0) {
            scrollSituationAt(event.y());
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 0 && (draggingResults || draggingSituation)) {
            draggingResults = draggingSituation = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical != 0) {
            for (var row : countRows) {
                if (row.contains(x, y)) {
                    int delta = (vertical > 0 ? 1 : -1) * (MahjongUi.shiftDown() ? 10 : 1);
                    if (stepCount(row.field(), row.value(), delta, row.max())) return true;
                    break;
                }
            }
            if (showTiles && maxResultsScroll > 0 && x >= resultsX && x < resultsX + resultsWidth
                && y >= resultsBoxY && y < resultsBoxY + resultsBoxHeight) {
                int step = (int) Math.copySign(Math.max(18, Math.abs(Math.round(vertical)) * 18), vertical);
                resultsScroll = Math.clamp(resultsScroll - step, 0, maxResultsScroll);
                return true;
            }
            if (showGrid && maxSituationScroll > 0 && x >= gridX && x < gridX + gridWidth
                && y >= gridY && y < gridY + gridHeight) {
                int step = (int) Math.copySign(Math.max(1, Math.abs(Math.round(vertical))), vertical);
                scrollSituation(Math.clamp(situationRowFirst - step, 0, maxSituationScroll));
                return true;
            }
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_BACKSPACE && !(getFocused() instanceof net.minecraft.client.gui.components.EditBox)) {
            if (winning != null) winning = null;
            else if (!concealed.isEmpty()) concealed.removeLast();
            else if (!melds.isEmpty()) melds.removeLast();
            else return super.keyPressed(event);
            changed();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public void removed() { last = draft(); }

    @Override public void onClose() {
        minecraft.setScreen(parent instanceof TableResultsScreen results ? results.afterDrawer() : parent);
    }

    /** The receipt of the calculated win, on the settlement's hand page, and its fu when a Riichi hand has them. */
    private static final class Details extends Screen implements TableChildScreen {
        private final Screen parent;
        private final TableResultState state, fu;
        private final TileFacePreset preset;
        private final IntUnaryOperator artwork;
        private int panelX, panelY, panelWidth, panelHeight;
        private boolean showFu;

        Details(Screen parent, TableResultState state, TableResultState fu, TileFacePreset preset, IntUnaryOperator artwork) {
            super(Component.translatable("calculator.mchjong.details"));
            this.parent = parent;
            this.state = state;
            this.fu = fu;
            this.preset = preset;
            this.artwork = artwork;
        }

        @Override public boolean isPauseScreen() { return false; }
        @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}

        @Override protected void init() {
            int margin = MahjongUi.PANEL_MARGIN;
            panelWidth = Math.min(width - 2 * margin, 560 + 2 * MahjongUi.INSET);
            panelHeight = Math.min(height - 2 * margin, 360);
            panelX = (width - panelWidth) / 2;
            panelY = (height - panelHeight) / 2;
            int left = panelX + MahjongUi.INSET, span = panelWidth - 2 * MahjongUi.INSET;
            int top = panelY + MahjongUi.INSET + 24, footer = panelY + panelHeight - MahjongUi.INSET - 20;
            addRenderableWidget(new TableResults(font, showFu ? fu : state, preset, TileMaterial.BONE, null, TileBackPresets.DEFAULT,
                left, top, span, footer - 8 - top, 0, TableResults.Page.HAND, 0, 1).artwork(artwork));
            if (fu != null) {
                var yaku = Component.translatable("calculator.mchjong.details.yaku");
                var fuLabel = Component.translatable("calculator.mchjong.details.fu");
                int tabWidth = Math.max(font.width(yaku), font.width(fuLabel)) + 20, tabTop = panelY + MahjongUi.INSET - 3;
                int x = left + span - 2 * tabWidth - 4;
                addRenderableWidget(MahjongButton.create(yaku, ignored -> { showFu = false; rebuildWidgets(); })
                    .bounds(x, tabTop, tabWidth, 18).build().selected(!showFu));
                addRenderableWidget(MahjongButton.create(fuLabel, ignored -> { showFu = true; rebuildWidgets(); })
                    .bounds(x + tabWidth + 4, tabTop, tabWidth, 18).build().selected(showFu));
            }
            var back = Component.translatable("gui.back");
            int backWidth = Math.max(80, font.width(back) + 24);
            addRenderableWidget(MahjongButton.create(back, ignored -> onClose())
                .bounds(left + span - backWidth, footer, backWidth, 20).build().primary());
        }

        @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
            MahjongUi.panel(graphics, panelX, panelY, panelWidth, panelHeight);
            MahjongUi.big(graphics, font, title, panelX + MahjongUi.INSET, panelY + MahjongUi.INSET - 2, MahjongUi.TEXT, 2, -1);
            super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        }

        @Override public Screen parent() { return parent; }
        @Override public void onClose() { minecraft.setScreen(parent); }
    }
}
