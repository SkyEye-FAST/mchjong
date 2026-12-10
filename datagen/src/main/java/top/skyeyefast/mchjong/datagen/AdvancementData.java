package top.skyeyefast.mchjong.datagen;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Minecraft's advancement trees, including vanilla item and crafting criteria. */
final class AdvancementData {
    private static final List<String> NON_WOOD_MATERIALS = SurvivalRecipes.MATERIALS.stream().map(SurvivalRecipes.Material::name).toList();
    private static final List<String> VARIANTS = List.of("riichi", "mcr", "sichuan", "taiwan", "hong_kong", "zung_jung");
    private static final String SUPPLY = "supply_action";
    private static final String HAND = "hand_settled";
    private static final String MATCH = "match_completed";
    private static final Map<String, Object> TILE = tile(31, "bone", false);

    private enum Frame {
        TASK("task", false, 0), GOAL("goal", false, 0), CHALLENGE("challenge", false, 75),
        SECRET_TASK("task", true, 0), SECRET_GOAL("goal", true, 0), SECRET_CHALLENGE("challenge", true, 75);

        final String name;
        final boolean hidden;
        final int xp;

        Frame(String name, boolean hidden, int xp) {
            this.name = name;
            this.hidden = hidden;
            this.xp = xp;
        }
    }

    private final GenerateData output;
    private final String tab;
    private final String background;

    private AdvancementData(GenerateData output, String tab, String background) {
        this.output = output;
        this.tab = tab;
        this.background = "mchjong:textures/furniture/" + background + ".png";
    }

    static void generate(GenerateData output) throws IOException {
        new AdvancementData(output, "basics", "wood_oak").basics();
        new AdvancementData(output, "tales", "felt").tales();
        new AdvancementData(output, "patterns", "wood_cherry").patterns();
        new AdvancementData(output, "miracles", "wood_dark_oak").miracles();
    }

    private void basics() throws IOException {
        node("root", null, Frame.TASK, tile(-1, "bone", false),
            Map.of("tile", inventory("mahjong_tile", Map.of())), false);
        event("print_deck", "root", Frame.TASK, mod("mahjong_box"), SUPPLY);
        var red = new LinkedHashMap<String, Object>();
        for (String material : Stream.concat(SurvivalRecipes.WOODS.stream(), NON_WOOD_MATERIALS.stream()).toList())
            for (int face : new int[]{4, 13, 22})
                red.put(material + "_" + face, inventory("mahjong_tile", tileComponents(face, material, true)));
        node("red_five", "print_deck", Frame.TASK, tile(13, "bone", true), red, false);
        node("undo_red", "red_five", Frame.SECRET_TASK, mod("undo_dye"),
            Map.of("recipe", criterion("minecraft:recipe_crafted", Map.of("recipe_id", "mchjong:undo_red_five"))), false);
        node("crystal_set", "print_deck", Frame.SECRET_GOAL, tile(32, "amethyst", false),
            facts(SUPPLY, "basics/material_collector", List.of("glass", "amethyst")), false);
        node("material_collector", "print_deck", Frame.CHALLENGE, vanilla("amethyst_cluster"),
            facts(SUPPLY, "basics/material_collector", Stream.concat(Stream.of("wood"), NON_WOOD_MATERIALS.stream()).toList()), true);
        var payments = new LinkedHashMap<String, Object>();
        for (int value : new int[]{-10000, 100, 1000, 5000, 10000})
            payments.put("stick_" + (value < 0 ? "debt" : value), inventory("point_stick", Map.of("mchjong:points", value)));
        for (int value : new int[]{-500, 1, 8, 10, 50, 100})
            payments.put("card_" + (value < 0 ? "debt" : value), inventory("scoring_card", Map.of("mchjong:points", value)));
        node("payment_supplies", "print_deck", Frame.TASK, marked("point_stick", 1000), payments, false);
        node("calculator", "print_deck", Frame.TASK, mod("mahjong_calculator"),
            Map.of("item", inventory("mahjong_calculator", Map.of())), false);
        event("closed_book", "calculator", Frame.SECRET_GOAL, vanilla("book"), SUPPLY);
        event("table_ready", "print_deck", Frame.TASK, mod("mahjong_stool"), SUPPLY);
        event("manual_hand", "table_ready", Frame.GOAL, mod("mahjong_table"), HAND);
        event("manual_match", "manual_hand", Frame.GOAL, mod("mahjong_box"), MATCH);
        node("auto_table", "table_ready", Frame.GOAL, mod("automatic_mahjong_table"),
            Map.of("item", inventory("automatic_mahjong_table", Map.of())), false);
        event("review_replay", "table_ready", Frame.TASK, vanilla("writable_book"), SUPPLY);
        event("matches_10", "table_ready", Frame.TASK, vanilla("paper"), MATCH);
        event("matches_50", "matches_10", Frame.GOAL, vanilla("bookshelf"), MATCH);
        event("wins_100", "matches_10", Frame.GOAL, vanilla("emerald"), HAND);
        event("first_places_25", "matches_50", Frame.CHALLENGE, vanilla("gold_block"), MATCH);
        node("all_variants", "table_ready", Frame.CHALLENGE, vanilla("globe_banner_pattern"),
            facts(MATCH, "basics/all_variants", VARIANTS), true);
    }

    private void tales() throws IOException {
        hand("root", null, Frame.TASK, mod("mahjong_table"));
        hand("closed_tsumo", "root", Frame.TASK, vanilla("ender_eye"));
        hand("open_win", "root", Frame.TASK, vanilla("chest"));
        hand("kong_win", "root", Frame.GOAL, vanilla("iron_block"));
        hand("robbing_kong", "kong_win", Frame.SECRET_CHALLENGE, vanilla("tripwire_hook"));
        hand("last_tile_win", "root", Frame.GOAL, vanilla("clock"));
        hand("double_ron", "root", Frame.GOAL, vanilla("crossbow"));
        hand("triple_ron", "double_ron", Frame.SECRET_CHALLENGE, vanilla("firework_rocket"));
        hand("renchan_3", "root", Frame.GOAL, tile(27, "bone", false));
        hand("renchan_5", "renchan_3", Frame.SECRET_CHALLENGE, vanilla("beacon"));
        match("first_place", "root", Frame.TASK, vanilla("gold_ingot"));
        match("win_streak_3", "first_place", Frame.GOAL, vanilla("golden_carrot"));
        match("clean_match", "first_place", Frame.GOAL, vanilla("shield"));
        match("iron_wall", "clean_match", Frame.SECRET_CHALLENGE, vanilla("iron_door"));
        match("comeback_win", "first_place", Frame.SECRET_CHALLENGE, vanilla("totem_of_undying"));
        match("cheap_finisher", "first_place", Frame.SECRET_TASK, marked("point_stick", 100));
        hand("knockout", "root", Frame.GOAL, vanilla("anvil"));
        match("dominate_60k", "first_place", Frame.CHALLENGE, marked("point_stick", 10000));
        match("all_human", "root", Frame.TASK, mod("mahjong_stool"));
        hand("draw_ready", "root", Frame.TASK, vanilla("compass"));
        hand("nine_terminals", "draw_ready", Frame.SECRET_TASK, vanilla("oak_sapling"));
        hand("four_winds", "draw_ready", Frame.SECRET_TASK, vanilla("wind_charge"));
        hand("four_riichi", "draw_ready", Frame.SECRET_GOAL, marked("point_stick", 1000));
        hand("four_kongs", "draw_ready", Frame.SECRET_GOAL, vanilla("piston"));
        hand("nagashi_mangan", "draw_ready", Frame.SECRET_CHALLENGE, vanilla("water_bucket"));
        hand("riichi_dealin", "root", Frame.SECRET_TASK, vanilla("redstone_torch"));
        hand("haitei_dealin", "root", Frame.SECRET_TASK, vanilla("fishing_rod"));
        hand("feed_big_hand", "root", Frame.SECRET_GOAL, vanilla("cake"));
        hand("feed_top_hand", "feed_big_hand", Frame.SECRET_GOAL, vanilla("golden_apple"));
        node("got_busted", "root", Frame.SECRET_TASK, marked("point_stick", -10000),
            Map.of("bust", fact(HAND, "tales/got_busted"), "debt", fact(MATCH, "tales/got_busted")), false);
        hand("liability", "root", Frame.SECRET_GOAL, vanilla("lead"));
        hand("dora_hoarder", "root", Frame.SECRET_GOAL, tile(4, "bone", true));
    }

    private void patterns() throws IOException {
        hand("root", null, Frame.TASK, tile(32, "bone", false));
        hand("riichi_win_any", "root", Frame.TASK, marked("point_stick", 1000));
        hand("riichi_declare", "riichi_win_any", Frame.TASK, vanilla("redstone_torch"));
        hand("ippatsu", "riichi_declare", Frame.GOAL, vanilla("arrow"));
        match("sanma_first", "riichi_win_any", Frame.TASK, tile(30, "bone", false));
        hand("mangan", "riichi_win_any", Frame.GOAL, marked("point_stick", 5000));
        hand("haneman", "mangan", Frame.GOAL, vanilla("rabbit_foot"));
        hand("baiman", "haneman", Frame.GOAL, vanilla("gold_ingot"));
        hand("pinfu_tanyao", "riichi_win_any", Frame.TASK, tile(1, "bone", false));
        hand("sanshoku_ittsu", "riichi_win_any", Frame.TASK, vanilla("rail"));
        hand("ryanpeikou", "sanshoku_ittsu", Frame.GOAL, vanilla("echo_shard"));
        hand("toitoi_triplets", "riichi_win_any", Frame.TASK, tile(33, "bone", false));
        hand("shousangen", "toitoi_triplets", Frame.GOAL, vanilla("dragon_breath"));
        hand("chitoi", "riichi_win_any", Frame.TASK, vanilla("rabbit_hide"));
        hand("chinitsu", "riichi_win_any", Frame.GOAL, vanilla("lapis_block"));
        hand("terminals_family", "riichi_win_any", Frame.GOAL, tile(0, "bone", false));
        hand("mcr_win", "root", Frame.TASK, marked("scoring_card", 8));
        hand("mcr_24", "mcr_win", Frame.GOAL, vanilla("copper_ingot"));
        hand("mcr_48", "mcr_24", Frame.GOAL, vanilla("gold_ingot"));
        hand("mcr_knitted", "mcr_win", Frame.GOAL, vanilla("loom"));
        hand("mcr_reversible", "mcr_win", Frame.SECRET_GOAL, vanilla("glass"));
        hand("sichuan_win", "root", Frame.TASK, tile(19, "oak", false));
        hand("sichuan_4_fan", "sichuan_win", Frame.GOAL, vanilla("magma_cream"));
        hand("sichuan_wind_rain", "sichuan_win", Frame.GOAL, vanilla("water_bucket"));
        hand("sichuan_transfer", "sichuan_wind_rain", Frame.SECRET_GOAL, vanilla("hopper"));
        hand("sichuan_flower_pig", "sichuan_win", Frame.SECRET_TASK, vanilla("poppy"));
        hand("sichuan_jingou", "sichuan_win", Frame.GOAL, vanilla("fishing_rod"));
        hand("taiwan_win", "root", Frame.TASK, tile(17, "bone", false));
        hand("taiwan_three_in_one", "taiwan_win", Frame.TASK, vanilla("bricks"));
        hand("taiwan_8_tai", "taiwan_win", Frame.GOAL, vanilla("amethyst_shard"));
        hand("hk_win", "root", Frame.TASK, tile(29, "bone", false));
        hand("hk_8_faan", "hk_win", Frame.GOAL, vanilla("prismarine_shard"));
        hand("hk_flowers", "hk_win", Frame.GOAL, vanilla("sunflower"));
        hand("zj_win", "root", Frame.TASK, TILE);
        hand("zj_40", "zj_win", Frame.TASK, vanilla("quartz"));
        hand("zj_80", "zj_40", Frame.GOAL, vanilla("quartz_block"));
    }

    private void miracles() throws IOException {
        hand("root", null, Frame.TASK, vanilla("nether_star"));
        hand("double_riichi", "root", Frame.SECRET_CHALLENGE, vanilla("lightning_rod"));
        hand("ura_3", "root", Frame.SECRET_GOAL, vanilla("ender_pearl"));
        hand("sankantsu", "root", Frame.SECRET_CHALLENGE, vanilla("iron_block"));
        hand("sanbaiman", "root", Frame.SECRET_GOAL, vanilla("diamond"));
        hand("yakuman_any", "root", Frame.CHALLENGE, vanilla("enchanted_golden_apple"));
        hand("double_yakuman", "yakuman_any", Frame.SECRET_CHALLENGE, vanilla("dragon_egg"));
        hand("kokushi", "yakuman_any", Frame.SECRET_CHALLENGE, vanilla("ender_chest"));
        hand("suuankou", "yakuman_any", Frame.SECRET_CHALLENGE, vanilla("obsidian"));
        hand("daisangen", "yakuman_any", Frame.SECRET_CHALLENGE, vanilla("dragon_head"));
        hand("sushiihou", "yakuman_any", Frame.SECRET_CHALLENGE, vanilla("wind_charge"));
        hand("tsuuiisou", "yakuman_any", Frame.SECRET_CHALLENGE, tile(31, "quartz", false));
        hand("ryuuiisou", "yakuman_any", Frame.SECRET_CHALLENGE, vanilla("emerald_block"));
        hand("chinroutou", "yakuman_any", Frame.SECRET_CHALLENGE, tile(8, "calcite", false));
        hand("chuuren", "yakuman_any", Frame.SECRET_CHALLENGE, vanilla("glowstone"));
        hand("suukantsu", "yakuman_any", Frame.SECRET_CHALLENGE, vanilla("netherite_block"));
        hand("mcr_88", "root", Frame.SECRET_CHALLENGE, vanilla("diamond_block"));
        hand("sichuan_6_fan", "root", Frame.CHALLENGE, vanilla("blaze_powder"));
        hand("sichuan_dragon_seven", "root", Frame.CHALLENGE, vanilla("dragon_breath"));
        hand("taiwan_16_tai", "root", Frame.CHALLENGE, vanilla("amethyst_cluster"));
        hand("taiwan_flower_win", "root", Frame.SECRET_CHALLENGE, vanilla("pink_petals"));
        hand("hk_limit", "root", Frame.CHALLENGE, vanilla("sea_lantern"));
        hand("hk_kan_kan", "root", Frame.SECRET_CHALLENGE, vanilla("crying_obsidian"));
        hand("zj_160", "root", Frame.CHALLENGE, vanilla("lodestone"));
        hand("zj_limit", "zj_160", Frame.SECRET_CHALLENGE, vanilla("beacon"));
    }

    private void hand(String id, String parent, Frame frame, Map<String, Object> icon) throws IOException {
        event(id, parent, frame, icon, HAND);
    }

    private void match(String id, String parent, Frame frame, Map<String, Object> icon) throws IOException {
        event(id, parent, frame, icon, MATCH);
    }

    private void event(String id, String parent, Frame frame, Map<String, Object> icon, String trigger) throws IOException {
        node(id, parent, frame, icon, Map.of("complete", fact(trigger, tab + "/" + id)), false);
    }

    private void node(String id, String parent, Frame frame, Map<String, Object> icon,
                      Map<String, Object> criteria, boolean all) throws IOException {
        var title = "advancement.mchjong." + tab + "." + id;
        var display = new LinkedHashMap<String, Object>();
        display.put("icon", icon);
        display.put("title", Map.of("translate", title + ".title"));
        display.put("description", Map.of("translate", title + ".description"));
        display.put("frame", frame.name);
        display.put("hidden", frame.hidden);
        display.put("show_toast", parent != null);
        display.put("announce_to_chat", frame.xp != 0);
        var advancement = new LinkedHashMap<String, Object>();
        advancement.put("display", display);
        advancement.put("criteria", criteria);
        var names = criteria.keySet().stream().sorted().toList();
        advancement.put("requirements", all ? names.stream().map(List::of).toList() : List.of(names));
        if (parent == null) display.put("background", background);
        else advancement.put("parent", "mchjong:" + tab + "/" + parent);
        if (frame.xp != 0) advancement.put("rewards", Map.of("experience", frame.xp));
        output.write("data/mchjong/advancement/" + tab + "/" + id + ".json", advancement);
    }

    private static Map<String, Object> facts(String trigger, String prefix, List<String> names) {
        var result = new LinkedHashMap<String, Object>();
        for (String name : names) result.put(name, fact(trigger, prefix + "/" + name));
        return result;
    }

    private static Map<String, Object> fact(String trigger, String event) {
        return criterion("mchjong:" + trigger, Map.of("event", event));
    }

    private static Map<String, Object> inventory(String item, Map<String, Object> components) {
        var predicate = new LinkedHashMap<String, Object>();
        predicate.put("items", "mchjong:" + item);
        if (!components.isEmpty()) predicate.put("components", components);
        return criterion("minecraft:inventory_changed", Map.of("items", List.of(predicate)));
    }

    private static Map<String, Object> criterion(String trigger, Map<String, Object> conditions) {
        return Map.of("trigger", trigger, "conditions", conditions);
    }

    private static Map<String, Object> mod(String item) { return Map.of("id", "mchjong:" + item); }

    private static Map<String, Object> vanilla(String item) { return Map.of("id", "minecraft:" + item); }

    private static Map<String, Object> marked(String item, int value) {
        return Map.of("id", "mchjong:" + item, "components", Map.of("mchjong:points", value));
    }

    private static Map<String, Object> tile(int face, String material, boolean red) {
        return Map.of("id", "mchjong:mahjong_tile", "components", tileComponents(face, material, red));
    }

    private static Map<String, Object> tileComponents(int face, String material, boolean red) {
        return Map.of("mchjong:tile", Map.of("face", face, "material", material, "red", red));
    }
}
