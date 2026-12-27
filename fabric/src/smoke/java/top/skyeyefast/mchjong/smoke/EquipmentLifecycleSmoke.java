package top.skyeyefast.mchjong.smoke;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.RedFives;
import top.skyeyefast.mchjong.item.ChineseDeck;
import top.skyeyefast.mchjong.item.FurnitureWood;
import top.skyeyefast.mchjong.item.MahjongComponents;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileData;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.network.TableSessionControlPayload;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlock;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.MahjongTableItem;
import top.skyeyefast.mchjong.world.MatchMonitorBlock;
import top.skyeyefast.mchjong.world.MatchMonitorBlockEntity;
import top.skyeyefast.mchjong.world.TableGeometry;
import top.skyeyefast.mchjong.world.TableSpaceBlock;

/** Placement, interaction, persistence, break callbacks and explosions in an actual ServerLevel. */
final class EquipmentLifecycleSmoke {
    private static final BlockPos CENTER = new BlockPos(24, 64, 0);
    private static final AABB AREA = new AABB(CENTER).inflate(8);
    private EquipmentLifecycleSmoke() {}

    static void verify(ServerPlayer player) {
        var inventory = player.getInventory();
        var saved = new ArrayList<ItemStack>();
        for (int i = 0; i < inventory.getContainerSize(); i++) saved.add(inventory.getItem(i).copy());
        var position = player.position();
        var mode = player.gameMode.getGameModeForPlayer();
        int selected = inventory.selected;
        var rule = player.serverLevel().getGameRules().getRule(GameRules.RULE_TNT_EXPLOSION_DROP_DECAY);
        boolean decay = rule.get();
        try {
            verifyPreparationProblems();
            player.closeContainer();
            player.setGameMode(GameType.SURVIVAL);
            rule.set(false, player.server);
            for (var block : List.of(MahjongContent.TABLE, MahjongContent.AUTO_TABLE))
                for (int destruction = 0; destruction < 3; destruction++) verifyTable(player, block, destruction);
            verifyMonitorBelowTable(player);
        } finally {
            player.stopRiding();
            player.closeContainer();
            player.setShiftKeyDown(false);
            for (var entity : player.serverLevel().getEntitiesOfClass(ItemEntity.class, AREA)) entity.discard();
            for (int i = 0; i < saved.size(); i++) inventory.setItem(i, saved.get(i));
            inventory.selected = selected;
            player.setGameMode(mode);
            rule.set(decay, player.server);
            player.teleportTo(player.serverLevel(), position.x, position.y, position.z, 0, 0);
        }
    }

    private static void verifyPreparationProblems() {
        var table = new top.skyeyefast.mchjong.world.TableEquipment(() -> {}, () -> true);
        var riichi = new top.skyeyefast.mchjong.engine.RiichiSession(java.util.UUID.randomUUID(),
            top.skyeyefast.mchjong.engine.RiichiPreset.MAHJONG_SOUL_4.config().with(top.skyeyefast.mchjong.engine.RiichiRuleOption.RED_FIVES, 0), 1);
        var mcr = new top.skyeyefast.mchjong.engine.McrSession(java.util.UUID.randomUUID(), 1);
        var sichuan = new top.skyeyefast.mchjong.engine.SichuanSession(java.util.UUID.randomUUID(), 1);
        var box = MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE);
        table.boxes().setItem(0, box);
        check(table.prepareSummary(riichi, true).problems().equals(List.of(top.skyeyefast.mchjong.engine.PreparationProblem.CLOTH)), "Missing cloth diagnosis");
        table.installCloth(new ItemStack(MahjongContent.CLOTH_ITEM));
        check(table.prepareSummary(riichi, true).problems().isEmpty(), "Complete Riichi set rejected");
        check(table.prepareSummary(mcr, true).problems().equals(List.of(top.skyeyefast.mchjong.engine.PreparationProblem.FLOWERS)), "Missing flowers diagnosis");
        check(table.prepareSummary(sichuan, true).problems().isEmpty() && ChineseDeck.select(box, ChineseDeck.Composition.SUITED_ONLY) != null
            && ChineseDeck.select(box, ChineseDeck.Composition.WITH_FLOWERS) == null, "Variant stock admission disagrees with diagnosis");
        var contents = MahjongSupplies.contents(box);
        MahjongComponents.color(contents.get(0), DyeColor.RED);
        MahjongSupplies.setContents(box, contents); table.boxes().setItem(0, box);
        check(table.prepareSummary(riichi, true).problems().equals(List.of(top.skyeyefast.mchjong.engine.PreparationProblem.BACK))
            && table.activeBox() < 0, "Mixed backs admitted");
        table.boxes().setItem(1, MahjongSupplies.completeBox(TileMaterial.GLASS));
        check(table.prepareSummary(riichi, true).problems().isEmpty(), "Spare mismatched case blocked valid stock");
        table.boxes().setItem(1, ItemStack.EMPTY);
        MahjongComponents.color(contents.get(0), DyeColor.BLUE);
        MahjongComponents.tile(contents.get(0), new TileData(0, TileMaterial.GLASS, false));
        MahjongSupplies.setContents(box, contents); table.boxes().setItem(0, box);
        check(table.prepareSummary(riichi, true).problems().equals(List.of(top.skyeyefast.mchjong.engine.PreparationProblem.MATERIAL)), "Mixed material diagnosis");
        MahjongComponents.tile(contents.get(0), new TileData(0, TileMaterial.BONE, false)); contents.get(0).shrink(1);
        MahjongSupplies.setContents(box, contents); table.boxes().setItem(0, box);
        check(table.prepareSummary(riichi, true).problems().equals(List.of(top.skyeyefast.mchjong.engine.PreparationProblem.TILES)), "Missing tile diagnosis");
        check(table.prepareSummary(riichi, false).problems().contains(top.skyeyefast.mchjong.engine.PreparationProblem.POINT_STICKS), "Manual supplies diagnosis");
    }

    private static void verifyTable(ServerPlayer player, MahjongTableBlock block, int destruction) {
        var level = player.serverLevel();
        var inventory = player.getInventory();
        inventory.clearContent();
        inventory.selected = 0;
        player.teleportTo(level, CENTER.getX() + .5, 64, 3.5, 180, 30);
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++)
            level.setBlock(CENTER.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        ItemStack furniture = new ItemStack(block);
        top.skyeyefast.mchjong.item.MahjongComponents.wood(furniture, FurnitureWood.BAMBOO);
        ItemStack expectedFurniture = furniture.copy();
        inventory.setItem(0, furniture);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(CENTER), Direction.UP, CENTER.below(), false);
        int radius = TableGeometry.FOOTPRINT_RADIUS;
        check(radius == 1, "Both tables must retain a 3x3 footprint");
        for (int x : new int[]{-radius, radius}) for (int z : new int[]{-radius, radius}) for (int y = 0; y <= 1; y++) {
            var obstacle = CENTER.offset(x, y, z);
            level.setBlock(obstacle, Blocks.STONE.defaultBlockState(), 3);
            check(((MahjongTableItem) furniture.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, furniture, hit))
                == net.minecraft.world.InteractionResult.FAIL, "An obstructed outer corner allowed placement");
            check(ItemStack.matches(expectedFurniture, furniture) && level.getBlockState(CENTER).isAir(),
                "Rejected placement consumed the item or placed a partial table");
            level.removeBlock(obstacle, false);
        }
        int outside = radius + 1;
        for (int x : new int[]{-outside, outside}) for (int z : new int[]{-outside, outside}) for (int y = 0; y <= 1; y++)
            level.setBlock(CENTER.offset(x, y, z), Blocks.STONE.defaultBlockState(), 3);
        check(((MahjongTableItem) furniture.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, furniture, hit)).consumesAction(),
            "Survival table placement failed");
        check(furniture.isEmpty(), "Placement did not consume the table item");
        for (int x = -outside; x <= outside; x++) for (int z = -outside; z <= outside; z++) {
            if (Math.abs(x) <= radius && Math.abs(z) <= radius) continue;
            check(!level.getBlockState(CENTER.offset(x, 0, z)).is(MahjongContent.SPACE),
                "Compact placement reserved a cell outside its 3x3 footprint");
            if (Math.abs(x) == outside && Math.abs(z) == outside) for (int y = 0; y <= 1; y++) {
                var obstacle = CENTER.offset(x, y, z);
                check(level.getBlockState(obstacle).is(Blocks.STONE), "Placement overwrote a neighboring block");
                level.removeBlock(obstacle, false);
            }
        }
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) if (x != 0 || z != 0) {
            var pos = CENTER.offset(x, 0, z);
            var state = level.getBlockState(pos);
            check(state.is(MahjongContent.SPACE) && TableSpaceBlock.center(pos, state).equals(CENTER),
                "Table footprint lost a cell or its center mapping");
        }
        var table = (MahjongTableBlockEntity) level.getBlockEntity(CENTER);
        check(table.wood() == FurnitureWood.BAMBOO, "Placed table lost its component wood");
        check(table.hasElectronicScorer() == table.automatic(), "New table started with unexpected electronic scorer state");
        level.setBlock(TableGeometry.stool(CENTER, 0), MahjongContent.STOOL.defaultBlockState(), 3);
        var stool = TableGeometry.stool(CENTER, 0);
        level.getBlockState(stool).use(level, player, InteractionHand.MAIN_HAND,
            new BlockHitResult(Vec3.atCenterOf(stool), Direction.UP, stool, false));
        check(player.isPassenger(), "The stool did not find its table");
        top.skyeyefast.mchjong.engine.RiichiSession game = table.participantSession(player);
        check(game != null && !game.equipped() && game.roomView(player.getUUID()).actions().stream()
            .noneMatch(action -> action.type() == top.skyeyefast.mchjong.engine.RoomAction.Type.READY), "Empty table could start a game");

        var complete = PointStickMenuSmoke.stockedBox(TileMaterial.GLASS, DyeColor.CYAN);
        var shortSet = complete.copy();
        var contents = MahjongSupplies.contents(shortSet);
        contents.get(0).shrink(1);
        MahjongSupplies.setContents(shortSet, contents);
        var mixedColor = complete.copy();
        contents = MahjongSupplies.contents(mixedColor);
        top.skyeyefast.mchjong.item.MahjongComponents.color(contents.get(0), DyeColor.BLUE);
        MahjongSupplies.setContents(mixedColor, contents);
        var mixedMaterial = complete.copy();
        contents = MahjongSupplies.contents(mixedMaterial);
        top.skyeyefast.mchjong.item.MahjongComponents.tile(contents.get(0), new TileData(0, TileMaterial.BONE, false));
        MahjongSupplies.setContents(mixedMaterial, contents);
        for (var invalid : List.of(shortSet, mixedColor, mixedMaterial)) {
            var before = invalid.copy();
            int slot0 = top.skyeyefast.mchjong.item.MahjongTableMenu.boxSlot(table.automatic(), 0);
            TableStorageSmoke.put(player, table, slot0, invalid);
            check(ItemStack.matches(before, table.equipment().boxes().getItem(0)) && table.equipment().activeBox() < 0,
                "An incomplete case was altered or treated as a playable set");
            TableStorageSmoke.take(player, table, slot0);
            check(countInventory(player, before) == 1, "The incomplete case could not be recovered intact");
        }
        int slot0 = top.skyeyefast.mchjong.item.MahjongTableMenu.boxSlot(table.automatic(), 0);
        int slot1 = top.skyeyefast.mchjong.item.MahjongTableMenu.boxSlot(table.automatic(), 1);
        var redOnly = MahjongSupplies.stockedBox(RedFives.THREE);
        TableStorageSmoke.put(player, table, slot0, redOnly);
        check(!table.equipment().canSupplyReds(false, RedFives.NONE), "Three-red stock incorrectly supplies no-red play");
        check(table.participantSession(player).rules().redFives() == RedFives.THREE,
            "Three-red stock left the room on an unavailable no-red setting");
        TableStorageSmoke.take(player, table, slot0);
        var first = MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE);
        var firstExpected = first.copy();
        TableStorageSmoke.put(player, table, slot0, first);
        check(table.participantSession(player).rules().redFives() == RedFives.NONE,
            "Replacing three-red stock with no-red stock did not update the room");
        check(first.isEmpty(), "Storage transfer did not move exactly one box");
        var installed = complete.copy();
        TableStorageSmoke.put(player, table, slot1, installed);
        TableStorageSmoke.take(player, table, slot0);
        TableStorageSmoke.take(player, table, slot1);
        TableStorageSmoke.put(player, table, slot0, findInventory(player, complete));
        check(installed.isEmpty() && countInventory(player, firstExpected) == 1, "Moving the cases lost or duplicated their contents");
        check(!table.participantSession(player).equipped(), "Table started without a cloth");
        check(table.roomView(player).equipmentProblems().contains(top.skyeyefast.mchjong.engine.PreparationProblem.CLOTH),
            "Server projection omitted the missing cloth");
        var green = new ItemStack(MahjongContent.CLOTH_ITEM);
        var greenExpected = green.copy();
        table.useEquipment(player, green);
        var red = new ItemStack(MahjongContent.CLOTH_ITEM);
        top.skyeyefast.mchjong.item.MahjongComponents.color(red, DyeColor.RED);
        var redExpected = red.copy();
        table.useEquipment(player, red);
        check(green.isEmpty() && red.isEmpty() && countInventory(player, greenExpected) == 1, "Replacing cloth did not conserve items");

        PointStickMenuSmoke.stockDrawers(table);
        game = table.participantSession(player);
        SeatingFixtures.startPositioned(game, player.getUUID());
        check(!game.lobby(), "Equipped table did not start");
        game.validate();
        var lockedCloth = redExpected.copy();
        table.useEquipment(player, lockedCloth);
        table.openStorage(player);
        check(!(player.containerMenu instanceof top.skyeyefast.mchjong.item.MahjongTableMenu), "Equipment storage opened during a game");
        check(ItemStack.matches(lockedCloth, redExpected)
            && ItemStack.matches(complete, table.equipment().boxes().getItem(0)), "Equipment changed during a game");
        TableStorageSmoke.emptyHand(player);
        player.setShiftKeyDown(true);
        table.removeEquipment(player, Direction.NORTH);
        check(ItemStack.matches(complete, table.equipment().boxes().getItem(0)), "A running game's box was removed");
        player.setShiftKeyDown(false);
        var sticks = new ItemStack(MahjongContent.POINT_STICK, 3);
        top.skyeyefast.mchjong.item.MahjongComponents.points(sticks, 1000);
        var expectedSticks = sticks.copy();
        String scoresBefore = top.skyeyefast.mchjong.engine.TableSessionCodec.save(game);
        if (!table.automatic()) {
            var menu = PointStickMenuSmoke.open(player, table, 0);
            menu.setCarried(sticks);
            menu.clicked(0, 0, net.minecraft.world.inventory.ClickType.PICKUP, player);
            check(menu.getCarried().getCount() == 3 && table.equipment().drawer(0).getItem(0).isEmpty(), "Running table accepted external sticks");
            menu.setCarried(ItemStack.EMPTY);
            player.closeContainer();
        } else {
            table.openSticks(player, 0);
            check(!(player.containerMenu instanceof top.skyeyefast.mchjong.item.PointStickMenu), "Automatic table opened a manual drawer");
        }
        check(scoresBefore.equals(top.skyeyefast.mchjong.engine.TableSessionCodec.save(game)), "Physical sticks changed authoritative points/deposits");
        long exitToken = game.view(player.getUUID()).decision();
        table.sessionControl(player, new TableSessionControlPayload(CENTER, game.tableId(), TableSessionControlPayload.Operation.REQUEST_EXIT, exitToken - 1, false));
        check(!game.lobby() && player.isPassenger(), "A stale exit token changed the game");
        table.sessionControl(player, new TableSessionControlPayload(CENTER, game.tableId(), TableSessionControlPayload.Operation.REQUEST_EXIT, exitToken, false));
        check(game.lobby() && !player.isPassenger(), "Exiting did not release the running table");
        // Native inventory transfers can occupy any hotbar slot.
        if (!table.automatic()) {
            for (int seat = 0; seat < 4; seat++) PointStickMenuSmoke.take(player, table, seat);
            check(table.equipment().drawer(0).isEmpty(), "Drawers did not return their starting stocks");
            player.getInventory().add(expectedSticks.copy());
        }
        TableStorageSmoke.emptyHand(player);
        player.setShiftKeyDown(true);
        table.removeEquipment(player, Direction.UP);
        check(countInventory(player, redExpected) == 1 && !table.equipment().hasCloth(), "Cloth was not removable after exit");
        player.setShiftKeyDown(false);
        TableStorageSmoke.take(player, table, slot0);
        check(countInventory(player, complete) == 1 && table.equipment().boxes().isEmpty(), "Box was not removable after exit");
        TableStorageSmoke.put(player, table, slot0, findInventory(player, complete));
        TableStorageSmoke.put(player, table, slot1, findInventory(player, firstExpected));
        table.useEquipment(player, findInventory(player, redExpected));
        var expectedScorer = new ItemStack(MahjongContent.ELECTRONIC_SCORER);
        var expectedMagazine = new ItemStack(MahjongContent.BOX_MAGAZINE);
        if (!table.automatic()) {
            TableStorageSmoke.put(player, table, top.skyeyefast.mchjong.item.MahjongTableMenu.SCORER_SLOT, expectedScorer.copy());
            check(table.hasElectronicScorer(), "Ordinary table did not activate its installed electronic scorer");
            PointStickMenuSmoke.put(player, table, 0, findInventory(player, expectedSticks).split(3));
        } else {
            var menu = TableStorageSmoke.open(player, table);
            var scorerSlot = menu.getSlot(top.skyeyefast.mchjong.item.MahjongTableMenu.SCORER_SLOT);
            check(!scorerSlot.isActive() && !scorerSlot.mayPlace(expectedScorer),
                "Automatic table exposed or accepted an electronic scorer slot");
            player.closeContainer();
            TableStorageSmoke.put(player, table, top.skyeyefast.mchjong.item.MahjongTableMenu.MAGAZINE_SLOT, expectedMagazine.copy());
        }

        var saved = table.saveWithoutMetadata();
        var loaded = new MahjongTableBlockEntity(CENTER, block.defaultBlockState());
        loaded.setLevel(level);
        loaded.load(saved);
        var restored = loaded.saveWithoutMetadata();
        restored.putByteArray("session", saved.getByteArray("session"));
        check(saved.equals(restored), "Equipment did not survive save/load");
        level.setBlockEntity(loaded);
        player.teleportTo(level, CENTER.getX() + 20, 64, .5, 0, 0);
        if (destruction == 0) level.destroyBlock(CENTER, true);
        else if (destruction == 1) level.destroyBlock(CENTER.offset(radius, 0, radius), true);
        else level.explode(null, CENTER.getX() + .5, CENTER.getY() + .5, CENTER.getZ() + .5, 4, Level.ExplosionInteraction.TNT);
        check(!(level.getBlockEntity(CENTER) instanceof MahjongTableBlockEntity), "Destruction did not remove the table");
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++)
            check(!level.getBlockState(CENTER.offset(x, 0, z)).is(MahjongContent.SPACE), "Orphaned table-space block after destruction");
        loaded.dropEquipment();
        var drops = level.getEntitiesOfClass(ItemEntity.class, AREA);
        var expectedDrops = new ArrayList<>(List.of(expectedFurniture, complete, firstExpected, redExpected));
        if (!loaded.automatic()) {
            expectedDrops.add(expectedScorer);
            expectedDrops.add(expectedSticks);
        } else {
            expectedDrops.add(expectedMagazine);
        }
        for (var expected : expectedDrops) {
            int count = drops.stream().map(ItemEntity::getItem).filter(stack -> ItemStack.isSameItemSameTags(stack, expected))
                .mapToInt(ItemStack::getCount).sum();
            check(count == expected.getCount(), "Destruction " + destruction + " returned " + count + " rather than " + expected);
        }
        for (var drop : drops) drop.discard();
        level.removeBlock(TableGeometry.stool(CENTER, 0), false);
    }

    private static void verifyMonitorBelowTable(ServerPlayer player) {
        var level = player.serverLevel();
        var inventory = player.getInventory();
        inventory.clearContent();
        inventory.selected = 0;
        player.teleportTo(level, CENTER.getX() + .5, 64, 3.5, 180, 30);
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++)
            level.setBlock(CENTER.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        var furniture = new ItemStack(MahjongContent.AUTO_TABLE);
        inventory.setItem(0, furniture);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(CENTER), Direction.UP, CENTER.below(), false);
        check(((MahjongTableItem) furniture.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, furniture, hit)).consumesAction(),
            "Monitor smoke table placement failed");
        var monitorPos = CENTER.below();
        level.setBlock(monitorPos, MahjongContent.MATCH_MONITOR.defaultBlockState(), 3);
        var monitor = (MatchMonitorBlockEntity) level.getBlockEntity(monitorPos);
        var table = (MahjongTableBlockEntity) level.getBlockEntity(CENTER);
        var stool = TableGeometry.stool(CENTER, 0);
        level.setBlock(stool, MahjongContent.STOOL.defaultBlockState(), 3);
        level.getBlockState(stool).use(level, player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(stool), Direction.UP, stool, false));
        table.useEquipment(player, new ItemStack(MahjongContent.CLOTH_ITEM));
        TableStorageSmoke.put(player, table, top.skyeyefast.mchjong.item.MahjongTableMenu.boxSlot(true, 0),
            MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE));
        MatchMonitorBlockEntity.serverTick(level, monitorPos, level.getBlockState(monitorPos), monitor);
        check(!level.getBlockState(monitorPos).getValue(MatchMonitorBlock.POWERED),
            "Match monitor below lobby table emitted redstone power");
        var game = table.participantSession(player);
        SeatingFixtures.startPositioned(game, player.getUUID());
        MatchMonitorBlockEntity.serverTick(level, monitorPos, level.getBlockState(monitorPos), monitor);
        check(level.getBlockState(monitorPos).getValue(MatchMonitorBlock.POWERED)
                && level.getBlockState(monitorPos).getSignal(level, monitorPos, Direction.NORTH) == 15,
            "Match monitor below active table did not power redstone");
        level.destroyBlock(CENTER, true);
        MatchMonitorBlockEntity.serverTick(level, monitorPos, level.getBlockState(monitorPos), monitor);
        check(!level.getBlockState(monitorPos).getValue(MatchMonitorBlock.POWERED)
                && level.getBlockState(monitorPos).getSignal(level, monitorPos, Direction.NORTH) == 0,
            "Match monitor kept redstone power after breaking the table");
        level.setBlock(monitorPos, Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        level.removeBlock(stool, false);
        for (var drop : level.getEntitiesOfClass(ItemEntity.class, AREA)) drop.discard();
    }

    private static int countInventory(ServerPlayer player, ItemStack expected) {
        return java.util.stream.IntStream.range(0, player.getInventory().getContainerSize()).mapToObj(player.getInventory()::getItem)
            .filter(stack -> ItemStack.isSameItemSameTags(stack, expected)).mapToInt(ItemStack::getCount).sum();
    }
    private static ItemStack findInventory(ServerPlayer player, ItemStack expected) {
        return java.util.stream.IntStream.range(0, player.getInventory().getContainerSize()).mapToObj(player.getInventory()::getItem)
            .filter(stack -> ItemStack.isSameItemSameTags(stack, expected)).findFirst().orElseThrow();
    }
    private static void check(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
}
