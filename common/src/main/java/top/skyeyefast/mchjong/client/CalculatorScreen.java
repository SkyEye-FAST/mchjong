package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntUnaryOperator;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import top.skyeyefast.mchjong.engine.CalculatorField;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.CalculatorResult;
import top.skyeyefast.mchjong.engine.CalculatorScore;
import top.skyeyefast.mchjong.engine.CalculatorSetup;
import top.skyeyefast.mchjong.engine.HandCalculator;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.HandScore;
import top.skyeyefast.mchjong.engine.HongKongHandScore;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.McrHandScore;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.ScoreAnnouncements;
import top.skyeyefast.mchjong.engine.SichuanRules;
import top.skyeyefast.mchjong.engine.SichuanSettlement;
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
public final class CalculatorScreen extends Screen {
    private static final int GAP = 6, SUMMARY = 46, ROW = 22, OPTION = 20, PAD = 5;
    private static final List<String> WINDS = List.of("east", "south", "west", "north");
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
    /** A meld as entered; its supplier follows the seat wind chosen when the hand is scored. */
    private record MeldEntry(Meld.Type type, List<Integer> tiles, int called) {}
    private record Draft(MahjongVariant variant, Object rules, Object matchRules, List<Integer> concealed, List<MeldEntry> melds,
                         Integer winning, List<Integer> dora, List<Integer> ura, List<Integer> norths, List<Integer> flowers,
                         Map<String, String> situation, Target target) {}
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
    private record Group(Component caption, List<Integer> tiles, int capacity) {}

    private final Screen parent;
    private HandCalculator calculator;
    private Object rules;
    /** Rules of the table or match the calculator was opened from, offered before the presets; null otherwise. */
    private Object matchRules;
    private CalculatorSetup setup;
    private final List<Integer> concealed = new ArrayList<>(), dora = new ArrayList<>(), ura = new ArrayList<>(),
        norths = new ArrayList<>(), flowers = new ArrayList<>();
    private final List<MeldEntry> melds = new ArrayList<>();
    private Integer winning;
    private final Map<String, String> situation = new HashMap<>();
    private Target target = Target.HAND;
    private CalculatorResult result;
    private CalculatorInput evaluated;
    private int generation, situationFirst;
    private final List<Hit> hits = new ArrayList<>();

    private int panelX, panelY, panelWidth, panelHeight, left, span, handTop, handHeight, handTile, middleTop, middleHeight,
        paletteWidth, paletteTile, summaryTop;
    private boolean bigTitle;

    private CalculatorScreen(Screen parent) {
        super(Component.translatable("item.mchjong.mahjong_calculator"));
        this.parent = parent;
    }

    /** Opens the calculator from the item, starting from the table's situation when the player belongs to one. */
    public static void open(CalculatorContext context) {
        var screen = new CalculatorScreen(null);
        var table = context.table();
        if (table != null) {
            screen.select(table.variant(), table.rules(), true);
            screen.situation.put("seat_wind", WINDS.get(table.seatWind()));
            screen.situation.put("round_wind", WINDS.get(table.roundWind()));
            screen.situation.put("honba", Integer.toString(table.honba()));
            screen.situation.put("deposits", Integer.toString(table.deposits()));
        } else if (last != null) screen.restore(last);
        else {
            var riichi = HandCalculators.get(MahjongVariant.RIICHI).orElseThrow();
            screen.select(MahjongVariant.RIICHI, riichi.presets().getFirst().rules(), false);
        }
        screen.evaluate();
        Minecraft.getInstance().setScreen(screen);
    }

    /** Opens a hand, such as a winning position from a settlement or replay; closing returns to {@code parent}. */
    public static void open(Screen parent, CalculatorInput input) {
        var screen = new CalculatorScreen(parent);
        screen.select(input.variant(), input.rules(), true);
        screen.concealed.addAll(input.concealed());
        for (var meld : input.melds()) screen.melds.add(new MeldEntry(meld.type(), meld.tiles(),
            meld.closed() ? Tile.ABSENT : meld.calledTile()));
        screen.winning = input.winningTile();
        screen.dora.addAll(input.doraIndicators());
        screen.ura.addAll(input.uraIndicators());
        screen.norths.addAll(input.norths());
        screen.flowers.addAll(input.flowers());
        screen.situation.putAll(input.situation());
        screen.fit();
        screen.evaluate();
        Minecraft.getInstance().setScreen(screen);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    private MahjongVariant variant() { return calculator.variant(); }
    private String variantKey() { return variant().key(); }
    private int seats() { return rules instanceof RiichiRules riichi ? riichi.players() : 4; }
    private TileFacePreset preset() { return ReplayScreen.defaultPreset(variant()); }
    private IntUnaryOperator artwork() { return ClientVariantDefinitions.get(variant())::replayArtwork; }
    private float ratio() { return TileDimensions.of(variant()).ratio(); }

    /**
     * A calculator text: the variant's own wording under {@code calculator.mchjong.<variant>.*} where its terms differ,
     * otherwise the shared key.
     */
    private Component text(String key, Object... arguments) {
        String specific = key.replaceFirst("^calculator\\.mchjong\\.", "calculator.mchjong." + variantKey() + ".");
        return Component.translatable(Language.getInstance().has(specific) ? specific : key, arguments);
    }

    private void select(MahjongVariant variant, Object rules, boolean fromMatch) {
        calculator = HandCalculators.get(variant).orElseThrow();
        if (fromMatch) matchRules = calculator.presets().stream().anyMatch(p -> Objects.equals(p.rules(), rules)) ? null : rules;
        this.rules = rules;
        setup = calculator.setup(rules);
        fit();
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
        fit();
    }

    /** Drops what the current rules cannot hold, such as red fives without red fives or sequences in Sichuan mahjong. */
    private void fit() {
        var pool = new HashSet<>(setup.tiles());
        concealed.removeIf(tile -> !pool.contains(tile) || Tile.isFlower(tile));
        melds.removeIf(meld -> !setup.meldTypes().contains(meld.type()) || !pool.containsAll(meld.tiles()));
        if (winning != null && (!pool.contains(winning) || Tile.isFlower(winning))) winning = null;
        dora.removeIf(tile -> !pool.contains(tile));
        ura.removeIf(tile -> !pool.contains(tile));
        norths.removeIf(tile -> !pool.contains(tile));
        if (!setup.flowersAsTiles()) flowers.clear();
        flowers.removeIf(tile -> !pool.contains(tile));
        while (dora.size() > setup.maxDoraIndicators()) dora.removeLast();
        while (ura.size() > Math.min(setup.maxUraIndicators(), dora.size())) ura.removeLast();
        while (norths.size() > setup.maxNorths()) norths.removeLast();
        while (melds.size() * 3 > setup.handSize()) melds.removeLast();
        while (handCount() > setup.handSize()) concealed.removeLast();
        if (!targets().contains(target)) target = Target.HAND;
    }

    private Draft draft() {
        return new Draft(variant(), rules, matchRules, List.copyOf(concealed), List.copyOf(melds), winning, List.copyOf(dora),
            List.copyOf(ura), List.copyOf(norths), List.copyOf(flowers), Map.copyOf(situation), target);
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

    /** The tiles in play, so the palette offers only unused copies. */
    private Set<Integer> used() {
        var used = new HashSet<Integer>(concealed);
        for (var meld : melds) used.addAll(meld.tiles());
        if (winning != null) used.add(winning);
        used.addAll(dora); used.addAll(ura); used.addAll(norths); used.addAll(flowers);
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
            default -> melds.add(new MeldEntry(target.meld, List.copyOf(tiles),
                target.meld == Meld.Type.CONCEALED_QUAD ? Tile.ABSENT : tiles.getFirst()));
        }
        changed();
    }

    private void clearHand() {
        concealed.clear(); melds.clear(); winning = null;
        dora.clear(); ura.clear(); norths.clear(); flowers.clear();
        changed();
    }

    private void changed() {
        evaluate();
        if (minecraft != null && minecraft.screen == this) rebuildWidgets();
    }

    private List<Meld> melds(int owner) {
        int seats = seats(), left = (owner + seats - 1) % seats;
        return melds.stream().map(meld -> meld.type() == Meld.Type.CONCEALED_QUAD
            ? new Meld(meld.type(), meld.tiles(), owner, Tile.ABSENT)
            : new Meld(meld.type(), meld.tiles(), left, meld.called())).toList();
    }

    private int owner() { return Math.max(0, WINDS.indexOf(setup.constrain(situation).values().get("seat_wind"))); }

    private CalculatorInput input() {
        return new CalculatorInput(variant(), rules, concealed, melds(owner()), winning, dora, ura, flowers, norths, situation);
    }

    private void evaluate() {
        int ticket = ++generation;
        var input = input();
        var scorer = calculator;
        CompletableFuture.supplyAsync(() -> scorer.evaluate(input), Util.backgroundExecutor())
            .exceptionally(failure -> {
                org.slf4j.LoggerFactory.getLogger("mchjong").error("Cannot evaluate a calculator hand", failure);
                return new CalculatorResult.Invalid("error");
            })
            .thenAcceptAsync(value -> {
                if (ticket != generation) return;
                result = value;
                evaluated = input;
                if (minecraft != null && minecraft.screen == this) rebuildWidgets();
            }, Minecraft.getInstance());
    }

    // Layout and widgets.

    @Override protected void init() {
        int margin = MahjongUi.PANEL_MARGIN;
        panelWidth = Math.min(width - 2 * margin, 720 + 2 * MahjongUi.INSET);
        panelHeight = Math.min(height - 2 * margin, 420);
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        left = panelX + MahjongUi.INSET;
        span = panelWidth - 2 * MahjongUi.INSET;
        int contentTop = panelY + MahjongUi.INSET + 24, bottom = panelY + panelHeight - MahjongUi.INSET;

        handTile = Math.clamp(span / 28, 16, 24);
        handHeight = Math.round(handTile * ratio()) + Math.max(2, handTile / 8) + 2 * PAD;
        handTop = contentTop;
        summaryTop = bottom - SUMMARY;
        middleTop = handTop + handHeight + GAP;
        middleHeight = summaryTop - GAP - middleTop;
        layoutPalette();

        titleControls();
        int columnX = left + paletteWidth + GAP, columnWidth = span - paletteWidth - GAP;
        targetControl(columnX, columnWidth);
        situationList(columnX, middleTop + OPTION + 4, columnWidth, middleTop + middleHeight - (middleTop + OPTION + 4));
        summaryControls();
    }

    private void titleControls() {
        int top = panelY + MahjongUi.INSET - 3, height = 18;
        var clear = Component.translatable("calculator.mchjong.clear");
        int clearWidth = font.width(clear) + 16;
        var calculators = HandCalculators.all();
        var variantLabels = calculators.stream().map(c -> ClientVariantDefinitions.get(c.variant()).name()).toList();
        int variantWidth = variantLabels.stream().mapToInt(font::width).max().orElse(60) + 26;
        var ruleLabels = ruleLabels();
        int rulesWidth = ruleLabels.stream().mapToInt(font::width).max().orElse(60) + 26;
        int controls = clearWidth + variantWidth + rulesWidth + 8;
        bigTitle = font.width(title) * 2 + 12 + controls <= span;
        int room = span - (bigTitle ? font.width(title) * 2 : font.width(title)) - 12 - clearWidth - variantWidth - 8;
        rulesWidth = Math.max(40, Math.min(rulesWidth, room));
        int x = left + span - clearWidth;
        addRenderableWidget(MahjongButton.create(clear, ignored -> clearHand()).bounds(x, top, clearWidth, height).build());
        x -= 4 + rulesWidth;
        int ruleIndex = ruleIndex();
        addRenderableWidget(MahjongButton.create(ruleLabels.get(ruleIndex), pressed -> MahjongDropdown.open(this,
                (MahjongButton) pressed, Component.translatable("calculator.mchjong.rules"), ruleLabels, ruleIndex, this::chooseRules,
                index -> null))
            .bounds(x, top, rulesWidth, height).build().dropdown());
        x -= 4 + variantWidth;
        int variantIndex = calculators.indexOf(calculator);
        addRenderableWidget(MahjongButton.create(variantLabels.get(variantIndex), pressed -> MahjongDropdown.open(this,
                (MahjongButton) pressed, Component.translatable("calculator.mchjong.variant"), variantLabels, variantIndex, index -> {
                    var chosen = calculators.get(index);
                    if (chosen == calculator) return;
                    matchRules = null;
                    select(chosen.variant(), chosen.presets().getFirst().rules(), false);
                    evaluate();
                }, index -> null))
            .bounds(x, top, variantWidth, height).build().dropdown());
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
        for (int i = 0; i < presets.size(); i++) if (Objects.equals(presets.get(i).rules(), rules)) return i + offset;
        return 0;
    }

    private void chooseRules(int index) {
        int offset = matchRules == null ? 0 : 1;
        rules = index < offset ? matchRules : calculator.presets().get(index - offset).rules();
        setup = calculator.setup(rules);
        fit();
        changed();
    }

    private void targetControl(int x, int width) {
        var targets = targets();
        var labels = targets.stream().map(t -> text("calculator.mchjong.target." + t.key())).toList();
        int each = (width - 4 * (targets.size() - 1)) / targets.size();
        boolean tiles = labels.stream().allMatch(label -> font.width(label) + MahjongButton.CAPTION_PADDING + 4 <= each);
        if (tiles) {
            for (int i = 0; i < targets.size(); i++) {
                var value = targets.get(i);
                addRenderableWidget(MahjongButton.create(labels.get(i), ignored -> { target = value; rebuildWidgets(); })
                    .bounds(x + i * (each + 4), middleTop + 2, i == targets.size() - 1 ? width - i * (each + 4) : each, OPTION - 2)
                    .build().selected(value == target));
            }
            return;
        }
        var label = Component.translatable("calculator.mchjong.target");
        int index = targets.indexOf(target);
        addRenderableWidget(MahjongButton.create(Component.translatable("settings.mchjong.toggle", label, labels.get(index)),
                pressed -> MahjongDropdown.open(this, (MahjongButton) pressed, label, labels, index,
                    chosen -> target = targets.get(chosen), i -> null))
            .bounds(x, middleTop, width, OPTION).build().option(label, labels.get(index)).dropdown());
    }

    private void situationList(int x, int y, int width, int height) {
        var constrained = setup.constrain(situation, melds(owner()));
        var buttons = new ArrayList<MahjongButton>();
        for (var field : setup.fields()) {
            if (constrained.inapplicable().contains(field.id())) continue;
            buttons.add(fieldButton(field, constrained.values().get(field.id())));
        }
        var list = new ScrollingButtonList(x, y, width, height, ROW, OPTION, buttons, situationFirst, first -> situationFirst = first);
        addRenderableWidget(list);
        buttons.forEach(this::addRenderableWidget);
    }

    private MahjongButton fieldButton(CalculatorField field, String value) {
        String id = field.id();
        var label = text("calculator.mchjong.field." + id);
        if (field.type() == CalculatorField.Type.TOGGLE) {
            boolean on = value.equals("true");
            return MahjongButton.create(Component.translatable("settings.mchjong.toggle", label,
                    Component.translatable(on ? "options.on" : "options.off")), ignored -> {
                    situation.put(id, Boolean.toString(!on));
                    changed();
                }).bounds(0, 0, 100, OPTION).build().option(label, Component.empty()).checked(on);
        }
        List<String> options;
        if (field.type() == CalculatorField.Type.CHOICE) {
            // A seat chosen as discarder, flower payer or liable player is never the winner's own.
            String own = setup.constrain(situation).values().get("seat_wind");
            boolean seat = id.equals("discarder") || id.equals("flower_payer") || id.equals("responsible_seat");
            options = !seat ? field.options() : field.options().stream()
                .filter(option -> !option.equals(own) && (id.equals("responsible_seat") || !option.equals("none"))).toList();
        } else {
            int cap = field.max() <= 100 ? field.max() : 20;
            var numbers = new ArrayList<String>();
            for (int n = field.min(); n <= cap; n++) numbers.add(Integer.toString(n));
            if (!numbers.contains(value)) numbers.add(value);
            options = numbers;
        }
        var labels = options.stream().map(option -> option(field, option)).toList();
        int index = Math.max(0, options.indexOf(value));
        return MahjongButton.create(Component.translatable("settings.mchjong.toggle", label, labels.get(index)),
                pressed -> MahjongDropdown.open(this, (MahjongButton) pressed, label, labels, index, chosen -> {
                    situation.put(id, options.get(chosen));
                    evaluate();
                }, i -> null))
            .bounds(0, 0, 100, OPTION).build().option(label, labels.get(index)).dropdown();
    }

    private Component option(CalculatorField field, String option) {
        if (field.type() == CalculatorField.Type.COUNT) return Component.literal(option);
        if (WINDS.contains(option)) return Component.translatable("wind.mchjong." + option);
        return text("calculator.mchjong.field." + field.id() + "." + option);
    }

    private void summaryControls() {
        if (!(result instanceof CalculatorResult.Complete complete) || !complete.score().qualifies() || evaluated == null) return;
        var label = Component.translatable("calculator.mchjong.details");
        int width = font.width(label) + 20;
        var score = complete.score();
        var input = evaluated;
        addRenderableWidget(MahjongButton.create(label, ignored -> minecraft.setScreen(new Details(this, details(input, score),
                preset(), artwork())))
            .bounds(left + span - PAD - width, summaryTop + (SUMMARY - 20) / 2, width, 20).build());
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

    private void layoutPalette() {
        var rows = paletteRows();
        int count = rows.size(), columns = hasRed() ? 10 : 9, gap = 2, redGap = hasRed() ? 4 : 0;
        int fromHeight = (int) (((middleHeight - 2 * PAD - (count - 1) * gap) / (float) count - 2) / ratio());
        int fromWidth = (span * 45 / 100 - 2 * PAD - (columns - 1) * gap - redGap) / columns;
        paletteTile = Math.clamp(Math.min(fromHeight, fromWidth), 8, 26);
        paletteWidth = 2 * PAD + columns * paletteTile + (columns - 1) * gap + redGap;
    }

    // Drawing.

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        hits.clear();
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        MahjongUi.panel(graphics, panelX, panelY, panelWidth, panelHeight);
        int titleTop = panelY + MahjongUi.INSET - 2;
        if (bigTitle) MahjongUi.big(graphics, font, title, left, titleTop, MahjongUi.TEXT, 2, -1);
        else graphics.drawString(font, title, left, titleTop + 4, MahjongUi.TEXT, true);
        renderHand(graphics, mouseX, mouseY);
        renderPalette(graphics, mouseX, mouseY);
        renderSummary(graphics, mouseX, mouseY);
        super.render(graphics, mouseX, mouseY, partialTick);
        for (var hit : hits) if (hit.tooltip() != null && hit.contains(mouseX, mouseY)) {
            setTooltipForNextRenderPass(hit.tooltip());
            break;
        }
    }

    private Component tileName(int tile) {
        var data = Tile.isFlower(tile) ? new TileData(TileData.FIRST_FLOWER + tile - 136, TileMaterial.BONE, false)
            : new TileData(Tile.kind(tile), TileMaterial.BONE, Tile.red(tile));
        return data.label(false, preset());
    }

    private void drawTile(GuiGraphics graphics, int tile, int x, int y, int width, boolean marked, boolean dimmed, boolean hover) {
        int depth = Math.max(2, width / 8);
        TileGui.tileArtwork(graphics, tile, x, y, width, false, false, marked, dimmed, depth, preset(), TileMaterial.BONE, null,
            TileBackPresets.DEFAULT, artwork(), TileDimensions.of(variant()));
        if (hover) graphics.fill(x + 1, y + 1, x + width - 1, y + Math.round(width * ratio()) - 1, 0x38ffffff);
    }

    /** An empty place for a tile: the deepest groove color, without an outline. */
    private void slot(GuiGraphics graphics, int x, int y, int width) {
        graphics.fill(x, y, x + width, y + Math.round(width * ratio()), MahjongUi.INPUT);
    }

    private static boolean over(int mouseX, int mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    private List<Group> bonusGroups() {
        var groups = new ArrayList<Group>();
        if (setup.maxDoraIndicators() > 0) groups.add(new Group(text("calculator.mchjong.target.dora"), dora, setup.maxDoraIndicators()));
        if (setup.maxUraIndicators() > 0) groups.add(new Group(text("calculator.mchjong.target.ura"), ura,
            Math.min(setup.maxUraIndicators(), Math.max(1, dora.size()))));
        if (setup.maxNorths() > 0) groups.add(new Group(text("calculator.mchjong.target.north"), norths, setup.maxNorths()));
        if (setup.flowersAsTiles()) groups.add(new Group(Component.translatable("calculator.mchjong.flowers"), flowers, 8));
        return groups;
    }

    private void renderHand(GuiGraphics graphics, int mouseX, int mouseY) {
        MahjongUi.groove(graphics, left, handTop, span, handHeight);
        // Bonus tiles stand at the right in groups, each under its caption, with one empty place while there is room.
        int small = Math.max(9, handTile * 3 / 4), smallHeight = Math.round(small * ratio());
        int right = left + span - PAD - 2;
        var groups = bonusGroups();
        for (int g = groups.size() - 1; g >= 0; g--) {
            var group = groups.get(g);
            int places = Math.max(1, Math.min(group.capacity(), group.tiles().size() + 1));
            int tilesWidth = places * (small + 1) - 1;
            int groupWidth = Math.max(tilesWidth, Math.min(font.width(group.caption()), 64));
            int x = right - groupWidth;
            MahjongUi.text(graphics, font, group.caption(), x, handTop + 4, groupWidth, MahjongUi.MUTED, false);
            if (font.width(group.caption()) > groupWidth) hits.add(new Hit(x, handTop + 3, groupWidth, 10, null, group.caption()));
            int y = handTop + handHeight - PAD - smallHeight;
            for (int i = 0; i < places; i++) {
                int tx = x + i * (small + 1);
                if (i < group.tiles().size()) {
                    int tile = group.tiles().get(i);
                    boolean hover = over(mouseX, mouseY, tx, y, small, smallHeight);
                    drawTile(graphics, tile, tx, y, small, false, false, hover);
                    var list = group.tiles();
                    hits.add(new Hit(tx, y, small, smallHeight, () -> remove(list, tile), tileName(tile)));
                } else slot(graphics, tx, y, small);
            }
            right = x - 10;
        }

        // The hand: concealed tiles in order with empty places, the winning tile apart, then the melds.
        int owner = owner();
        var built = melds(owner);
        var sorted = concealed.stream().sorted(Tile.ORDER).toList();
        int empty = Math.max(0, setup.handSize() - handCount());
        int tile = handTile;
        while (tile > 8 && handWidth(tile, sorted.size() + empty, built, owner) > right - left - PAD) tile--;
        int separation = Math.max(3, tile / 3), tileHeight = Math.round(tile * ratio()), depth = Math.max(2, tile / 8);
        int y = handTop + (handHeight - tileHeight - depth) / 2, x = left + PAD + 1;
        for (int t : sorted) {
            boolean hover = over(mouseX, mouseY, x, y, tile, tileHeight);
            drawTile(graphics, t, x, y, tile, false, false, hover);
            hits.add(new Hit(x, y, tile, tileHeight, () -> remove(concealed, t), tileName(t)));
            x += tile;
        }
        for (int i = 0; i < empty; i++, x += tile) slot(graphics, x + 1, y, tile - 2);
        x += separation;
        if (winning != null) {
            int t = winning;
            boolean hover = over(mouseX, mouseY, x, y, tile, tileHeight);
            drawTile(graphics, t, x, y, tile, true, false, hover);
            hits.add(new Hit(x, y, tile, tileHeight, () -> { winning = null; changed(); }, tileName(t)));
        } else slot(graphics, x + 1, y, tile - 2);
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
    }

    private int handWidth(int tile, int places, List<Meld> built, int owner) {
        int separation = Math.max(3, tile / 3);
        int width = places * tile + separation + tile;
        for (var meld : built) width += separation + TileGui.meldWidth(MeldLayout.of(meld, owner, variant(), true), tile);
        return width;
    }

    private void remove(List<Integer> tiles, int tile) {
        tiles.remove(Integer.valueOf(tile));
        if (tiles == dora) while (ura.size() > dora.size()) ura.removeLast();
        changed();
    }

    private void renderPalette(GuiGraphics graphics, int mouseX, int mouseY) {
        MahjongUi.groove(graphics, left, middleTop, paletteWidth, middleHeight);
        var rows = paletteRows();
        var used = used();
        int gap = 2, tileHeight = Math.round(paletteTile * ratio()), step = tileHeight + 2 + gap;
        int top = middleTop + (middleHeight - rows.size() * step + gap) / 2;
        for (int r = 0; r < rows.size(); r++) {
            var row = rows.get(r);
            int y = top + r * step;
            for (int c = 0; c < row.size(); c++) {
                var entry = row.get(c);
                if (entry == null) continue;
                int x = left + PAD + c * (paletteTile + gap) + (c == 9 ? 4 : 0);
                boolean possible = placement(entry, used) != null;
                boolean hover = possible && over(mouseX, mouseY, x, y, paletteTile, tileHeight);
                drawTile(graphics, entry.tile(), x, y, paletteTile, false, !possible, hover);
                hits.add(new Hit(x, y, paletteTile, tileHeight, possible ? () -> place(entry) : null, tileName(entry.tile())));
            }
        }
    }

    private void renderSummary(GuiGraphics graphics, int mouseX, int mouseY) {
        MahjongUi.groove(graphics, left, summaryTop, span, SUMMARY);
        int x = left + 8, middle = summaryTop + (SUMMARY - 8) / 2, width = span - 16;
        switch (result) {
            case null -> {}
            case CalculatorResult.Invalid invalid -> MahjongUi.text(graphics, font, text(switch (invalid.reason()) {
                case "void_suit", "flower_event" -> "calculator.mchjong.invalid." + invalid.reason();
                default -> "calculator.mchjong.invalid";
            }), x, middle, width, MahjongUi.NEGATIVE, false, true);
            case CalculatorResult.Incomplete ignored -> MahjongUi.text(graphics, font, text("calculator.mchjong.incomplete",
                Math.max(1, setup.handSize() - handCount())), x, middle, width, MahjongUi.MUTED, false, true);
            case CalculatorResult.NotReady ignored -> MahjongUi.text(graphics, font, text("calculator.mchjong.not_ready"),
                x, middle, width, MahjongUi.MUTED, false, true);
            case CalculatorResult.NotWinning ignored -> MahjongUi.text(graphics, font, text("calculator.mchjong.not_winning"),
                x, middle, width, MahjongUi.NEGATIVE, false, true);
            case CalculatorResult.Ready ready -> renderWaits(graphics, ready, mouseX, mouseY);
            case CalculatorResult.Complete complete -> renderScore(graphics, complete.score());
        }
    }

    private void renderWaits(GuiGraphics graphics, CalculatorResult.Ready ready, int mouseX, int mouseY) {
        var waits = ready.waits();
        int total = waits.stream().mapToInt(CalculatorResult.Wait::remaining).sum();
        int x = left + 8;
        MahjongUi.text(graphics, font, text("calculator.mchjong.waits", waits.size(), total), x, summaryTop + 5, span - 16,
            MahjongUi.ACCENT, false, true);
        int countWidth = font.width("4") + 2;
        int tile = 14;
        while (tile > 8 && waits.size() * (tile + 2 + countWidth + 8) > span - 16) tile--;
        int cell = tile + 2 + countWidth + 8, tileHeight = Math.round(tile * ratio());
        int y = summaryTop + 17 + (SUMMARY - 17 - tileHeight) / 2 - 1;
        var used = used();
        var definition = ClientVariantDefinitions.get(variant());
        for (var wait : waits) {
            var copies = free(wait.kind(), used);
            int shown = copies.isEmpty() ? wait.kind() * 4 : copies.getFirst();
            boolean hover = !copies.isEmpty() && over(mouseX, mouseY, x, y, cell - 6, tileHeight);
            drawTile(graphics, shown, x, y, tile, false, wait.remaining() == 0, hover);
            graphics.drawString(font, Integer.toString(wait.remaining()), x + tile + 2, y + tileHeight - 8,
                wait.remaining() == 0 ? MahjongUi.NEGATIVE : MahjongUi.TEXT, true);
            var tooltip = tileName(shown).copy()
                .append("\n").append(gain(definition.discardWin(), wait.discardWin()))
                .append("\n").append(gain(definition.selfDraw(), wait.selfDraw()));
            hits.add(new Hit(x, y, cell - 6, tileHeight, copies.isEmpty() ? null : () -> {
                winning = copies.getFirst();
                changed();
            }, tooltip));
            x += cell;
        }
    }

    private Component gain(Component method, CalculatorScore score) {
        return score == null ? text("calculator.mchjong.wait.no_win", method)
            : text("calculator.mchjong.wait.gain", method, score.winnerGain());
    }

    private void renderScore(GuiGraphics graphics, CalculatorScore score) {
        int x = left + 8, top = summaryTop + 6;
        var headline = headline(score.nativeScore());
        if (!score.qualifies()) {
            int shift = 0;
            if (headline != null) shift = MahjongUi.big(graphics, font, headline, x, top, MahjongUi.MUTED, 2, -1) + 12;
            MahjongUi.text(graphics, font, text("calculator.mchjong.unqualified"), x + shift, top + 4, span - 16 - shift,
                MahjongUi.NEGATIVE, false, true);
            return;
        }
        int headlineWidth = MahjongUi.big(graphics, font, headline, x, top, MahjongUi.TEXT, 2, -1);
        var grade = score.nativeScore() instanceof HandScore riichi
            ? TableResultState.riichiGrade(riichi, owner() == 0) : Component.empty();
        int gx = x + headlineWidth + 10;
        if (!grade.getString().isEmpty()) {
            graphics.drawString(font, grade, gx, top + 4, MahjongUi.ACCENT, true);
            gx += font.width(grade) + 10;
        }
        MahjongUi.delta(graphics, font, score.winnerGain(), gx, top, 2, -1);
        // Every seat's change, the winner's first after East as the table counts them.
        int sx = x, sy = summaryTop + SUMMARY - 14;
        for (int seat = 0; seat < score.deltas().size(); seat++) {
            var name = Component.translatable("calculator.mchjong.seat", Component.translatable("wind.mchjong." + WINDS.get(seat)));
            graphics.drawString(font, name, sx, sy, seat == owner() ? MahjongUi.ACCENT : MahjongUi.MUTED, true);
            sx += font.width(name) + 4;
            sx += MahjongUi.delta(graphics, font, score.deltas().get(seat), sx, sy, 1, -1) + 14;
        }
    }

    /** The hand's value in the variant's own unit, or null when the scorer kept no score. */
    private Component headline(Object score) {
        return switch (score) {
            case HandScore riichi -> TableResultState.riichiScore(riichi);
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
        var facts = setup.constrain(input.situation(), input.melds()).values();
        int winner = Math.max(0, WINDS.indexOf(facts.get("seat_wind")));
        int supplier = WINDS.indexOf(facts.get("discarder"));
        String method = facts.get("method");
        int seats = seats();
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
                false, false, false, Component.empty(), variant()));
        }
        Component source = method.equals("self_draw") ? source(true, null)
            : source(false, supplier >= 0 ? names.get(supplier) : Component.empty());
        List<TableResultState.Row> rows;
        Component grade = Component.empty();
        List<Integer> indicators = List.of(), uraIndicators = List.of();
        List<Component> notes = List.of();
        switch (score.nativeScore()) {
            case HandScore riichi -> {
                var riichiRules = (RiichiRules) rules;
                indicators = input.doraIndicators();
                if (!"none".equals(facts.get("riichi"))) uraIndicators = input.uraIndicators();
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
            case SichuanSettlement.Score sichuan -> rows = SichuanTableAdapter.rows((SichuanRules) rules, sichuan);
            case TaiwanHandAnalyzer.Score taiwan -> rows = TaiwanTableAdapter.rows(taiwan.getAwards(), ((TaiwanRules) rules).getYakuSelection());
            case TaiwanHandAnalyzer.FlowerScore flower -> {
                var awards = new ArrayList<TaiwanHandAnalyzer.Award>();
                if (flower.getHandScore() != null) awards.addAll(flower.getHandScore().getAwards());
                awards.add(flower.getAward());
                rows = TaiwanTableAdapter.rows(awards, ((TaiwanRules) rules).getYakuSelection());
            }
            case HongKongHandScore hongKong -> rows = HongKongTableAdapter.rows(hongKong);
            case ZungJungHandScore zungJung -> rows = ZungJungTableAdapter.rows(zungJung);
            case null, default -> rows = List.of();
        }
        var win = new TableResultState.Win(winner, tile >= 0 && !Tile.isFlower(tile) ? tile : Tile.ABSENT, source,
            Objects.requireNonNullElse(headline(score.nativeScore()), Component.empty()), rows, grade, null, indicators, uraIndicators,
            score.winnerGain(), notes);
        return new TableResultState(Component.translatable("calculator.mchjong.details"), winner, seatList, List.of(win), List.of(),
            score.deltas(), List.of(), List.of(), List.of(), List.of(), List.of(), 0, 0, false);
    }

    /** How the hand was won, in the words the variant's settlement uses. */
    private Component source(boolean selfDraw, Component supplier) {
        String key = variantKey();
        if (selfDraw) return Component.translatable(switch (key) {
            case "riichi" -> "result.mchjong.tsumo";
            case "mcr" -> "mcr.mchjong.action.self_drawn";
            case "taiwan" -> "taiwan.mchjong.action.self_drawn";
            case "hong_kong" -> "hong_kong.mchjong.action.self_drawn";
            case "zung_jung" -> "zung_jung.mchjong.action.self_drawn";
            default -> "sichuan.mchjong.self_draw";
        });
        return switch (key) {
            case "hong_kong" -> Component.translatable("hong_kong.mchjong.win_from_discard", supplier);
            case "zung_jung" -> Component.translatable("zung_jung.mchjong.win_from_discard", supplier);
            case "sichuan" -> Component.translatable("calculator.mchjong.sichuan.discard_win", supplier);
            default -> Component.translatable("ui.mchjong.ron_from", supplier);
        };
    }

    // Input.

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (super.mouseClicked(x, y, button)) return true;
        if (button != 0) return false;
        for (var hit : List.copyOf(hits)) if (hit.action() != null && hit.contains(x, y)) {
            hit.action().run();
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1));
            return true;
        }
        return false;
    }

    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_BACKSPACE && !(getFocused() instanceof net.minecraft.client.gui.components.EditBox)) {
            if (winning != null) winning = null;
            else if (!concealed.isEmpty()) concealed.removeLast();
            else if (!melds.isEmpty()) melds.removeLast();
            else return super.keyPressed(key, scanCode, modifiers);
            changed();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override public void removed() { last = draft(); }

    @Override public void onClose() {
        minecraft.setScreen(parent instanceof TableResultsScreen results ? results.afterDrawer() : parent);
    }

    /** The receipt of the calculated win, on the settlement's hand page. */
    private static final class Details extends Screen {
        private final Screen parent;
        private final TableResultState state;
        private final TileFacePreset preset;
        private final IntUnaryOperator artwork;
        private int panelX, panelY, panelWidth, panelHeight;

        Details(Screen parent, TableResultState state, TileFacePreset preset, IntUnaryOperator artwork) {
            super(Component.translatable("calculator.mchjong.details"));
            this.parent = parent;
            this.state = state;
            this.preset = preset;
            this.artwork = artwork;
        }

        @Override public boolean isPauseScreen() { return false; }
        @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

        @Override protected void init() {
            int margin = MahjongUi.PANEL_MARGIN;
            panelWidth = Math.min(width - 2 * margin, 560 + 2 * MahjongUi.INSET);
            panelHeight = Math.min(height - 2 * margin, 360);
            panelX = (width - panelWidth) / 2;
            panelY = (height - panelHeight) / 2;
            int left = panelX + MahjongUi.INSET, span = panelWidth - 2 * MahjongUi.INSET;
            int top = panelY + MahjongUi.INSET + 24, footer = panelY + panelHeight - MahjongUi.INSET - 20;
            addRenderableWidget(new TableResults(font, state, preset, TileMaterial.BONE, null, TileBackPresets.DEFAULT,
                left, top, span, footer - 8 - top, 0, TableResults.Page.HAND, 0, 1).artwork(artwork));
            var back = Component.translatable("gui.back");
            int backWidth = Math.max(80, font.width(back) + 24);
            addRenderableWidget(MahjongButton.create(back, ignored -> onClose())
                .bounds(left + span - backWidth, footer, backWidth, 20).build().primary());
        }

        @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
            MahjongUi.panel(graphics, panelX, panelY, panelWidth, panelHeight);
            MahjongUi.big(graphics, font, title, panelX + MahjongUi.INSET, panelY + MahjongUi.INSET - 2, MahjongUi.TEXT, 2, -1);
            super.render(graphics, mouseX, mouseY, partialTick);
        }

        @Override public void onClose() { minecraft.setScreen(parent); }
    }
}
