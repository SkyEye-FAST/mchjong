package top.skyeyefast.mchjong.neo;

import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import top.skyeyefast.mchjong.engine.PreparationProblem;
import top.skyeyefast.mchjong.engine.RiichiRuleOption;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.PaymentMedium;
import top.skyeyefast.mchjong.item.MahjongComponents;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.TableEquipment;
import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(EphemeralTestServerProvider.class)
class TableStockTest {
    @Test void diagnosesUseTheSameVariantSubsetAndSingleCaseAdmission(MinecraftServer server) {
        var table = new TableEquipment(() -> {}, () -> false);
        var riichi = new top.skyeyefast.mchjong.engine.RiichiSession(java.util.UUID.randomUUID(),
            RiichiPreset.MAHJONG_SOUL_4.config().with(RiichiRuleOption.RED_FIVES, 0), 1);
        var mcr = new top.skyeyefast.mchjong.engine.McrSession(java.util.UUID.randomUUID(), 1);
        var sichuan = new top.skyeyefast.mchjong.engine.SichuanSession(java.util.UUID.randomUUID(), 1);
        var box = MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE);
        table.boxes().setItem(0, box);
        assertEquals(java.util.List.of(PreparationProblem.CLOTH), table.prepareSummary(riichi, true).problems());
        table.installCloth(new ItemStack(MahjongContent.CLOTH_ITEM));
        assertTrue(table.prepareSummary(riichi, true).problems().isEmpty());
        assertEquals(java.util.List.of(PreparationProblem.FLOWERS), table.prepareSummary(mcr, true).problems());
        assertTrue(table.prepareSummary(sichuan, true).problems().isEmpty());
        assertNotNull(top.skyeyefast.mchjong.item.ChineseDeck.select(box, top.skyeyefast.mchjong.item.ChineseDeck.Composition.SUITED_ONLY));
        assertNull(top.skyeyefast.mchjong.item.ChineseDeck.select(box, top.skyeyefast.mchjong.item.ChineseDeck.Composition.WITH_FLOWERS));
        var contents = MahjongSupplies.contents(box);
        contents.getFirst().set(DataComponents.BASE_COLOR, DyeColor.RED);
        MahjongSupplies.setContents(box, contents);
        table.boxes().setItem(0, box);
        assertEquals(java.util.List.of(PreparationProblem.BACK), table.prepareSummary(riichi, true).problems());
        assertEquals(-1, table.activeBox());
        table.boxes().setItem(1, MahjongSupplies.completeBox(TileMaterial.GLASS));
        assertTrue(table.prepareSummary(riichi, true).problems().isEmpty(), "A spare mismatched case cannot block a valid case");
        table.boxes().setItem(1, ItemStack.EMPTY);
        contents.getFirst().set(DataComponents.BASE_COLOR, DyeColor.BLUE);
        contents.getFirst().set(MahjongComponents.TILE, new top.skyeyefast.mchjong.item.TileData(0, TileMaterial.GLASS, false));
        MahjongSupplies.setContents(box, contents); table.boxes().setItem(0, box);
        assertEquals(java.util.List.of(PreparationProblem.MATERIAL), table.prepareSummary(riichi, true).problems());
        contents.getFirst().set(MahjongComponents.TILE, new top.skyeyefast.mchjong.item.TileData(0, TileMaterial.BONE, false));
        contents.getFirst().shrink(1);
        MahjongSupplies.setContents(box, contents); table.boxes().setItem(0, box);
        assertEquals(java.util.List.of(PreparationProblem.TILES), table.prepareSummary(riichi, true).problems());
        assertTrue(table.prepareSummary(riichi, false).problems().contains(PreparationProblem.POINT_STICKS));
    }

    @Test void fixedKitsTopUpAtomicallyAndRestoreToDrawers(MinecraftServer server) {
        assertEquals(Map.of(100, 10, 1000, 4, 5000, 2, 10000, 1), PaymentMedium.POINT_STICKS.startingKit(25000, false));
        assertEquals(Map.of(100, 10, 1000, 4, 5000, 3, 10000, 1), PaymentMedium.POINT_STICKS.startingKit(30000, false));
        assertEquals(Map.of(100, 10, 1000, 4, 5000, 2, 10000, 2), PaymentMedium.POINT_STICKS.startingKit(35000, false));
        var table = new TableEquipment(() -> {}, () -> false);
        table.selectSession(riichi(false));
        var box = stock(15, 4);
        table.boxes().setItem(0, box);
        assertFalse(table.prepareMatch(false), "Extra large sticks cannot replace missing thousand-point sticks");
        assertTrue(ItemStack.matches(box, table.boxes().getItem(0)));
        for (int seat = 0; seat < 4; seat++) assertTrue(table.drawer(seat).isEmpty());
        table.boxes().setItem(0, stock(16, 4));
        assertTrue(table.prepareMatch(false));
        for (int seat = 0; seat < 4; seat++) {
            var row = table.drawer(seat);
            for (var entry : PaymentMedium.POINT_STICKS.startingKit(25000, false).entrySet()) {
                int count = 0;
                for (int slot = 0; slot < TableEquipment.BUST_SLOT; slot++)
                    if (row.getItem(slot).getOrDefault(MahjongComponents.POINTS, 0).equals(entry.getKey())) count += row.getItem(slot).getCount();
                assertEquals(entry.getValue().intValue(), count);
            }
            assertEquals(-10000, row.getItem(TableEquipment.BUST_SLOT).get(MahjongComponents.POINTS));
        }
        var paid = table.drawer(0).removeItem(1, 1);
        table.drawer(1).setItem(8, paid);
        table.endMatch();
        assertEquals(4, table.drawer(0).getItem(1).getCount());
        assertTrue(table.drawer(1).getItem(8).isEmpty());
        assertEquals(3, MahjongSupplies.contents(table.boxes().getItem(0)).get(MahjongSupplies.DICE_SLOT).getCount());
    }

    @Test void loweringStartingPointsPreservesSurplusSticksUntilRemoved(MinecraftServer server) {
        var table = new TableEquipment(() -> {}, () -> false);
        var session = riichi(false);
        var higher = new RiichiSession(UUID.randomUUID(), session.rules().with(RiichiRuleOption.STARTING_POINTS, 35000), 1);
        var box = stock(16, 4);
        var items = MahjongSupplies.contents(box);
        items.get(MahjongSupplies.TILE_SLOTS + 3).setCount(8);
        MahjongSupplies.setContents(box, items);
        table.boxes().setItem(0, box);
        table.selectSession(higher);
        assertTrue(table.prepareMatch(false));
        table.endMatch();

        var before = table.boxes().getItem(0).copy();
        assertTrue(table.prepareSummary(session, false).problems().contains(PreparationProblem.DRAWER_SPACE));
        assertFalse(table.prepareMatch(false));
        assertFalse(table.matchActive());
        assertTrue(ItemStack.matches(before, table.boxes().getItem(0)));
        for (int seat = 0; seat < 4; seat++) {
            assertEquals(35000, table.drawerPoints(seat));
            assertEquals(10000, table.drawer(seat).removeItem(3, 1).get(MahjongComponents.POINTS));
        }
        assertTrue(table.prepareMatch(false));
        for (int seat = 0; seat < 4; seat++) assertEquals(25000, table.drawerPoints(seat));
    }

    @Test void onlyRulesWithoutBankruptcyRequireBustReserves(MinecraftServer server) {
        var table = new TableEquipment(() -> {}, () -> false);
        table.boxes().setItem(0, stock(16, 0));
        assertTrue(table.prepareSummary(riichi(false), false).problems().contains(PreparationProblem.BUST_STICKS));
        assertFalse(table.prepareMatch(false));
        table.selectSession(riichi(true));
        assertTrue(table.prepareMatch(false));
    }

    @Test void drawerSticksCannotSubstituteForMissingBoxStock(MinecraftServer server) {
        var table = new TableEquipment(() -> {}, () -> false);
        var box = stock(11, 4);
        var drawerStick = new ItemStack(MahjongContent.POINT_STICK, 5);
        drawerStick.set(MahjongComponents.POINTS, 1000);
        table.boxes().setItem(0, box);
        table.drawer(0).setItem(0, drawerStick);

        assertTrue(table.prepareSummary(riichi(false), false).problems().contains(PreparationProblem.POINT_STICKS));
        assertFalse(table.prepareMatch(false));
        assertTrue(ItemStack.matches(box, table.boxes().getItem(0)));
        assertTrue(ItemStack.matches(drawerStick, table.drawer(0).getItem(0)));
    }

    @Test void sharedSelectionAlternatesAcrossUsableBoxesAndRestoresMissingActiveBox(MinecraftServer server) {
        var equipment = new TableEquipment(() -> {}, () -> true);
        var riichiOnly = MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE);
        var mcrGlass = MahjongSupplies.stockedBox(top.skyeyefast.mchjong.engine.RedFives.NONE);
        var contents = MahjongSupplies.contents(mcrGlass);
        for (var stack : contents) if (stack.is(MahjongContent.TILE_ITEM)) {
            var data = MahjongSupplies.tile(stack);
            stack.set(MahjongComponents.TILE, new top.skyeyefast.mchjong.item.TileData(data.face(), TileMaterial.GLASS, data.red()));
            stack.set(DataComponents.BASE_COLOR, DyeColor.RED);
        }
        MahjongSupplies.setContents(mcrGlass, contents);
        equipment.boxes().setItem(0, riichiOnly);
        equipment.boxes().setItem(1, mcrGlass);
        var mcr = new top.skyeyefast.mchjong.engine.McrSession(UUID.randomUUID(), 1);
        assertTrue(equipment.selectSession(mcr));
        assertEquals(1, equipment.activeBox());
        assertEquals(TileMaterial.GLASS, equipment.material());
        assertEquals(DyeColor.RED, equipment.back());
        assertEquals(1, equipment.stock(mcr).boxSlot());
        assertFalse(equipment.advanceActiveBox(), "Alternation is off");

        equipment.setAlternateBoxes(true);
        assertFalse(equipment.advanceActiveBox(), "A single qualifying box stays");
        assertEquals(1, equipment.activeBox());

        var mcrQuartz = MahjongSupplies.stockedBox(top.skyeyefast.mchjong.engine.RedFives.NONE);
        var qContents = MahjongSupplies.contents(mcrQuartz);
        for (var stack : qContents) if (stack.is(MahjongContent.TILE_ITEM)) {
            var data = MahjongSupplies.tile(stack);
            stack.set(MahjongComponents.TILE, new top.skyeyefast.mchjong.item.TileData(data.face(), TileMaterial.QUARTZ, data.red()));
            stack.set(DataComponents.BASE_COLOR, DyeColor.CYAN);
        }
        MahjongSupplies.setContents(mcrQuartz, qContents);
        equipment.boxes().setItem(2, mcrQuartz);
        assertFalse(equipment.advanceActiveBox(), "Box 3 is ignored without a box magazine");
        equipment.magazine().setItem(0, new ItemStack(MahjongContent.BOX_MAGAZINE));
        assertTrue(equipment.advanceActiveBox());
        assertEquals(2, equipment.activeBox());
        assertEquals(TileMaterial.QUARTZ, equipment.material());
        assertTrue(equipment.advanceActiveBox());
        assertEquals(1, equipment.activeBox());
        assertEquals(TileMaterial.GLASS, equipment.material());

        var output = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
            net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess());
        equipment.save(output);
        var saved = output.buildResult();
        saved.remove("active_box");
        var restored = new TableEquipment(() -> {}, () -> true);
        restored.load(net.minecraft.world.level.storage.TagValueInput.create(
            net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), saved));
        restored.selectSession(mcr);
        assertEquals(1, restored.activeBox(), "A save without active_box derives the first qualifying box");
    }

    @Test void washizuRequiresPairedGlassAndOpaqueBoxes(MinecraftServer server) {
        var equipment = new TableEquipment(() -> {}, () -> true);
        equipment.installCloth(new ItemStack(MahjongContent.CLOTH_ITEM));
        var washizu = new RiichiSession(UUID.randomUUID(), RiichiPreset.WASHIZU, 1);

        var opaqueBox = MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE);
        equipment.boxes().setItem(0, opaqueBox);
        equipment.selectSession(washizu);
        assertEquals(-1, equipment.activeBox());
        assertEquals(-1, equipment.glassBox());
        assertNull(equipment.glassAppearance());
        assertNull(equipment.stock(washizu));
        assertEquals(java.util.List.of(PreparationProblem.GLASS_TILES), equipment.prepareSummary(washizu, true).problems());

        var kantoGlass = MahjongSupplies.completeBox(TileMaterial.GLASS, DyeColor.RED);
        var kantoContents = MahjongSupplies.contents(kantoGlass);
        for (var stack : kantoContents) if (stack.is(MahjongContent.TILE_ITEM)) stack.set(MahjongComponents.FACE_PRESET, TileFacePreset.KANTO);
        MahjongSupplies.setContents(kantoGlass, kantoContents);
        equipment.boxes().setItem(1, kantoGlass);
        assertEquals(java.util.List.of(PreparationProblem.FACE), equipment.prepareSummary(washizu, true).problems());

        var glassBox = MahjongSupplies.completeBox(TileMaterial.GLASS, DyeColor.RED);
        var glassContents = MahjongSupplies.contents(glassBox);
        for (var stack : glassContents) if (stack.is(MahjongContent.TILE_ITEM)) stack.setCount(3);
        var firstGlassStack = glassContents.getFirst();
        firstGlassStack.shrink(1);
        MahjongSupplies.setContents(glassBox, glassContents);
        equipment.boxes().setItem(1, glassBox);
        assertEquals(java.util.List.of(PreparationProblem.GLASS_TILES), equipment.prepareSummary(washizu, true).problems());

        firstGlassStack.grow(1);
        MahjongSupplies.setContents(glassBox, glassContents);
        equipment.boxes().setItem(1, glassBox);
        assertTrue(equipment.prepareSummary(washizu, true).problems().isEmpty());
        assertTrue(equipment.prepareSummary(washizu, false).problems().contains(PreparationProblem.TILE_BAG));
        equipment.tileBag().setItem(0, new ItemStack(MahjongContent.TILE_BAG));
        assertFalse(equipment.prepareSummary(washizu, false).problems().contains(PreparationProblem.TILE_BAG));
        assertTrue(equipment.requiresGlassSet());
        assertEquals(0, equipment.activeBox());
        assertEquals(1, equipment.glassBox());
        assertEquals(TileMaterial.BONE, equipment.material());
        assertEquals(DyeColor.BLUE, equipment.back());
        assertNotNull(equipment.glassAppearance());
        assertEquals(TileMaterial.GLASS, equipment.glassAppearance().material());
        assertEquals(DyeColor.RED, equipment.glassAppearance().back());
        assertEquals(TileFacePreset.KANSAI, equipment.glassAppearance().face());
        var stock = equipment.stock(washizu);
        assertNotNull(stock);
        assertEquals(0, stock.boxSlot());
        assertEquals(1, stock.glassBoxSlot());
        assertEquals(equipment.glassAppearance(), stock.glassAppearance());
        assertEquals(136, stock.tiles().size());

        equipment.setAlternateBoxes(true);
        assertFalse(equipment.quickDeal());
        assertFalse(equipment.advanceActiveBox());

        var update = new net.minecraft.nbt.CompoundTag();
        equipment.writeAppearance(update);
        var client = new TableEquipment(() -> {}, () -> true);
        client.load(net.minecraft.world.level.storage.TagValueInput.create(
            net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), update));
        assertEquals(equipment.glassAppearance(), client.glassAppearance());

        var output = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
            net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess());
        equipment.save(output);
        var saved = output.buildResult();
        assertTrue(saved.contains("glass_box"));
        saved.remove("glass_box");
        var restored = new TableEquipment(() -> {}, () -> true);
        restored.load(net.minecraft.world.level.storage.TagValueInput.create(
            net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), saved));
        restored.selectSession(washizu);
        assertEquals(0, restored.activeBox());
        assertEquals(1, restored.glassBox());
        assertTrue(restored.tileBag().getItem(0).is(MahjongContent.TILE_BAG));
        saved.remove("tile_bag");
        restored.load(net.minecraft.world.level.storage.TagValueInput.create(
            net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), saved));
        assertTrue(restored.tileBag().isEmpty(), "A save from before the tile bag has an empty slot");
    }

    @Test void ordinaryPresetStillSelectsSingleBoxWithoutGlassPart(MinecraftServer server) {
        var equipment = new TableEquipment(() -> {}, () -> true);
        equipment.installCloth(new ItemStack(MahjongContent.CLOTH_ITEM));
        equipment.boxes().setItem(0, MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE));
        equipment.boxes().setItem(1, MahjongSupplies.completeBox(TileMaterial.GLASS, DyeColor.RED));

        var washizu = new RiichiSession(UUID.randomUUID(), RiichiPreset.WASHIZU, 1);
        equipment.selectSession(washizu);
        assertEquals(1, equipment.glassBox());
        assertNotNull(equipment.glassAppearance());

        var client = new TableEquipment(() -> {}, () -> true);
        var glassUpdate = new net.minecraft.nbt.CompoundTag();
        equipment.writeAppearance(glassUpdate);
        client.load(net.minecraft.world.level.storage.TagValueInput.create(
            net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), glassUpdate));
        assertNotNull(client.glassAppearance());

        var wrc = new RiichiSession(UUID.randomUUID(), RiichiPreset.WRC, 1);
        assertTrue(equipment.selectSession(wrc));
        assertEquals(0, equipment.activeBox());
        assertEquals(-1, equipment.glassBox());
        assertNull(equipment.glassAppearance());
        assertFalse(equipment.requiresGlassSet());
        assertTrue(equipment.prepareSummary(wrc, true).problems().isEmpty());
        var stock = equipment.stock(wrc);
        assertNotNull(stock);
        assertEquals(0, stock.boxSlot());
        assertEquals(-1, stock.glassBoxSlot());
        assertNull(stock.glassAppearance());

        var ordinaryUpdate = new net.minecraft.nbt.CompoundTag();
        equipment.writeAppearance(ordinaryUpdate);
        assertFalse(ordinaryUpdate.contains("glass_tile_back"));
        client.load(net.minecraft.world.level.storage.TagValueInput.create(
            net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess(), ordinaryUpdate));
        assertNull(client.glassAppearance());

        var output = net.minecraft.world.level.storage.TagValueOutput.createWithContext(
            net.minecraft.util.ProblemReporter.DISCARDING, server.registryAccess());
        equipment.save(output);
        var saved = output.buildResult();
        assertFalse(saved.contains("glass_box"));
    }

    private static RiichiSession riichi(boolean bankruptcy) {
        return new RiichiSession(UUID.randomUUID(),
            RiichiPreset.MAHJONG_SOUL_4.config().with(RiichiRuleOption.BANKRUPTCY, bankruptcy ? 1 : 0), 1);
    }

    private static ItemStack stock(int thousands, int busts) {
        var box = MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE);
        var contents = MahjongSupplies.contents(box);
        int slot = MahjongSupplies.TILE_SLOTS;
        for (int[] supply : new int[][]{{100, 40}, {1000, thousands}, {5000, 8}, {10000, 4}, {-10000, busts}}) {
            var stick = new ItemStack(MahjongContent.POINT_STICK, supply[1]);
            stick.set(MahjongComponents.POINTS, supply[0]);
            contents.set(slot++, stick);
        }
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(contents));
        return box;
    }
}
