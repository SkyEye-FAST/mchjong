package top.skyeyefast.mchjong.compat.ponder;

import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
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
    private static final int TEXT_TIME = 85;

    private MahjongScenes() {}

    static void placement(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, "table_placement", "Placing a Mahjong Table");
        scene.overlay().chaseBoundingBoxOutline(PonderPalette.GREEN, "footprint",
            new AABB(2, 1, 2, 5, 2, 5), TEXT_TIME);
        say(scene, "Leave a clear 3x3 flat area with room above the tabletop", FELT);
        scene.world().showSection(util.select().position(TABLE), Direction.DOWN);
        say(scene, "Place the mahjong table at the center so its frame fills the area", FELT);
        for (int seat = 0; seat < 4; seat++) {
            scene.world().showSection(util.select().position(TableGeometry.stool(TABLE, seat)), Direction.DOWN);
            scene.idle(8);
        }
        say(scene, "Place mahjong stools two blocks from the center on each active side",
            Vec3.atCenterOf(TableGeometry.stool(TABLE, 0)));
        scene.rotateCameraY(90);
        say(scene, "Ordinary and automatic mahjong tables share this layout", FELT);
        scene.markAsFinished();
    }

    static void equipment(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, "table_equipment", "Preparing the Table");
        scene.world().showSection(util.select().fromTo(1, 1, 1, 5, 1, 5), Direction.DOWN);
        ItemStack box = MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE);
        scene.overlay().showControls(CONTROLS, Pointing.DOWN, 75).rightClick().withItem(box);
        say(scene, "Fill a mahjong box with a matching set of 136 tiles for four players or 108 for three", FELT);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class,
            table -> table.equipment().boxes().setItem(0, box.copy()));
        scene.overlay().showControls(CONTROLS, Pointing.DOWN, 75).rightClick();
        say(scene, "Right-click the mahjong table to open storage for up to two mahjong boxes", FELT);
        ItemStack cloth = new ItemStack(MahjongContent.CLOTH_ITEM);
        cloth.set(DataComponents.BASE_COLOR, DyeColor.CYAN);
        scene.overlay().showControls(CONTROLS, Pointing.DOWN, 75).rightClick().withItem(cloth);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class,
            table -> table.equipment().installCloth(cloth));
        say(scene, "Right-click the table with a table cloth to spread it for play", FELT);
        ItemStack stick = new ItemStack(MahjongContent.POINT_STICK);
        stick.set(MahjongComponents.POINTS, 1000);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class,
            table -> table.equipment().drawer(0).setItem(0, stick.copy()));
        Vec3 drawer = TableGeometry.world(TABLE, TableGeometry.drawerBounds(0).getCenter());
        scene.overlay().showControls(CONTROLS, Pointing.DOWN, 75).rightClick().withItem(stick);
        say(scene, "Use the side drawers to store point sticks and pay other players", drawer);
        scene.overlay().showControls(CONTROLS, Pointing.DOWN, 75).rightClick().whileSneaking();
        say(scene, "Sneak and right-click the tabletop with empty hands to retrieve the table cloth", FELT);
        scene.markAsFinished();
    }

    static void playing(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, "table_playing", "Taking Your Seat");
        scene.world().showSection(util.select().fromTo(1, 1, 1, 5, 1, 5), Direction.DOWN);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class, table -> {
            table.equipment().installCloth(new ItemStack(MahjongContent.CLOTH_ITEM));
            table.equipment().boxes().setItem(0, MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE));
        });
        Vec3 stool = Vec3.atCenterOf(TableGeometry.stool(TABLE, 0));
        scene.overlay().showControls(CONTROLS, Pointing.DOWN, 75).rightClick();
        say(scene, "Right-click a mahjong stool to sit down and open the table screen", stool);
        say(scene, "Choose the variant and rule preset in the lobby, then have everyone click Ready", FELT);
        say(scene, "On an ordinary mahjong table, drag tiles to shuffle, build walls and draw", FELT);
        scene.world().setBlock(TABLE, MahjongContent.AUTO_TABLE.defaultBlockState(), false);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class, table -> {
            table.equipment().installCloth(new ItemStack(MahjongContent.CLOTH_ITEM));
            table.equipment().boxes().setItem(0, MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE));
        });
        say(scene, "An automatic mahjong table shuffles, builds walls, deals and draws by itself", FELT);
        say(scene, "Click a hand tile to discard, or use the action buttons for calls and wins", FELT);
        say(scene, "Close the screen to look around while seated, then press Sneak to stand up", stool);
        scene.markAsFinished();
    }

    static void automaticTable(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, "automatic_table", "Using an Automatic Mahjong Table");
        scene.world().showSection(util.select().fromTo(1, 1, 1, 5, 1, 5), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showControls(FELT.add(1.00, 0.48, -1.00), Pointing.DOWN, 75)
            .withItem(new ItemStack(MahjongContent.SHUFFLING_MECHANISM));
        scene.overlay().showControls(FELT.add(-0.82, 0.90, 0.82), Pointing.DOWN, 75)
            .withItem(new ItemStack(MahjongContent.TILE_ELEVATOR));
        scene.overlay().showControls(FELT.add(-1.82, 0.48, 1.82), Pointing.DOWN, 75)
            .withItem(new ItemStack(MahjongContent.ELECTRONIC_SCORER));
        scene.overlay().showText(TEXT_TIME)
            .text("Upgrade an empty ordinary mahjong table with table components; its wood and name stay")
            .pointAt(FELT).placeNearTarget().attachKeyFrame();
        scene.idle(25);
        scene.world().setBlock(TABLE, MahjongContent.AUTO_TABLE.defaultBlockState(), false);
        scene.idle(TEXT_TIME - 15);

        ItemStack cloth = new ItemStack(MahjongContent.CLOTH_ITEM);
        cloth.set(DataComponents.BASE_COLOR, DyeColor.CYAN);
        ItemStack blueBox = MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.BLUE);
        scene.overlay().showControls(FELT.add(0.95, 0.48, -0.95), Pointing.DOWN, 75).rightClick().withItem(cloth);
        scene.overlay().showControls(FELT.add(-0.95, 0.48, 0.95), Pointing.DOWN, 75).withItem(blueBox);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class, table -> {
            table.equipment().installCloth(cloth);
            table.equipment().boxes().setItem(0, blueBox.copy());
        });
        sayNear(scene, "Spread a table cloth and load one complete mahjong box; dice and scoring supplies are unnecessary", FELT);

        ItemStack magazine = new ItemStack(MahjongContent.BOX_MAGAZINE);
        scene.overlay().showControls(FELT.add(-0.85, 0.90, 0.85), Pointing.DOWN, 75).withItem(magazine);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class,
            table -> table.equipment().magazine().setItem(0, magazine.copy()));
        sayNear(scene, "Install a box magazine in table storage to unlock Box 3 and Box 4", FELT);

        ItemStack redBox = MahjongSupplies.completeBox(TileMaterial.BONE, DyeColor.RED);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class, table -> {
            table.equipment().boxes().setItem(1, redBox.copy());
            table.equipment().setAlternateBoxes(true);
        });
        scene.overlay().showControls(FELT.add(0.95, 0.48, -0.95), Pointing.DOWN, 70).withItem(blueBox);
        scene.overlay().showControls(FELT.add(-0.95, 0.48, 0.95), Pointing.DOWN, 70).withItem(redBox);
        sayNear(scene, "With Alternate Boxes enabled, each new hand switches to the next pre-shuffled set...", FELT, 75);
        sayNear(scene, "...cutting the deal from about 3 seconds down to about 1 second", FELT, 75);

        ItemStack stick = new ItemStack(MahjongContent.POINT_STICK);
        stick.set(MahjongComponents.POINTS, 1000);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class, table -> {
            table.equipment().setManualPayments(true);
            table.equipment().drawer(2).setItem(0, stick.copy());
        });
        Vec3 drawer = TableGeometry.world(TABLE, TableGeometry.drawerBounds(2).getCenter());
        scene.overlay().showControls(drawer.add(0, 0.55, 0), Pointing.DOWN, 75).rightClick().withItem(stick);
        sayNear(scene, "Enable Physical Payments to settle hands with point sticks or scoring cards from the drawers", drawer);

        scene.world().setBlock(TABLE, MahjongContent.TABLE.defaultBlockState(), false);
        scene.world().modifyBlockEntity(TABLE, MahjongTableBlockEntity.class, table -> {
            table.equipment().installCloth(cloth);
            table.equipment().scorer().setItem(0, new ItemStack(MahjongContent.ELECTRONIC_SCORER));
        });
        scene.overlay().showControls(FELT.add(-0.85, 0.90, 0.85), Pointing.DOWN, 75)
            .withItem(new ItemStack(MahjongContent.ELECTRONIC_SCORER));
        sayNear(scene, "An electronic scorer in an ordinary mahjong table shows points, the round and wall tiles", FELT);
        scene.markAsFinished();
    }

    static void matchMonitor(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, "match_monitor", "Reading a Mahjong Table with Redstone");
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
        scene.overlay().showControls(belowTop.add(0, 0.15, 0), Pointing.DOWN, 75)
            .withItem(new ItemStack(MahjongContent.MATCH_MONITOR_ITEM));
        say(scene, "Place a match monitor directly below a mahjong table's center to read its public state", belowTop);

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
        say(scene, "Or sneak and right-click a mahjong table to link it within 32 blocks", monitorCenter);

        BlockPos lampPos = new BlockPos(6, 1, 1);
        Vec3 lampCenter = Vec3.atCenterOf(lampPos);
        scene.world().setBlock(lampPos, Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT, true), false);
        scene.world().showSection(util.select().position(lampPos), Direction.DOWN);
        scene.world().modifyBlock(monitorPos, s -> s.setValue(MatchMonitorBlock.POWERED, true), false);
        scene.overlay().showControls(monitorCenter.add(0, 0.65, 0), Pointing.DOWN, 75).rightClick();
        say(scene, "Right-click the monitor to choose a signal; ongoing states output continuous power...", lampCenter);

        scene.world().modifyBlock(monitorPos, s -> s.setValue(MatchMonitorBlock.POWERED, false), false);
        scene.world().modifyBlock(lampPos, s -> s.setValue(RedstoneLampBlock.LIT, false), false);
        scene.overlay().showText(TEXT_TIME).text("...while hand and match completions emit a 1-second pulse")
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
        say(scene, "Seat-specific signals watch one side of the table, or any seat under All Seats", Vec3.atCenterOf(frontStool));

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
        say(scene, "A comparator reads either the remaining wall ratio (15 down to 0) or seated players", new Vec3(5.5, 1.15, 0.5));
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
        sayNear(scene, text, target, TEXT_TIME);
    }

    private static void sayNear(SceneBuilder scene, String text, Vec3 target, int duration) {
        scene.overlay().showText(duration).text(text).pointAt(target).placeNearTarget().attachKeyFrame();
        scene.idle(duration + 10);
    }
}
