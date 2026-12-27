package top.skyeyefast.mchjong.world;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.component.ItemContainerContents;
import top.skyeyefast.mchjong.item.FurnitureWood;
import top.skyeyefast.mchjong.item.MahjongComponents;
import top.skyeyefast.mchjong.item.MahjongSupplyItem;
import top.skyeyefast.mchjong.item.MahjongTileItem;
import top.skyeyefast.mchjong.item.MahjongBoxItem;
import top.skyeyefast.mchjong.item.TileData;

/** Object creation is shared; each loader registers these exact instances. */
public final class MahjongContent {
    public static final String MOD_ID = "mchjong";
    public static final ResourceKey<CreativeModeTab> TAB_KEY = ResourceKey.create(Registries.CREATIVE_MODE_TAB, id("mchjong"));
    public static final MahjongTableBlock TABLE = new MahjongTableBlock(properties("mahjong_table").noOcclusion());
    public static final MahjongTableBlock AUTO_TABLE = new MahjongTableBlock(properties("automatic_mahjong_table").noOcclusion().sound(SoundType.METAL));
    public static final TableSpaceBlock SPACE = new TableSpaceBlock(properties("table_space").noOcclusion().noLootTable());
    public static final MahjongStoolBlock STOOL = new MahjongStoolBlock(properties("mahjong_stool").noOcclusion());
    public static final MatchMonitorBlock MATCH_MONITOR = new MatchMonitorBlock(BlockBehaviour.Properties.of()
        .mapColor(MapColor.COLOR_ORANGE).strength(2.5f).sound(SoundType.COPPER).pushReaction(PushReaction.BLOCK)
        .setId(ResourceKey.create(Registries.BLOCK, id("match_monitor"))));
    public static final Item TABLE_ITEM = new MahjongTableItem(TABLE, furniture("mahjong_table"));
    public static final Item AUTO_TABLE_ITEM = new MahjongTableItem(AUTO_TABLE, furniture("automatic_mahjong_table"));
    public static final Item MATCH_MONITOR_ITEM = new MatchMonitorItem(MATCH_MONITOR, item("match_monitor").useBlockDescriptionPrefix());
    public static final Item CALCULATOR = new MahjongCalculatorItem(item("mahjong_calculator").stacksTo(1));
    public static final Item SCORING_CHART = new ScoringChartItem(item("scoring_chart").component(MahjongComponents.CHART_SIZE, top.skyeyefast.mchjong.item.ScoringChartSize.STANDARD));
    public static final Item STOOL_ITEM = new MahjongStoolItem(STOOL, furniture("mahjong_stool").component(DataComponents.BASE_COLOR, DyeColor.WHITE));
    public static final Item CLOTH_ITEM = new MahjongSupplyItem(item("table_cloth").component(DataComponents.BASE_COLOR, DyeColor.CYAN));
    public static final Item TILE_ITEM = new MahjongTileItem(item("mahjong_tile").component(MahjongComponents.TILE, TileData.BLANK)
        .component(MahjongComponents.FACE_PRESET, top.skyeyefast.mchjong.item.TileFacePreset.KANSAI));
    public static final Item POINT_STICK = new MahjongSupplyItem(item("point_stick").component(MahjongComponents.POINTS, 0));
    public static final Item SCORING_CARD = new MahjongSupplyItem(item("scoring_card").component(MahjongComponents.POINTS, 0));
    public static final Item DICE = new Item(item("dice"));
    public static final Item BOX_ITEM = new MahjongBoxItem(item("mahjong_box").stacksTo(1).component(DataComponents.CONTAINER, ItemContainerContents.EMPTY));
    public static final Item MAHJONG_DYE = new Item(item("mahjong_dye").stacksTo(64));
    public static final Item RED_DORA_DYE = new Item(item("red_dora_dye").stacksTo(64));
    public static final Item UNDO_DYE = new Item(item("undo_dye").stacksTo(64));
    public static final Item CREATIVE_MAHJONG_DYE = new Item(item("creative_mahjong_dye").stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC));
    public static final Item SHUFFLING_MECHANISM = componentItem("shuffling_mechanism", "item.mchjong.shuffling_mechanism.description");
    public static final Item TILE_ELEVATOR = componentItem("tile_elevator", "item.mchjong.tile_elevator.description");
    public static final Item ELECTRONIC_SCORER = componentItem("electronic_scorer", "item.mchjong.electronic_scorer.description");
    public static final Item BOX_MAGAZINE = componentItem("box_magazine", "item.mchjong.box_magazine.description");
    public static final Item TILE_BAG = componentItem("tile_bag", "item.mchjong.tile_bag.description");
    public static final java.util.Map<String, Item> SUPPLIES = java.util.Map.ofEntries(
        java.util.Map.entry("table_cloth", CLOTH_ITEM),
        java.util.Map.entry("mahjong_tile", TILE_ITEM),
        java.util.Map.entry("point_stick", POINT_STICK),
        java.util.Map.entry("scoring_card", SCORING_CARD),
        java.util.Map.entry("mahjong_box", BOX_ITEM),
        java.util.Map.entry("mahjong_dye", MAHJONG_DYE),
        java.util.Map.entry("creative_mahjong_dye", CREATIVE_MAHJONG_DYE),
        java.util.Map.entry("red_dora_dye", RED_DORA_DYE),
        java.util.Map.entry("undo_dye", UNDO_DYE),
        java.util.Map.entry("dice", DICE),
        java.util.Map.entry("shuffling_mechanism", SHUFFLING_MECHANISM),
        java.util.Map.entry("tile_elevator", TILE_ELEVATOR),
        java.util.Map.entry("electronic_scorer", ELECTRONIC_SCORER),
        java.util.Map.entry("box_magazine", BOX_MAGAZINE),
        java.util.Map.entry("tile_bag", TILE_BAG));
    public static BlockEntityType<MahjongTableBlockEntity> TABLE_ENTITY;
    public static BlockEntityType<FurnitureBlockEntity> STOOL_ENTITY;
    public static BlockEntityType<MatchMonitorBlockEntity> MONITOR_ENTITY;
    public static EntityType<SeatEntity> SEAT_ENTITY;
    public static EntityType<ThrownMahjongTile> THROWN_TILE;
    public static EntityType<ScoringChartEntity> SCORING_CHART_ENTITY;
    public static final net.minecraft.world.inventory.MenuType<top.skyeyefast.mchjong.item.MahjongBoxMenu> BOX_MENU =
        new net.minecraft.world.inventory.MenuType<>(top.skyeyefast.mchjong.item.MahjongBoxMenu::new, net.minecraft.world.flag.FeatureFlags.VANILLA_SET);
    public static final net.minecraft.world.inventory.MenuType<top.skyeyefast.mchjong.item.MahjongTableMenu> TABLE_MENU =
        new net.minecraft.world.inventory.MenuType<>(top.skyeyefast.mchjong.item.MahjongTableMenu::new, net.minecraft.world.flag.FeatureFlags.VANILLA_SET);
    public static final net.minecraft.world.inventory.MenuType<top.skyeyefast.mchjong.item.PointStickMenu> STICK_MENU =
        new net.minecraft.world.inventory.MenuType<>(top.skyeyefast.mchjong.item.PointStickMenu::new, net.minecraft.world.flag.FeatureFlags.VANILLA_SET);
    public static final net.minecraft.world.inventory.MenuType<top.skyeyefast.mchjong.item.MatchMonitorMenu> MONITOR_MENU =
        new net.minecraft.world.inventory.MenuType<>(top.skyeyefast.mchjong.item.MatchMonitorMenu::new, net.minecraft.world.flag.FeatureFlags.VANILLA_SET);

    private MahjongContent() {}

    private static Item componentItem(String name, String descriptionKey) {
        return new Item(item(name).stacksTo(64)) {
            // Minecraft 26.1.2 still dispatches item-specific tooltip text through this override.
            @SuppressWarnings("deprecation")
            @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                    Consumer<Component> lines, TooltipFlag flag) {
                lines.accept(Component.translatable(descriptionKey).withStyle(ChatFormatting.GRAY));
            }
        };
    }

    private static Item.Properties furniture(String name) {
        return item(name).useBlockDescriptionPrefix().component(MahjongComponents.WOOD, FurnitureWood.OAK);
    }

    private static Item.Properties item(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(name)));
    }

    private static BlockBehaviour.Properties properties(String name) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.5f).sound(SoundType.WOOD)
            .pushReaction(PushReaction.BLOCK).setId(ResourceKey.create(Registries.BLOCK, id(name)));
    }

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(MOD_ID, path); }
}
