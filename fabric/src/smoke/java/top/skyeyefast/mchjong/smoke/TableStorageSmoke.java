package top.skyeyefast.mchjong.smoke;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import top.skyeyefast.mchjong.item.MahjongTableMenu;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Native server menu transactions shared by equipment lifecycle fixtures. */
final class TableStorageSmoke {
    private TableStorageSmoke() {}

    static void verify(ServerPlayer player) {
        var inventory = player.getInventory();
        var saved = java.util.stream.IntStream.range(0, inventory.getContainerSize()).mapToObj(i -> inventory.getItem(i).copy()).toList();
        var position = player.position();
        var mode = player.gameMode.getGameModeForPlayer();
        int selected = inventory.getSelectedSlot();
        var level = player.level();
        var pos = new net.minecraft.core.BlockPos(12, 64, 8);
        var bounds = new net.minecraft.world.phys.AABB(pos).inflate(8);
        var priorDrops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, bounds);
        try {
            player.closeContainer();
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            inventory.clearContent();
            level.setBlock(pos, top.skyeyefast.mchjong.world.MahjongContent.TABLE.defaultBlockState(), 3);
            var table = (MahjongTableBlockEntity) level.getBlockEntity(pos);
            player.teleportTo(level, pos.getX() + .5, pos.getY(), pos.getZ() + 3.5, java.util.Set.of(), 180, 30, false);
            for (int slot = 0; slot < 3; slot++) inventory.setItem(slot,
                top.skyeyefast.mchjong.item.MahjongSupplies.completeBox(top.skyeyefast.mchjong.item.TileMaterial.values()[slot],
                    net.minecraft.world.item.DyeColor.BLUE));
            inventory.setItem(3, new ItemStack(net.minecraft.world.item.Items.STONE));
            var nested = new ItemStack(top.skyeyefast.mchjong.world.MahjongContent.BOX_ITEM);
            nested.set(net.minecraft.core.component.DataComponents.CONTAINER,
                net.minecraft.world.item.component.ItemContainerContents.fromItems(java.util.List.of(
                    new ItemStack(top.skyeyefast.mchjong.world.MahjongContent.BOX_ITEM))));
            inventory.setItem(4, nested);
            inventory.setItem(5, new ItemStack(top.skyeyefast.mchjong.world.MahjongContent.ELECTRONIC_SCORER, 2));
            var menu = open(player, table);
            var expected = snapshot(player, table, menu, bounds);
            int hotbar = MahjongTableMenu.TABLE_SLOTS + 27;
            check(menu.quickMoveStack(player, hotbar + 3).isEmpty() && menu.quickMoveStack(player, hotbar + 4).isEmpty(),
                "Table accepted a non-case or nested case");
            menu.quickMoveStack(player, hotbar);
            menu.quickMoveStack(player, hotbar + 1);
            check(table.equipment().boxes().getContainerSize() == top.skyeyefast.mchjong.world.TableEquipment.BOX_SLOTS
                    && menu.quickMoveStack(player, hotbar + 2).isEmpty(),
                "Table storage accepted a third case");
            check(menu.getSlot(0).getItem().getCount() == 1 && menu.getSlot(1).getItem().getCount() == 1,
                "Case slots stacked cases");
            check(!menu.quickMoveStack(player, hotbar + 5).isEmpty() && table.hasElectronicScorer()
                && menu.getSlot(MahjongTableMenu.SCORER_SLOT).getItem().getCount() == 1,
                "Ordinary table did not accept one electronic scorer");
            check(menu.quickMoveStack(player, hotbar + 5).isEmpty(),
                "Ordinary table accepted a second electronic scorer");
            check(!menu.quickMoveStack(player, MahjongTableMenu.SCORER_SLOT).isEmpty() && !table.hasElectronicScorer(),
                "Ordinary table did not return the electronic scorer");
            menu.clicked(0, 2, ContainerInput.SWAP, player);
            menu.clicked(0, 2, ContainerInput.SWAP, player);
            menu.clicked(0, 0, ContainerInput.PICKUP, player);
            menu.clicked(-999, net.minecraft.world.inventory.AbstractContainerMenu.getQuickcraftMask(0, 0), ContainerInput.QUICK_CRAFT, player);
            for (int slot : new int[]{0, 1})
                menu.clicked(slot, net.minecraft.world.inventory.AbstractContainerMenu.getQuickcraftMask(1, 0), ContainerInput.QUICK_CRAFT, player);
            menu.clicked(-999, net.minecraft.world.inventory.AbstractContainerMenu.getQuickcraftMask(2, 0), ContainerInput.QUICK_CRAFT, player);
            menu.clicked(1, 0, ContainerInput.THROW, player);
            check(expected.equals(snapshot(player, table, menu, bounds)), "Table transfers changed the item/component multiset");
            player.closeContainer();
            check(!menu.stillValid(player) && menu.quickMoveStack(player, 0).isEmpty(), "Closed storage remained usable");
            menu = open(player, table);
            player.teleportTo(level, pos.getX() + 10, pos.getY(), pos.getZ(), java.util.Set.of(), 0, 0, false);
            check(!menu.stillValid(player), "Remote player retained access to table storage");
            player.teleportTo(level, pos.getX() + .5, pos.getY(), pos.getZ() + 3.5, java.util.Set.of(), 180, 30, false);
            check(!menu.stillValid(player), "Returning to range revived an old storage menu");
            player.closeContainer();
            player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
            table.openStorage(player);
            check(!(player.containerMenu instanceof MahjongTableMenu), "Spectator obtained an editable table menu");
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            menu = open(player, table);
            check(!menu.clickMenuButton(player, MahjongTableMenu.PHYSICAL_PAYMENTS_BUTTON) && table.manualPayments(),
                "Ordinary table accepted the Physical Payments switch");
            check(!menu.clickMenuButton(player, MahjongTableMenu.ALTERNATE_BOXES_BUTTON) && !table.equipment().alternateBoxes(),
                "Ordinary table accepted the Alternate Boxes switch");
            player.closeContainer();
            menu = open(player, table);
            level.removeBlockEntity(pos);
            check(!menu.stillValid(player) && menu.quickMoveStack(player, 0).isEmpty(), "Detached table retained inventory authority");
            level.setBlockEntity(table);
            check(!menu.stillValid(player), "Reattaching a table revived its invalidated menu");
            player.closeContainer();
            level.removeBlock(pos, false);
            verifyAutomaticPhysicalPayments(player, level, pos, bounds);
            level.removeBlock(pos, false);
            verifyAutomaticMagazineAndAlternation(player, level, pos, bounds);
        } finally {
            player.closeContainer();
            level.removeBlock(pos, false);
            for (var drop : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, bounds))
                if (!priorDrops.contains(drop)) drop.discard();
            for (int slot = 0; slot < saved.size(); slot++) inventory.setItem(slot, saved.get(slot));
            inventory.setSelectedSlot(selected);
            player.setGameMode(mode);
            player.teleportTo(level, position.x, position.y, position.z, java.util.Set.of(), 0, 0, false);
        }
    }

    private static void verifyAutomaticPhysicalPayments(ServerPlayer player, net.minecraft.server.level.ServerLevel level,
            net.minecraft.core.BlockPos pos, net.minecraft.world.phys.AABB bounds) {
        level.setBlock(pos, top.skyeyefast.mchjong.world.MahjongContent.AUTO_TABLE.defaultBlockState(), 3);
        var table = (MahjongTableBlockEntity) level.getBlockEntity(pos);
        var inventory = player.getInventory();
        inventory.clearContent();
        table.equipment().installCloth(new ItemStack(top.skyeyefast.mchjong.world.MahjongContent.CLOTH_ITEM));
        var dicelessBox = top.skyeyefast.mchjong.item.MahjongSupplies.completeBox(
            top.skyeyefast.mchjong.item.TileMaterial.BONE, net.minecraft.world.item.DyeColor.BLUE);
        var noDiceContents = top.skyeyefast.mchjong.item.MahjongSupplies.contents(dicelessBox);
        noDiceContents.set(top.skyeyefast.mchjong.item.MahjongSupplies.DICE_SLOT, ItemStack.EMPTY);
        top.skyeyefast.mchjong.item.MahjongSupplies.setContents(dicelessBox, noDiceContents);
        table.equipment().boxes().setItem(0, dicelessBox);
        var session = new top.skyeyefast.mchjong.engine.RiichiSession(java.util.UUID.randomUUID(),
            top.skyeyefast.mchjong.engine.RiichiPreset.MAHJONG_SOUL_4.config().with(top.skyeyefast.mchjong.engine.RiichiRuleOption.RED_FIVES, 0), 1);
        check(!table.manualPayments() && table.equipment().prepareSummary(session, true).problems().isEmpty(),
            "Automatic table required dice or payment supplies before Physical Payments was enabled");
        var drawerHit = new net.minecraft.world.phys.BlockHitResult(
            top.skyeyefast.mchjong.world.TableGeometry.world(pos, top.skyeyefast.mchjong.world.TableGeometry.drawerBounds(0).getCenter()),
            top.skyeyefast.mchjong.world.TableGeometry.SIDES[0], pos.south(), false);
        check(table.drawerAt(drawerHit) < 0, "Automatic table exposed drawers before Physical Payments was enabled");

        var menu = open(player, table);
        check(menu.clickMenuButton(player, MahjongTableMenu.PHYSICAL_PAYMENTS_BUTTON) && table.manualPayments() && menu.manualPayments(),
            "Automatic table did not enable Physical Payments");
        player.closeContainer();
        check(table.drawerAt(drawerHit) == 0 && table.canUseSticks(player, 0),
            "Automatic table with Physical Payments did not enable side drawers");
        var problems = table.equipment().prepareSummary(session, true).problems();
        check(problems.contains(top.skyeyefast.mchjong.engine.PreparationProblem.POINT_STICKS)
                && !problems.contains(top.skyeyefast.mchjong.engine.PreparationProblem.DICE),
            "Automatic table with Physical Payments misreported preparation problems: " + problems);

        var stockedDiceless = PointStickMenuSmoke.stockedBox(top.skyeyefast.mchjong.item.TileMaterial.BONE, net.minecraft.world.item.DyeColor.BLUE);
        var stockedContents = top.skyeyefast.mchjong.item.MahjongSupplies.contents(stockedDiceless);
        stockedContents.set(top.skyeyefast.mchjong.item.MahjongSupplies.DICE_SLOT, ItemStack.EMPTY);
        top.skyeyefast.mchjong.item.MahjongSupplies.setContents(stockedDiceless, stockedContents);
        table.equipment().boxes().setItem(0, stockedDiceless);
        check(table.equipment().prepareSummary(session, true).problems().isEmpty(),
            "Automatic table with Physical Payments still required dice");

        var stick = new ItemStack(top.skyeyefast.mchjong.world.MahjongContent.POINT_STICK, 4);
        stick.set(top.skyeyefast.mchjong.item.MahjongComponents.POINTS, 1000);
        PointStickMenuSmoke.put(player, table, 0, stick);
        menu = open(player, table);
        var expected = snapshot(player, table, menu, bounds);
        check(menu.clickMenuButton(player, MahjongTableMenu.PHYSICAL_PAYMENTS_BUTTON) && !table.manualPayments() && !menu.manualPayments(),
            "Automatic table did not turn off Physical Payments");
        check(table.equipment().drawer(0).isEmpty(), "Turning off Physical Payments left items in the drawer");
        check(expected.equals(snapshot(player, table, menu, bounds)),
            "Turning off Physical Payments lost or duplicated drawer contents");
        player.closeContainer();
    }

    private static void verifyAutomaticMagazineAndAlternation(ServerPlayer player, net.minecraft.server.level.ServerLevel level,
            net.minecraft.core.BlockPos pos, net.minecraft.world.phys.AABB bounds) {
        level.setBlock(pos, top.skyeyefast.mchjong.world.MahjongContent.AUTO_TABLE.defaultBlockState(), 3);
        var table = (MahjongTableBlockEntity) level.getBlockEntity(pos);
        var inventory = player.getInventory();
        inventory.clearContent();
        for (int i = 0; i < 4; i++) {
            inventory.setItem(i, top.skyeyefast.mchjong.item.MahjongSupplies.completeBox(
                top.skyeyefast.mchjong.item.TileMaterial.values()[i], net.minecraft.world.item.DyeColor.BLUE));
        }
        inventory.setItem(4, new ItemStack(top.skyeyefast.mchjong.world.MahjongContent.BOX_MAGAZINE, 2));
        var menu = open(player, table);
        var expected = snapshot(player, table, menu, bounds);
        int hotbar = MahjongTableMenu.TABLE_SLOTS + 27;
        check(!menu.getSlot(MahjongTableMenu.ORDINARY_BOX_START).isActive()
                && !menu.getSlot(MahjongTableMenu.SCORER_SLOT).isActive()
                && menu.getSlot(MahjongTableMenu.MAGAZINE_SLOT).isActive(),
            "Automatic table activated ordinary-table slots");
        menu.quickMoveStack(player, hotbar);
        menu.quickMoveStack(player, hotbar + 1);
        check(menu.quickMoveStack(player, hotbar + 2).isEmpty(),
            "Automatic table accepted a third box without a box magazine");
        check(!menu.getSlot(MahjongTableMenu.AUTO_BOX_START + 2).mayPlace(inventory.getItem(2)),
            "Box 3 allowed placement without a box magazine");
        check(!menu.quickMoveStack(player, hotbar + 4).isEmpty() && table.equipment().hasMagazine()
                && menu.getSlot(MahjongTableMenu.MAGAZINE_SLOT).getItem().getCount() == 1,
            "Automatic table did not accept one box magazine");
        check(menu.quickMoveStack(player, hotbar + 4).isEmpty(),
            "Automatic table accepted a second box magazine");
        check(!menu.quickMoveStack(player, hotbar + 2).isEmpty() && !menu.quickMoveStack(player, hotbar + 3).isEmpty(),
            "Automatic table did not accept Box 3 and Box 4 with a magazine installed");
        check(!menu.getSlot(MahjongTableMenu.MAGAZINE_SLOT).mayPickup(player)
                && menu.quickMoveStack(player, MahjongTableMenu.MAGAZINE_SLOT).isEmpty(),
            "Box magazine was removable while Box 3 or Box 4 held a box");
        check(!menu.quickMoveStack(player, MahjongTableMenu.AUTO_BOX_START + 2).isEmpty()
                && !menu.quickMoveStack(player, MahjongTableMenu.AUTO_BOX_START + 3).isEmpty(),
            "Could not empty Box 3 and Box 4");
        check(!menu.quickMoveStack(player, MahjongTableMenu.MAGAZINE_SLOT).isEmpty() && !table.equipment().hasMagazine(),
            "Box magazine remained locked after emptying Box 3 and Box 4");
        check(!menu.quickMoveStack(player, MahjongTableMenu.AUTO_BOX_START).isEmpty()
                && !menu.quickMoveStack(player, MahjongTableMenu.AUTO_BOX_START + 1).isEmpty(),
            "Could not empty Box 1 and Box 2");
        check(menu.clickMenuButton(player, MahjongTableMenu.ALTERNATE_BOXES_BUTTON)
                && table.equipment().alternateBoxes() && menu.alternateBoxes(),
            "Automatic table did not turn on Alternate Boxes");
        check(menu.clickMenuButton(player, MahjongTableMenu.ALTERNATE_BOXES_BUTTON)
                && !table.equipment().alternateBoxes() && !menu.alternateBoxes(),
            "Automatic table did not turn off Alternate Boxes");
        check(expected.equals(snapshot(player, table, menu, bounds)),
            "Automatic table magazine transfers changed the item/component multiset");
        player.closeContainer();
    }

    private static java.util.Map<net.minecraft.nbt.CompoundTag, Integer> snapshot(ServerPlayer player, MahjongTableBlockEntity table,
            MahjongTableMenu menu, net.minecraft.world.phys.AABB bounds) {
        var result = new java.util.HashMap<net.minecraft.nbt.CompoundTag, Integer>();
        java.util.function.Consumer<ItemStack> count = stack -> {
            if (!stack.isEmpty()) result.merge((net.minecraft.nbt.CompoundTag) ItemStack.CODEC.encodeStart(
                net.minecraft.resources.RegistryOps.create(net.minecraft.nbt.NbtOps.INSTANCE, player.registryAccess()),
                stack.copyWithCount(1)).getOrThrow(), stack.getCount(), Integer::sum);
        };
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) count.accept(player.getInventory().getItem(slot));
        for (int slot = 0; slot < top.skyeyefast.mchjong.world.TableEquipment.BOX_SLOTS; slot++) count.accept(table.equipment().boxes().getItem(slot));
        for (int side = 0; side < 4; side++) for (int slot = 0; slot < top.skyeyefast.mchjong.world.TableEquipment.STICK_SLOTS; slot++)
            count.accept(table.equipment().drawer(side).getItem(slot));
        count.accept(table.equipment().scorer().getItem(0));
        count.accept(table.equipment().magazine().getItem(0));
        count.accept(table.equipment().tileBag().getItem(0));
        count.accept(menu.getCarried());
        for (var drop : player.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, bounds)) count.accept(drop.getItem());
        return result;
    }

    private static void check(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }

    static MahjongTableMenu open(ServerPlayer player, MahjongTableBlockEntity table) {
        player.closeContainer();
        table.openStorage(player);
        if (!(player.containerMenu instanceof MahjongTableMenu menu)) throw new IllegalStateException("Table storage did not open");
        return menu;
    }

    static void put(ServerPlayer player, MahjongTableBlockEntity table, int slot, ItemStack source) {
        var menu = open(player, table);
        if (menu.slots.get(slot).hasItem()) throw new IllegalStateException("Fixture storage slot is occupied");
        menu.setCarried(source);
        menu.clicked(slot, 0, ContainerInput.PICKUP, player);
        if (!menu.getCarried().isEmpty()) throw new IllegalStateException("Table did not accept the physical box");
        player.closeContainer();
        player.getInventory().setChanged();
    }

    static void take(ServerPlayer player, MahjongTableBlockEntity table, int slot) {
        var menu = open(player, table);
        if (menu.quickMoveStack(player, slot).isEmpty()) throw new IllegalStateException("Cannot retrieve table box");
        player.closeContainer();
    }

    static void emptyHand(ServerPlayer player) {
        for (int slot = 0; slot < 9; slot++) if (player.getInventory().getItem(slot).isEmpty()) {
            player.getInventory().setSelectedSlot(slot);
            return;
        }
        for (int slot = 9; slot < 36; slot++) if (player.getInventory().getItem(slot).isEmpty()) {
            player.getInventory().setItem(slot, player.getInventory().removeItemNoUpdate(8));
            player.getInventory().setSelectedSlot(8);
            return;
        }
        throw new IllegalStateException("Fixture inventory is full");
    }
}
