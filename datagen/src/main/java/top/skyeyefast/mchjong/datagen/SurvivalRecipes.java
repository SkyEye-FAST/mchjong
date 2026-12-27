package top.skyeyefast.mchjong.datagen;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small declarative recipe families; recipe IDs are variants, item IDs are not. */
final class SurvivalRecipes {
    static final List<String> WOODS = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak",
        "mangrove", "cherry", "bamboo", "crimson", "warped");
    static final List<String> COLORS = List.of("white", "orange", "magenta", "light_blue", "yellow", "lime",
        "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");
    record Material(String name, String source) {}
    static final List<Material> MATERIALS = List.of(new Material("bone", "bone_block"),
        new Material("quartz", "quartz_block"), new Material("calcite", "calcite"),
        new Material("glass", "glass"), new Material("amethyst", "amethyst_block"));
    private SurvivalRecipes() {}

    static void generate(GenerateData output) throws IOException {
        output.write("data/mchjong/recipes/mahjong_manual.json", Map.of(
            "type", "patchouli:shapeless_book_recipe", "book", "mchjong:guide",
            "ingredients", List.of(item("book"), item("green_dye"), Map.of("item", "mchjong:mahjong_tile")),
            "fabric:load_conditions", List.of(Map.of("condition", "fabric:all_mods_loaded", "values", List.of("patchouli"))),
            "conditions", List.of(Map.of("type", "forge:mod_loaded", "modid", "patchouli"))));
        output.write("data/mchjong/recipes/dice.json", Map.of("type", "minecraft:crafting_shapeless",
            "category", "misc", "ingredients", List.of(item("bone_meal"), item("white_dye"), item("black_dye")),
            "result", stack("dice", 2, Map.of())));
        shaped(output, "shuffling_mechanism", List.of(" I ", "CHC", "RIR"),
            Map.of("I", item("iron_ingot"), "C", item("copper_ingot"), "H", item("hopper"), "R", item("redstone")),
            stack("shuffling_mechanism", 1, Map.of()));
        shaped(output, "tile_elevator", List.of("NPN", "CRC", "NIN"),
            Map.of("N", item("iron_nugget"), "P", item("piston"), "C", item("copper_ingot"),
                "R", item("redstone"), "I", item("iron_ingot")),
            stack("tile_elevator", 1, Map.of()));
        shaped(output, "electronic_scorer", List.of(" G ", "CTC", "IRI"),
            Map.of("G", item("glass_pane"), "T", item("redstone_torch"), "C", item("copper_ingot"),
                "I", item("iron_ingot"), "R", item("redstone")),
            stack("electronic_scorer", 1, Map.of()));
        shaped(output, "box_magazine", List.of("CHC", "IPI", "WWW"),
            Map.of("C", item("copper_ingot"), "H", item("hopper"), "I", item("iron_ingot"),
                "P", item("piston"), "W", Map.of("tag", "minecraft:planks")),
            stack("box_magazine", 1, Map.of()));
        shaped(output, "tile_bag", List.of(" S ", "W W", "WWW"),
            Map.of("S", item("string"), "W", Map.of("tag", "minecraft:wool")),
            stack("tile_bag", 1, Map.of()));
        shaped(output, "match_monitor", List.of("CQC", "RSR", "CCC"),
            Map.of("C", item("copper_ingot"), "Q", item("comparator"), "R", item("redstone"),
                "S", Map.of("item", "mchjong:electronic_scorer")),
            stack("match_monitor", 1, Map.of()));
        output.write("data/mchjong/recipes/mahjong_calculator.json", Map.of("type", "minecraft:crafting_shapeless",
            "category", "misc", "ingredients", List.of(Map.of("item", "mchjong:electronic_scorer"),
                Map.of("item", "mchjong:mahjong_tile")), "result", stack("mahjong_calculator", 1, Map.of())));
        shaped(output, "scoring_chart", List.of("SSS", "PBP", "SSS"),
            Map.of("S", Map.of("tag", "minecraft:wooden_slabs"), "P", item("paper"), "B", item("black_dye")),
            stack("scoring_chart", 1, Map.of()));
        for (String wood : WOODS) {
            var key = Map.of("S", item(wood + "_slab"), "F", item(wood + "_fence"));
            String suffix = wood.equals("oak") ? "" : "_" + wood;
            shaped(output, "mahjong_table" + suffix, List.of("SSS", "S S", "F F"), key,
                stack("mahjong_table", 1, Map.of("wood", wood)));
            for (String color : COLORS)
                shaped(output, "mahjong_stool" + suffix + "_" + color, List.of("CC", "SS", "FF"),
                    Map.of("S", item(wood + "_slab"), "F", item(wood + "_fence"), "C", item(color + "_carpet")),
                    stack("mahjong_stool", 2, Map.of("wood", wood, "color", COLORS.indexOf(color))));
        }
        for (String color : COLORS)
            shaped(output, "table_cloth_" + color, List.of("CCC"), Map.of("C", item(color + "_carpet")),
                stack("table_cloth", 1, Map.of("color", COLORS.indexOf(color))));
        shaped(output, "mahjong_box", List.of("LSL", "SCS", " I "),
            Map.of("S", Map.of("tag", "minecraft:wooden_slabs"), "L", item("leather"),
                "C", item("chest"), "I", item("iron_nugget")), stack("mahjong_box", 1, Map.of()));
        for (String wood : WOODS)
            stonecutting(output, "blanks_" + wood, item(wood + "_planks"), tile(-1, wood, false, 16));
        for (Material material : MATERIALS) {
            stonecutting(output, "blanks_" + material.name, item(material.source), tile(-1, material.name, false, 16));
        }
        stonecutting(output, "blank_point_sticks", item("bone_block"), stack("point_stick", 24, Map.of()));
        output.write("data/mchjong/recipes/blank_scoring_cards.json", Map.of("type", "minecraft:crafting_shapeless",
            "category", "misc", "ingredients", List.of(item("paper"), item("paper"), item("paper")),
            "result", stack("scoring_card", 24, Map.of())));
        output.write("data/mchjong/recipes/mahjong_dye.json", Map.of("type", "minecraft:crafting_shapeless",
            "category", "misc", "ingredients", List.of(item("black_dye"), item("red_dye"), item("green_dye"), item("blue_dye"), item("white_dye")),
            "result", stack("mahjong_dye", 1, Map.of())));
        output.write("data/mchjong/recipes/red_dora_dye.json", Map.of("type", "minecraft:crafting_shapeless",
            "category", "misc", "ingredients", List.of(item("red_dye")), "result", stack("red_dora_dye", 4, Map.of())));
        output.write("data/mchjong/recipes/undo_dye.json", Map.of("type", "minecraft:crafting_shapeless",
            "category", "misc", "ingredients", List.of(item("black_dye")), "result", stack("undo_dye", 4, Map.of())));
        for (String operation : List.of("dye", "red_five", "undo_red_five", "mark_stick", "upgrade_table"))
            output.write("data/mchjong/recipes/" + operation + ".json", Map.of("type", "mchjong:" + operation, "category", "misc"));
    }

    private static void shaped(GenerateData output, String name, List<String> pattern,
                               Map<String, ?> key, Map<String, ?> result) throws IOException {
        var stack = new LinkedHashMap<>(result);
        Object nbt = stack.remove("nbt");
        var recipe = new LinkedHashMap<>(Map.of("type", "mchjong:shaped",
            "category", "misc", "pattern", pattern, "key", key, "result", stack));
        if (nbt != null) recipe.put("result_nbt", nbt);
        output.write("data/mchjong/recipes/" + name + ".json", recipe);
    }
    private static void stonecutting(GenerateData output, String name, Map<String, ?> ingredient,
                                    Map<String, ?> result) throws IOException {
        var recipe = new LinkedHashMap<>(Map.of("type", "mchjong:stonecutting",
            "ingredient", ingredient, "result", result.get("item"), "count", result.get("count")));
        if (result.containsKey("nbt")) recipe.put("result_nbt", result.get("nbt"));
        output.write("data/mchjong/recipes/" + name + ".json", recipe);
    }
    private static Map<String, String> item(String id) { return Map.of("item", "minecraft:" + id); }
    private static Map<String, Object> tile(int face, String material, boolean red, int count) {
        return stack("mahjong_tile", count, Map.of("tile", new java.util.TreeMap<>(Map.of("face", face, "material", material, "red", red))));
    }
    static Map<String, Object> stack(String id, int count, Map<String, ?> components) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("item", "mchjong:" + id);
        result.put("count", count);
        if (!components.isEmpty()) result.put("nbt", new com.google.gson.Gson().toJson(Map.of("mchjong", new java.util.TreeMap<>(components))));
        return result;
    }
}
