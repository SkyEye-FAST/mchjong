package top.skyeyefast.mchjong.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import top.skyeyefast.mchjong.engine.RiichiRuleOption;

/** Short help and precise handbook destinations share the handbook's existing resource pages. */
public final class RuleHelp {
    record Topic(List<String> textKeys, List<String> tableKeys, String entry, int page, TileDiagram diagram) {
        Component description(boolean award) {
            String text = textKeys.stream().map(key -> Component.translatable(key).getString()).collect(java.util.stream.Collectors.joining("$(br2)"));
            if (award && text.startsWith("$(bold)") && text.contains("$(br2)")) text = text.substring(text.indexOf("$(br2)") + 6);
            for (String key : tableKeys) text += "$(br2)" + Component.translatable(key).getString().replace("$(br)", " ").replace("|", " | ");
            return Component.literal(plain(text));
        }
    }
    private static Map<String, Topic> pages = Map.of();
    private static Map<String, Topic> awards = Map.of();
    private static java.util.function.BiConsumer<String, Integer> handbook;
    private static java.util.function.Predicate<Screen> handbookScreen;
    private static Screen returnTo;
    private RuleHelp() {}

    /** The optional adapter registers navigation only after its loader checks availability. */
    public static void handbook(java.util.function.BiConsumer<String, Integer> open, java.util.function.Predicate<Screen> screen) {
        handbook = open; handbookScreen = screen;
    }
    static boolean hasHandbook() { return handbook != null; }
    static void openPage(String key) {
        var topic = pages.get(key);
        if (topic != null && handbook != null) openManual(topic);
    }
    public static void tickHandbook() {
        var client = Minecraft.getInstance();
        if (returnTo != null && !handbookScreen.test(client.screen)) {
            var parent = returnTo; returnTo = null;
            if (client.screen == null && client.level != null) client.setScreen(parent);
        }
    }
    static Screen manualParent(Screen screen) { return returnTo != null && handbookScreen.test(screen) ? returnTo : null; }
    private static void openManual(Topic topic) {
        returnTo = Minecraft.getInstance().screen;
        handbook.accept(topic.entry(), topic.page());
    }

    public static void reload(ResourceManager resources) {
        var nextPages = new HashMap<String, Topic>();
        var nextAwards = new HashMap<String, Topic>();
        resources.listResources("patchouli_books/guide/en_us/entries", id -> id.getNamespace().equals("mchjong") && id.getPath().endsWith(".json"))
            .forEach((id, resource) -> {
                try (var reader = resource.openAsReader()) {
                    String path = id.getPath();
                    addEntry(path.substring(path.lastIndexOf('/') + 1, path.length() - 5), JsonParser.parseReader(reader).getAsJsonObject(), nextPages, nextAwards);
                } catch (IOException failure) { throw new IllegalStateException("Cannot read rule help " + id, failure); }
            });
        alias(nextAwards, "mcr.mchjong.fan.mixed_kong_pair", nextAwards.get("mcr.mchjong.fan.two_melded_kongs"));
        alias(nextAwards, "sichuan.mchjong.fan.root_with_kong", nextAwards.get("sichuan.mchjong.fan.root"));
        alias(nextAwards, "sichuan.mchjong.fan.basic", nextPages.get("manual.mchjong.entry.sichuan_fan.base"));
        var yakuhai = nextAwards.get("yaku.mchjong.yakuhai");
        for (String honor : List.of("seat_wind", "round_wind", "haku", "hatsu", "chun"))
            alias(nextAwards, "yaku.mchjong." + honor, yakuhai);
        for (String bonus : List.of("dora", "ura_dora", "red_dora", "nuki_dora"))
            alias(nextAwards, "yaku.mchjong." + bonus, nextPages.get("manual.mchjong.entry.riichi_dora.dora"));
        pages = Map.copyOf(nextPages); awards = Map.copyOf(nextAwards);
    }

    static void addEntry(String entry, JsonObject data, Map<String, Topic> pages, Map<String, Topic> awards) {
        var values = data.getAsJsonArray("pages");
        String prefix = ClientVariantDefinitions.all().stream().map(definition -> definition.ruleHelpAwardPrefix(entry))
            .filter(java.util.Objects::nonNull).findFirst().orElse(null);
        for (int index = 0; index < values.size(); index++) {
            var page = values.get(index).getAsJsonObject();
            if (!page.has("text") || page.get("type").getAsString().equals("mchjong:table")) continue;
            String key = page.get("text").getAsString();
            if (key.contains(".continued_") || page.has("tiles") && !page.has("anchor")) continue;
            var textKeys = new java.util.ArrayList<String>();
            textKeys.add(key);
            var tableKeys = new java.util.ArrayList<String>();
            for (int next = index + 1; next < values.size(); next++) {
                var continuation = values.get(next).getAsJsonObject();
                if (!continuation.has("text")) break;
                String continued = continuation.get("text").getAsString();
                if (continuation.get("type").getAsString().equals("mchjong:table")) tableKeys.add(continued);
                else if (continued.startsWith(key + ".continued_") && tableKeys.isEmpty()) textKeys.add(continued);
                else break;
            }
            TileDiagram diagram = page.has("tiles") ? TileDiagram.parse(page.get("tiles").getAsString(),
                new top.skyeyefast.mchjong.item.TileFacePreset(ResourceLocation.parse(page.get("face").getAsString()))) : null;
            var topic = new Topic(List.copyOf(textKeys), List.copyOf(tableKeys), entry, index, diagram);
            pages.put(key, topic);
            if (prefix != null && page.has("anchor")) awards.put(prefix + page.get("anchor").getAsString(), topic);
        }
    }
    private static void alias(Map<String, Topic> map, String key, Topic topic) { if (topic != null) map.put(key, topic); }
    static String plain(String text) { return text.replace("$(br2)", "\n\n").replace("$(br)", "\n").replace("$(li)", "\n").replaceAll("\\$\\([^)]*\\)", "").strip(); }
    static Topic award(Component label) {
        return label.getContents() instanceof TranslatableContents translated ? awards.get(translated.getKey()) : null;
    }
    static Component hover(Component label) {
        var topic = award(label);
        return topic == null ? label : label.copy().append("\n").append(topic.description(true).getString().split("\n\n", 2)[0])
            .append("\n").append(Component.translatable("ui.mchjong.result_explanation"));
    }
    public static void openAward(Screen parent, Component label) {
        var topic = award(label);
        if (topic != null) open(parent, label, topic.description(true), topic);
    }
    private static void open(Screen parent, Component label, Component description, Topic topic) {
        Minecraft.getInstance().setScreen(new TableHelpScreen(parent, label, () -> List.of(description), topic == null ? null : topic.diagram(),
            topic != null && handbook != null ? () -> openManual(topic) : null));
    }
    private static MahjongButton settingButton(Screen parent, Component label, Component description, String target, int x, int y, int size) {
        var topic = target == null ? null : pages.get(target);
        var button = size == CheckFlow.LINE_HEIGHT
            ? CheckFlow.helpButton(x, y, label, ignored -> open(parent, label, description, topic))
            : new MahjongButton(x, y, size, size, Component.translatable("rules.mchjong.explanation", label),
                ignored -> open(parent, label, description, topic)).shortCaption(Component.literal("?"));
        button.setTooltip(Tooltip.create(label.copy().append("\n").append(description)));
        return button;
    }
    static MahjongButton setting(Screen parent, Component label, Component description, String target, int x, int y) {
        return settingButton(parent, label, description, target, x, y, 20);
    }
    /** Builds a check-line-sized square {@code ?} help button opening the same help and handbook topic as {@link #setting}. */
    static MahjongButton checkSetting(Screen parent, Component label, Component description, String target, int x, int y) {
        return settingButton(parent, label, description, target, x, y, CheckFlow.LINE_HEIGHT);
    }
    static MahjongButton setting(Screen parent, RiichiRuleOption option, Component label, Component description, int x, int y) {
        return setting(parent, label, description, target(option), x, y);
    }
    /** Builds a check-line-sized square {@code ?} help button for {@code option} sharing its topic mapping with {@link #setting}. */
    static MahjongButton checkSetting(Screen parent, RiichiRuleOption option, Component label, Component description, int x, int y) {
        return checkSetting(parent, label, description, target(option), x, y);
    }
    private static String target(RiichiRuleOption option) {
        return switch (option) {
            case STARTING_POINTS, RETURN_POINTS, UMA_1, UMA_2, UMA_3, UMA_4 -> "manual.mchjong.entry.riichi_presets.scores";
            case TARGET_POINTS, AGARI_YAME, EXTENSION, BANKRUPTCY, TRIPLE_RON_DRAW -> "manual.mchjong.entry.riichi_presets.online";
            case HEAD_BUMP, AWARD_FINAL_DEPOSITS -> "manual.mchjong.entry.riichi_presets.competition";
            case ABORTIVE_DRAWS -> "manual.mchjong.entry.riichi_draws.aborts";
            case SUUKANTSU_PAO, WHOLE_HAND_PAO, PAO_RON_HONBA_BY_DISCARDER, PAO_TSUMO_HONBA_SHARED -> "manual.mchjong.entry.riichi_presets.pao";
            case KUITAN -> "manual.mchjong.entry.riichi_calls.kuitan";
            case IPPATSU -> "manual.mchjong.entry.riichi_yaku.ippatsu";
            case RENHOU_MANGAN -> "manual.mchjong.entry.riichi_yaku.renhou";
            case NAGASHI_MANGAN, NAGASHI_ALLOWS_CALLS -> "manual.mchjong.entry.riichi_yaku.nagashi_mangan";
            case DOUBLE_YAKUMAN, COMPOUND_YAKUMAN -> "manual.mchjong.entry.riichi_yakuman.intro";
            case MIN_HAN, IPPATSU_COUNTS_TOWARD_MINIMUM -> "manual.mchjong.entry.riichi_winning.requirement";
            case MATCH_LENGTH -> "manual.mchjong.entry.riichi_rounds.rounds";
            case FORMAL_TENPAI_IGNORES_MELDS -> "manual.mchjong.entry.riichi_draws.tenpai";
            case URA_DORA, KAN_DORA, RED_FIVES -> "manual.mchjong.entry.riichi_dora.dora";
            case KAZOE_YAKUMAN, KIRIAGE_MANGAN -> "manual.mchjong.entry.riichi_points.limits";
            case DOUBLE_WIND_PAIR_FU -> "manual.mchjong.entry.riichi_points.fu";
            case ROB_CONCEALED_KAN, DELAYED_OPEN_KAN_DORA, REPLACEMENT_CAPACITY -> "manual.mchjong.entry.riichi_kans.after";
            case RIICHI_KAN_KEEPS_MELDS, RIICHI_KAN_KEEPS_YAKU -> "manual.mchjong.entry.riichi_riichi.after";
            case MIN_RIICHI_WALL, NEEDS_RIICHI_DEPOSIT -> "manual.mchjong.entry.riichi_riichi.riichi";
            case DRAWS_CLEAR_FURITEN, CALLS_CLEAR_FURITEN, YAKULESS_FURITEN -> "manual.mchjong.entry.riichi_furiten.clear";
            case ROB_NORTH_WITHOUT_KOKUSHI -> "manual.mchjong.entry.riichi_sanma.north";
            case WASHIZU_HANCHAN -> "manual.mchjong.entry.riichi_washizu.series";
            case WASHIZU_CHALLENGER_STAKE, WASHIZU_DEFENDER_STAKE -> "manual.mchjong.entry.riichi_washizu.stakes";
            default -> "manual.mchjong.entry.riichi_presets.floating"; // Floating placement, shared ranks and the uma matrix.
        };
    }
    static Component pageDescription(String target) { return pages.get(target).description(false); }
}
