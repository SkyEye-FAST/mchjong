package top.skyeyefast.mchjong.datagen;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static top.skyeyefast.mchjong.datagen.SurvivalRecipes.stack;

/** Shared 1.20.1 recipe data; only the loader's mod-presence condition differs. */
final class CreateRecipes {
    private CreateRecipes() {}

    static void generate(GenerateData output, String loader) throws IOException {
        if (!loader.equals("fabric") && !loader.equals("forge")) throw new IllegalArgumentException("Unknown Create loader: " + loader);
        for (var wood : SurvivalRecipes.WOODS) blanks(output, loader, wood, wood + "_planks");
        for (var material : SurvivalRecipes.MATERIALS) blanks(output, loader, material.name(), material.source());
        processing(output, loader, "blank_point_sticks", "cutting", List.of(item("minecraft:bone_block")),
            List.of(stack("point_stick", 32, Map.of("points", 0))));
        processing(output, loader, "blank_scoring_cards", "cutting", List.of(item("minecraft:paper")),
            List.of(stack("scoring_card", 12, Map.of("points", 0))));
        processing(output, loader, "mahjong_dye", "mixing", List.of(item("minecraft:black_dye"), item("minecraft:red_dye"),
            item("minecraft:green_dye"), item("minecraft:blue_dye"), item("minecraft:white_dye")), List.of(stack("mahjong_dye", 2, Map.of())));
        processing(output, loader, "red_dora_dye", "mixing", List.of(item("minecraft:red_dye")), List.of(stack("red_dora_dye", 8, Map.of())));
        processing(output, loader, "undo_dye", "mixing", List.of(item("minecraft:black_dye")), List.of(stack("undo_dye", 8, Map.of())));
        write(output, loader, "printing_plate", Map.of("type", "minecraft:crafting_shaped", "category", "misc",
            "pattern", List.of(" P ", "III"), "key", Map.of("P", item("minecraft:paper"),
                "I", item("minecraft:iron_ingot")), "result", stack("mahjong_printing_plate", 1, Map.of())));
        sequenced(output, loader, "mahjong_box", item("minecraft:chest"), "incomplete_mahjong_box", 1,
            List.of("minecraft:leather", "minecraft:iron_nugget"), "mahjong_box");
        compacting(output, loader, "tile_elevator", List.of(
            item("minecraft:piston"), item("minecraft:copper_ingot"), item("minecraft:iron_ingot"), item("minecraft:redstone")),
            "tile_elevator");
        sequenced(output, loader, "shuffling_mechanism", item("minecraft:hopper"), "incomplete_shuffling_mechanism", 2,
            List.of("minecraft:iron_ingot", "minecraft:copper_ingot", "minecraft:redstone"), "shuffling_mechanism");
        sequenced(output, loader, "electronic_scorer", item("minecraft:iron_ingot"), "incomplete_electronic_scorer", 1,
            List.of("minecraft:copper_ingot", "minecraft:redstone", "minecraft:redstone_torch", "minecraft:glass_pane"), "electronic_scorer");
        write(output, loader, "mahjong_calculator", Map.of("type", "create:deploying",
            "ingredients", List.of(item("mchjong:electronic_scorer"), item("mchjong:mahjong_tile")),
            "results", List.of(stack("mahjong_calculator", 1, Map.of()))));
        compacting(output, loader, "box_magazine", List.of(
            item("minecraft:hopper"), item("minecraft:piston"),
            item("minecraft:copper_ingot"), item("minecraft:copper_ingot"), item("minecraft:iron_ingot"),
            tag("minecraft:planks"), tag("minecraft:planks"), tag("minecraft:planks")),
            "box_magazine");
        compacting(output, loader, "match_monitor", List.of(
            item("mchjong:electronic_scorer"), item("minecraft:comparator"),
            item("minecraft:redstone"), item("minecraft:redstone"),
            item("minecraft:copper_ingot"), item("minecraft:copper_ingot"), item("minecraft:copper_ingot")),
            "match_monitor");
    }

    private static void blanks(GenerateData output, String loader, String material, String source) throws IOException {
        processing(output, loader, "blanks_" + material, "cutting", List.of(item("minecraft:" + source)),
            List.of(stack("mahjong_tile", 24, Map.of("tile", Map.of("face", -1, "material", material, "red", false)))));
    }

    private static void compacting(GenerateData output, String loader, String id, List<?> inputs, String result) throws IOException {
        write(output, loader, id, Map.of("type", "create:compacting", "ingredients", inputs, "results", List.of(stack(result, 1, Map.of()))));
    }

    private static void sequenced(GenerateData output, String loader, String id, Map<String, String> base, String transitionalId,
                                  int loops, List<String> deployed, String result) throws IOException {
        var transitional = stack(transitionalId, 1, Map.of());
        var incomplete = item("mchjong:" + transitionalId);
        var sequence = new ArrayList<Map<String, Object>>();
        for (var part : deployed)
            sequence.add(Map.of("type", "create:deploying", "ingredients", List.of(incomplete, item(part)), "results", List.of(transitional)));
        sequence.add(Map.of("type", "create:pressing", "ingredients", List.of(incomplete), "results", List.of(transitional)));
        write(output, loader, id, Map.of("type", "create:sequenced_assembly", "ingredient", base,
            "transitionalItem", transitional, "loops", loops, "results", List.of(stack(result, 1, Map.of())),
            "sequence", sequence));
    }

    private static void processing(GenerateData output, String loader, String id, String type, List<?> inputs, List<?> outputs) throws IOException {
        write(output, loader, id, Map.of("type", "create:" + type, "ingredients", inputs, "results", outputs, "processingTime", 100));
    }

    private static void write(GenerateData output, String loader, String id, Map<String, ?> recipe) throws IOException {
        var conditional = new LinkedHashMap<String, Object>(recipe);
        if (loader.equals("fabric")) conditional.put("fabric:load_conditions",
            List.of(Map.of("condition", "fabric:all_mods_loaded", "values", List.of("create"))));
        else conditional.put("conditions", List.of(Map.of("type", "forge:mod_loaded", "modid", "create")));
        output.write("data/mchjong/recipes/create/" + id + ".json", conditional);
    }

    private static Map<String, String> item(String id) { return Map.of("item", id); }
    private static Map<String, String> tag(String id) { return Map.of("tag", id); }
}
