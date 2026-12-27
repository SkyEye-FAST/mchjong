package top.skyeyefast.mchjong.smoke;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import top.skyeyefast.mchjong.item.FurnitureWood;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.FurnitureBlockEntity;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Checks requiring a real level/player rather than the datapack-only JUnit server. */
final class SurvivalSmoke {
    private SurvivalSmoke() {}

    static boolean ready(ServerPlayer player) {
        var level = player.serverLevel();
        // A FULL chunk alone is insufficient: hidden entity sections cannot be queried for drops.
        level.setChunkForced(0, 0, true);
        level.setChunkForced(1, 0, true);
        return level.isPositionEntityTicking(new BlockPos(8, 64, 8))
            && level.isPositionEntityTicking(new BlockPos(24, 64, 8))
            && level.isPositionEntityTicking(player.blockPosition());
    }

    static void verify(ServerPlayer player) {
        var level = player.serverLevel();
        ColorRecipesSmoke.verify(player);
        for (var block : List.of(MahjongContent.TABLE, MahjongContent.AUTO_TABLE)) {
            var table = new MahjongTableBlockEntity(BlockPos.ZERO, block.defaultBlockState());
            table.setLevel(level);
            var furniture = new ItemStack(block);
            top.skyeyefast.mchjong.item.MahjongComponents.wood(furniture, FurnitureWood.WARPED);
            table.applyItem(furniture);
            table.equipment().boxes().setItem(0, MahjongSupplies.completeBox(TileMaterial.GLASS, DyeColor.CYAN));
            table.equipment().installCloth(new ItemStack(MahjongContent.CLOTH_ITEM));
            var drops = Block.getDrops(block.defaultBlockState(), level, BlockPos.ZERO, table);
            check(drops.size() == 1 && top.skyeyefast.mchjong.item.MahjongComponents.wood(drops.get(0)) == FurnitureWood.WARPED, "Table loot lost its wood");
            check(MahjongSupplies.contents(drops.get(0)).stream().allMatch(ItemStack::isEmpty) && drops.get(0).getTagElement("BlockEntityTag") == null, "Furniture loot duplicated equipment");
        }
        var stool = new FurnitureBlockEntity(BlockPos.ZERO, MahjongContent.STOOL.defaultBlockState());
        stool.setLevel(level);
        var stack = new ItemStack(MahjongContent.STOOL_ITEM);
        top.skyeyefast.mchjong.item.MahjongComponents.wood(stack, FurnitureWood.CHERRY);
        top.skyeyefast.mchjong.item.MahjongComponents.color(stack, DyeColor.MAGENTA);
        stool.applyItem(stack);
        var drops = Block.getDrops(MahjongContent.STOOL.defaultBlockState(), level, BlockPos.ZERO, stool);
        check(drops.size() == 1 && top.skyeyefast.mchjong.item.MahjongComponents.wood(drops.get(0)) == FurnitureWood.CHERRY
            && top.skyeyefast.mchjong.item.MahjongComponents.color(drops.get(0)) == DyeColor.MAGENTA, "Stool loot lost appearance");
        var blank = new ItemStack(MahjongContent.TILE_ITEM);
        var examples = top.skyeyefast.mchjong.compat.recipes.SupplyRecipeExamples.create(player.serverLevel());
        check(examples.stream().anyMatch(example -> example.output().is(MahjongContent.TILE_ITEM)
            && top.skyeyefast.mchjong.item.MahjongComponents.color(example.output()) != null
            && example.ingredients(0).stream().anyMatch(input -> ItemStack.isSameItemSameTags(input, blank))),
            "Dye recipes omit the undyed blank tile");
        BoxMenuSmoke.verify(player);
        TableStorageSmoke.verify(player);
        PointStickMenuSmoke.verify(player);
        EquipmentLifecycleSmoke.verify(player);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
