package top.skyeyefast.mchjong.compat.ponder;

import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.properties.RedstoneSide;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.item.MahjongComponents;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.MatchMonitorBlock;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Storyboards operate only on Ponder's isolated display world. */
final class MahjongScenes {
    private static final BlockPos TABLE = new BlockPos(3, 1, 3);
    private static final Vec3 FELT = new Vec3(3.5, 2.05, 3.5);
    private static final Vec3 CONTROLS = FELT.add(-2, 1.6, 2);
    private static final int TEXT_TIME = 100;

    private MahjongScenes() {}

    static void placement(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, "table_placement", "Placing a mahjong table");
        scene.overlay().chaseBoundingBoxOutline(PonderPalette.GREEN, "footprint",
            new AABB(2, 1, 2, 5, 2, 5), TEXT_TIME);
        say(scene, "Leave a clear 3 × 3 area for the table, with nothing blocking the space above.", FELT);
        scene.world().showSection(util.select().position(TABLE), Direction.DOWN);
        say(scene, "Place the table in the center of the area; its rim reaches into the surrounding blocks.", FELT);
        for (int seat = 0; seat < 4; seat++) {
            scene.world().showSection(util.select().position(TableGeometry.stool(TABLE, seat)), Direction.DOWN);
            scene.idle(8);
        }
        say(scene, "Put one stool two blocks from the center on each side you play on.",
            Vec3.atCenterOf(TableGeometry.stool(TABLE, 0)));
        scene.rotateCameraY(90);
        say(scene, "Both ordinary and automatic tables use this compact layout.", FELT);
        scene.markAsFinished();
    }

    static void equipment(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, "table_equipment", "Preparing the table");
        scene.world().showSection(util.select().fromTo(1, 1, 1, 5, 1, 5), Direction.DOWN);
        ItemStack box = MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE);
        scene.overlay().showControls(CONTROLS, Pointing.DOWN, 80).rightClick().withItem(box);
        say(scene, "Put the tiles your rules need into the box: 136 for four players or 108 for three, all with matching material, backs, and face preset. Spare tiles may stay in the box.", FELT);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class,
            table -> table.equipment().boxes().setItem(0, box.copy()));
        scene.overlay().showControls(CONTROLS, Pointing.DOWN, 80).rightClick();
        say(scene, "Right-click the table to open its storage; it holds up to two boxes.", FELT);
        ItemStack cloth = new ItemStack(MahjongContent.CLOTH_ITEM);
        MahjongComponents.color(cloth, DyeColor.CYAN);
        scene.overlay().showControls(CONTROLS, Pointing.DOWN, 80).rightClick().withItem(cloth);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class,
            table -> table.equipment().installCloth(cloth));
        say(scene, "Right-click the table with a cloth in hand to drape it. With the cloth down and a full set ready, you can start preparing a match.", FELT);
        ItemStack stick = new ItemStack(MahjongContent.POINT_STICK);
        MahjongComponents.points(stick, 1000);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class,
            table -> table.equipment().drawer(0).setItem(0, stick.copy()));
        Vec3 drawer = TableGeometry.world(TABLE, TableGeometry.drawerBounds(0).getCenter());
        scene.overlay().showControls(CONTROLS, Pointing.DOWN, 80).rightClick().withItem(stick);
        say(scene, "Open the side drawer to store every stick denomination and pay players manually during settlement.", drawer);
        say(scene, "While waiting, move boxes in and out through the storage screen. Keep both hands empty and sneak-right-click the tabletop to retrieve the cloth.", FELT);
        scene.markAsFinished();
    }

    static void playing(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, "table_playing", "Taking your seat");
        scene.world().showSection(util.select().fromTo(1, 1, 1, 5, 1, 5), Direction.DOWN);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class, table -> {
            table.equipment().installCloth(new ItemStack(MahjongContent.CLOTH_ITEM));
            table.equipment().boxes().setItem(0, MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE));
        });
        Vec3 stool = Vec3.atCenterOf(TableGeometry.stool(TABLE, 0));
        scene.overlay().showControls(CONTROLS, Pointing.DOWN, 80).rightClick();
        say(scene, "Right-click a stool to sit down and open the table screen; right-click the stool again while seated to reopen it.", stool);
        say(scene, "Pick a three- or four-player preset in the lobby, then have everyone click Ready.", FELT);
        say(scene, "On ordinary tables, sweep the loose tiles to shuffle, drag stacks in front of you to build the wall, then drag tiles from the wall into your hand.", FELT);
        scene.world().setBlock(TABLE, MahjongContent.AUTO_TABLE.defaultBlockState(), false);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class, table -> {
            table.equipment().installCloth(new ItemStack(MahjongContent.CLOTH_ITEM));
            table.equipment().boxes().setItem(0, MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE));
        });
        say(scene, "Automatic tables shuffle, build walls, deal, and draw all by themselves.", FELT);
        say(scene, "Click a table tile to discard it. The screen lists the chi, pon, kan, riichi, and win options available right now.", FELT);
        say(scene, "Close the screen and you can look around while staying seated; press sneak to stand up.", stool);
        scene.markAsFinished();
    }

    static void automaticTable(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, "automatic_table", "Using an automatic mahjong table");
        scene.world().showSection(util.select().fromTo(1, 1, 1, 5, 1, 5), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showControls(FELT.add(1.00, 0.48, -1.00), Pointing.DOWN, 85)
            .withItem(new ItemStack(MahjongContent.SHUFFLING_MECHANISM));
        scene.overlay().showControls(FELT.add(-0.82, 0.90, 0.82), Pointing.DOWN, 85)
            .withItem(new ItemStack(MahjongContent.TILE_ELEVATOR));
        scene.overlay().showControls(FELT.add(-1.82, 0.48, 1.82), Pointing.DOWN, 85)
            .withItem(new ItemStack(MahjongContent.ELECTRONIC_SCORER));
        scene.overlay().showText(TEXT_TIME)
            .text("In a crafting table, upgrade an empty ordinary mahjong table with a shuffling mechanism, two tile elevators, an electronic scorer, two iron ingots and two copper ingots. It keeps its wood and name.")
            .pointAt(FELT).placeNearTarget().attachKeyFrame();
        scene.idle(30);
        scene.world().setBlock(TABLE, MahjongContent.AUTO_TABLE.defaultBlockState(), false);
        scene.idle(TEXT_TIME - 20);

        ItemStack cloth = new ItemStack(MahjongContent.CLOTH_ITEM);
        MahjongComponents.color(cloth, DyeColor.CYAN);
        ItemStack blueBox = MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE);
        scene.overlay().showControls(FELT.add(0.95, 0.48, -0.95), Pointing.DOWN, 80).rightClick().withItem(cloth);
        scene.overlay().showControls(FELT.add(-0.95, 0.48, 0.95), Pointing.DOWN, 80).withItem(blueBox);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class, table -> {
            table.equipment().installCloth(cloth);
            table.equipment().boxes().setItem(0, blueBox.copy());
        });
        sayNear(scene, "An automatic mahjong table shuffles, builds the wall and deals by itself. It needs only a table cloth and a complete set of tiles in a mahjong box, without dice or scoring supplies.", FELT);

        ItemStack magazine = new ItemStack(MahjongContent.BOX_MAGAZINE);
        scene.overlay().showControls(FELT.add(-0.85, 0.90, 0.85), Pointing.DOWN, 80).withItem(magazine);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class,
            table -> table.equipment().magazine().setItem(0, magazine.copy()));
        sayNear(scene, "A box magazine in the table storage adds Box 3 and Box 4. Empty both before removing it.", FELT);

        ItemStack redBox = MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.RED);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class, table -> {
            table.equipment().boxes().setItem(1, redBox.copy());
            table.equipment().setAlternateBoxes(true);
        });
        scene.overlay().showControls(FELT.add(0.95, 0.48, -0.95), Pointing.DOWN, 80).withItem(blueBox);
        scene.overlay().showControls(FELT.add(-0.95, 0.48, 0.95), Pointing.DOWN, 80).withItem(redBox);
        sayNear(scene, "With Alternate Boxes turned on, each new hand uses the next box that holds a complete set for the current rules. That box was shuffled during the previous hand, so the deal takes about 1 second instead of about 3 seconds.", FELT);

        ItemStack stick = new ItemStack(MahjongContent.POINT_STICK);
        MahjongComponents.points(stick, 1000);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class, table -> {
            table.equipment().setManualPayments(true);
            table.equipment().drawer(2).setItem(0, stick.copy());
        });
        Vec3 drawer = TableGeometry.world(TABLE, TableGeometry.drawerBounds(2).getCenter());
        scene.overlay().showControls(drawer.add(0, 0.55, 0), Pointing.DOWN, 80).rightClick().withItem(stick);
        sayNear(scene, "Turn on Physical Payments to settle each hand with point sticks or scoring cards from the drawers, as at an ordinary mahjong table.", drawer);

        scene.world().setBlock(TABLE, MahjongContent.TABLE.defaultBlockState(), false);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class, table -> {
            table.equipment().installCloth(cloth);
            table.equipment().scorer().setItem(0, new ItemStack(MahjongContent.ELECTRONIC_SCORER));
        });
        scene.overlay().showControls(FELT.add(-0.85, 0.90, 0.85), Pointing.DOWN, 80)
            .withItem(new ItemStack(MahjongContent.ELECTRONIC_SCORER));
        sayNear(scene, "An electronic scorer also fits into the table storage of an ordinary mahjong table. During a match, the center of the table then shows each player's points, the round and the tiles remaining in the wall.", FELT);
        scene.markAsFinished();
    }

    static void matchMonitor(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, "match_monitor", "Reading a mahjong table with redstone");
        ElementLink<WorldSectionElement> tableSection = scene.world().showIndependentSection(
            util.select().fromTo(1, 1, 1, 5, 1, 5), Direction.DOWN);
        scene.idle(15);

        BlockPos below = TABLE.below();
        scene.world().moveSection(tableSection, new Vec3(0, 1.3, 0), 12);
        scene.idle(12);
        scene.world().setBlock(below, MahjongContent.MATCH_MONITOR.defaultBlockState()
            .setValue(MatchMonitorBlock.FACING, Direction.NORTH), false);
        Vec3 belowTop = Vec3.atCenterOf(below).add(0, 0.45, 0);
        scene.overlay().chaseBoundingBoxOutline(PonderPalette.GREEN, "below_monitor", new AABB(below), TEXT_TIME);
        scene.overlay().showControls(belowTop.add(0, 0.15, 0), Pointing.DOWN, 80)
            .withItem(new ItemStack(MahjongContent.MATCH_MONITOR_ITEM));
        say(scene, "A match monitor turns the public state of a mahjong table into redstone signals. Place it directly below the center of the table to read that table.", belowTop);

        scene.world().setBlock(below, Blocks.SMOOTH_STONE.defaultBlockState(), false);
        scene.world().moveSection(tableSection, new Vec3(0, -1.3, 0), 12);
        scene.idle(15);

        BlockPos monitorPos = new BlockPos(6, 1, 0);
        Vec3 monitorCenter = Vec3.atCenterOf(monitorPos);
        scene.overlay().showControls(FELT.add(0, 1.0, 0), Pointing.DOWN, 60)
            .rightClick().whileSneaking().withItem(new ItemStack(MahjongContent.MATCH_MONITOR_ITEM));
        scene.world().setBlock(monitorPos, MahjongContent.MATCH_MONITOR.defaultBlockState()
            .setValue(MatchMonitorBlock.FACING, Direction.NORTH), false);
        scene.world().showSection(util.select().position(monitorPos), Direction.DOWN);
        say(scene, "Or hold the monitor, sneak and right-click the table to link it, then place it within 32 blocks in the same dimension.", monitorCenter);

        BlockPos lampPos = new BlockPos(6, 1, 1);
        Vec3 lampCenter = Vec3.atCenterOf(lampPos);
        scene.world().setBlock(lampPos, Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT, true), false);
        scene.world().showSection(util.select().position(lampPos), Direction.DOWN);
        scene.world().modifyBlock(monitorPos, s -> s.setValue(MatchMonitorBlock.POWERED, true), false);
        scene.overlay().showControls(monitorCenter.add(0, 0.65, 0), Pointing.DOWN, 80).rightClick();
        say(scene, "Right-click the monitor to choose its redstone signal. Match in Progress, Turn to Act and Dealer stay on while they apply.", lampCenter);

        scene.world().modifyBlock(monitorPos, s -> s.setValue(MatchMonitorBlock.POWERED, false), false);
        scene.world().modifyBlock(lampPos, s -> s.setValue(RedstoneLampBlock.LIT, false), false);
        scene.overlay().showText(TEXT_TIME).text("Win, Drawn Hand and Match End send a 1-second pulse.")
            .pointAt(lampCenter).attachKeyFrame();
        scene.idle(15);
        scene.world().modifyBlock(monitorPos, s -> s.setValue(MatchMonitorBlock.POWERED, true), false);
        scene.world().modifyBlock(lampPos, s -> s.setValue(RedstoneLampBlock.LIT, true), false);
        scene.idle(20);
        scene.world().modifyBlock(monitorPos, s -> s.setValue(MatchMonitorBlock.POWERED, false), false);
        scene.world().modifyBlock(lampPos, s -> s.setValue(RedstoneLampBlock.LIT, false), false);
        scene.idle(TEXT_TIME - 25);

        BlockPos frontStool = TableGeometry.stool(TABLE, 2);
        scene.world().modifyBlock(monitorPos, s -> s.setValue(MatchMonitorBlock.POWERED, true), false);
        scene.world().modifyBlock(lampPos, s -> s.setValue(RedstoneLampBlock.LIT, true), false);
        scene.overlay().chaseBoundingBoxOutline(PonderPalette.BLUE, "seat_side", new AABB(frontStool), TEXT_TIME);
        say(scene, "Turn to Act, Dealer and Win follow the chosen seat, named by its side of the table. With All Seats, any seat counts.", Vec3.atCenterOf(frontStool));

        BlockPos comparatorPos = new BlockPos(5, 1, 0);
        scene.world().setBlock(comparatorPos, Blocks.COMPARATOR.defaultBlockState()
            .setValue(ComparatorBlock.FACING, Direction.EAST).setValue(ComparatorBlock.POWERED, true), false);
        for (int dx = 0; dx < 5; dx++) {
            BlockPos dustPos = new BlockPos(4 - dx, 1, 0);
            scene.world().setBlock(dustPos, Blocks.REDSTONE_WIRE.defaultBlockState()
                .setValue(RedStoneWireBlock.EAST, RedstoneSide.SIDE)
                .setValue(RedStoneWireBlock.WEST, dx < 4 ? RedstoneSide.SIDE : RedstoneSide.NONE)
                .setValue(RedStoneWireBlock.POWER, 9 - dx), false);
        }
        scene.world().showSection(util.select().fromTo(0, 1, 0, 5, 1, 0), Direction.DOWN);
        say(scene, "In the same screen, choose the comparator output: the share of the wall left to draw, from 15 at the start of a hand down to 0, or the number of occupied seats.", new Vec3(5.5, 1.15, 0.5));
        scene.markAsFinished();
    }

    private static void base(SceneBuilder scene, String id, String title) {
        scene.title(id, title);
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.85f);
        scene.showBasePlate();
        scene.idle(15);
    }

    private static void say(SceneBuilder scene, String text, Vec3 target) {
        scene.overlay().showText(TEXT_TIME).text(text).pointAt(target).attachKeyFrame();
        scene.idle(TEXT_TIME + 10);
    }

    private static void sayNear(SceneBuilder scene, String text, Vec3 target) {
        scene.overlay().showText(TEXT_TIME).text(text).pointAt(target).placeNearTarget().attachKeyFrame();
        scene.idle(TEXT_TIME + 10);
    }
}
