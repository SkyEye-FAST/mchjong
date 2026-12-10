package top.skyeyefast.mchjong.datagen;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Static Create recipes only; all component-dependent operations use MahjongSupplies at runtime. */
final class CreateRecipes {
    private CreateRecipes() {}

    static void generate(GenerateData output) throws IOException {
        for (var wood : SurvivalRecipes.WOODS) blanks(output, wood, wood + "_planks");
        for (var material : SurvivalRecipes.MATERIALS) blanks(output, material.name(), material.source());
        processing(output, "blank_point_sticks", "cutting", List.of(item("minecraft:bone_block")),
            List.of(stack("point_stick", 32, Map.of("mchjong:points", 0))));
        processing(output, "blank_scoring_cards", "cutting", List.of(item("minecraft:paper")),
            List.of(stack("scoring_card", 12, Map.of("mchjong:points", 0))));
        processing(output, "mahjong_dye", "mixing", List.of(item("minecraft:black_dye"), item("minecraft:red_dye"),
            item("minecraft:green_dye"), item("minecraft:blue_dye"), item("minecraft:white_dye")), List.of(stack("mahjong_dye", 2, Map.of())));
        processing(output, "red_dora_dye", "mixing", List.of(item("minecraft:red_dye")), List.of(stack("red_dora_dye", 8, Map.of())));
        processing(output, "undo_dye", "mixing", List.of(item("minecraft:black_dye")), List.of(stack("undo_dye", 8, Map.of())));
        write(output, "printing_plate", Map.of("type", "minecraft:crafting_shaped", "category", "misc",
            "pattern", List.of(" P ", "III"), "key", Map.of("P", item("minecraft:paper"),
                "I", item("minecraft:iron_ingot")), "result", stack("mahjong_printing_plate", 1, Map.of())));
        sequenced(output, "mahjong_box", item("minecraft:chest"), "incomplete_mahjong_box", 1,
            List.of("minecraft:leather", "minecraft:iron_nugget"), "mahjong_box");
        compacting(output, "tile_elevator", List.of(
            item("minecraft:piston"), item("minecraft:copper_ingot"), item("minecraft:iron_ingot"), item("minecraft:redstone")),
            "tile_elevator");
        sequenced(output, "shuffling_mechanism", item("minecraft:hopper"), "incomplete_shuffling_mechanism", 2,
            List.of("minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:redstone"), "shuffling_mechanism");
        sequenced(output, "electronic_scorer", item("minecraft:iron_ingot"), "incomplete_electronic_scorer", 1,
            List.of("minecraft:copper_ingot", "minecraft:redstone", "minecraft:redstone_torch", "minecraft:glass_pane"), "electronic_scorer");
        write(output, "mahjong_calculator", Map.of("type", "create:deploying",
            "ingredients", List.of(item("mchjong:electronic_scorer"), item("mchjong:mahjong_tile")),
            "results", List.of(stack("mahjong_calculator", 1, Map.of()))));
        compacting(output, "box_magazine", List.of(
            item("minecraft:hopper"), item("minecraft:piston"),
            item("minecraft:copper_ingot"), item("minecraft:copper_ingot"), item("minecraft:iron_ingot"),
            tag("minecraft:planks"), tag("minecraft:planks"), tag("minecraft:planks")),
            "box_magazine");
        compacting(output, "match_monitor", List.of(
            item("mchjong:electronic_scorer"), item("minecraft:comparator"),
            item("minecraft:redstone"), item("minecraft:redstone"),
            item("minecraft:copper_ingot"), item("minecraft:copper_ingot"), item("minecraft:copper_ingot")),
            "match_monitor");
    }

    private static void blanks(GenerateData output, String material, String source) throws IOException {
        processing(output, "blanks_" + material, "cutting", List.of(item("minecraft:" + source)),
            List.of(stack("mahjong_tile", 24, Map.of("mchjong:tile", Map.of("face", -1, "material", material, "red", false)))));
    }

    private static void compacting(GenerateData output, String id, List<?> inputs, String result) throws IOException {
        write(output, id, Map.of("type", "create:compacting", "ingredients", inputs, "results", List.of(stack(result, 1, Map.of()))));
    }

    private static void sequenced(GenerateData output, String id, Map<String, String> base, String transitionalId,
                                  int loops, List<String> deployed, String result) throws IOException {
        var transitional = stack(transitionalId, 1, Map.of());
        var incomplete = item("mchjong:" + transitionalId);
        var sequence = new ArrayList<Map<String, Object>>();
        for (var part : deployed)
            sequence.add(Map.of("type", "create:deploying", "ingredients", List.of(incomplete, item(part)), "results", List.of(transitional)));
        sequence.add(Map.of("type", "create:pressing", "ingredients", List.of(incomplete), "results", List.of(transitional)));
        write(output, id, Map.of("type", "create:sequenced_assembly", "ingredient", base,
            "transitional_item", transitional, "loops", loops, "results", List.of(stack(result, 1, Map.of())),
            "sequence", sequence));
    }

    private static void processing(GenerateData output, String id, String type, List<?> inputs, List<?> outputs) throws IOException {
        write(output, id, Map.of("type", "create:" + type, "ingredients", inputs, "results", outputs, "processing_time", 100));
    }

    private static void write(GenerateData output, String id, Map<String, ?> recipe) throws IOException {
        var conditional = new LinkedHashMap<String, Object>(recipe);
        conditional.put("neoforge:conditions", List.of(Map.of("type", "neoforge:mod_loaded", "modid", "create")));
        output.write("data/mchjong/recipe/create/" + id + ".json", conditional);
    }

    private static Map<String, String> item(String id) { return Map.of("item", id); }
    private static Map<String, String> tag(String id) { return Map.of("tag", id); }
    private static Map<String, Object> stack(String id, int count, Map<String, ?> components) {
        return components.isEmpty() ? Map.of("id", "mchjong:" + id, "count", count)
            : Map.of("id", "mchjong:" + id, "count", count, "components", components);
    }
}
