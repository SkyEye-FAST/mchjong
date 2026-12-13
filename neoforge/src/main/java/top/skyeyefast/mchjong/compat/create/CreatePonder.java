package top.skyeyefast.mchjong.compat.create;

import java.util.List;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.deployer.DeployerBlock;
import com.simibubi.create.content.kinetics.deployer.DeployerBlockEntity;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.simibubi.create.content.kinetics.press.PressingBehaviour;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlock;
import com.simibubi.create.content.redstone.nixieTube.NixieTubeBlock;
import com.simibubi.create.content.redstone.nixieTube.NixieTubeBlockEntity;
import com.simibubi.create.content.trains.display.FlapDisplayBlock;
import com.simibubi.create.api.behaviour.display.DisplaySource;
import com.simibubi.create.content.trains.display.FlapDisplayBlockEntity;
import com.simibubi.create.content.trains.display.FlapDisplayLayout;
import com.simibubi.create.content.trains.display.FlapDisplaySection;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.compat.ponder.MchjongPonder;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileData;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.MatchMonitorBlock;

/** One optional extension of the existing plugin; all mutations stay inside the Ponder world. */
public final class CreatePonder implements PonderPlugin {
    private static final ResourceLocation TAG = MahjongContent.id("mahjong_workshop");
    private static final BlockPos BASIN = new BlockPos(3, 1, 3);
    private static final Vec3 TARGET = Vec3.atCenterOf(BASIN);

    public static void register() { MchjongPonder.register(new CreatePonder()); }
    @Override public String getModId() { return MahjongContent.MOD_ID; }
    private static List<Item> entries() {
        return List.of(CreateCompat.PRINTING_PLATE.get(), CreateCompat.INCOMPLETE_BOX.get(),
            MahjongContent.MAHJONG_DYE, MahjongContent.RED_DORA_DYE, MahjongContent.UNDO_DYE);
    }
    private static List<Item> componentEntries() {
        return List.of(MahjongContent.SHUFFLING_MECHANISM, MahjongContent.TILE_ELEVATOR,
            MahjongContent.ELECTRONIC_SCORER, MahjongContent.BOX_MAGAZINE, MahjongContent.MATCH_MONITOR_ITEM,
            MahjongContent.CALCULATOR, CreateCompat.INCOMPLETE_SHUFFLING_MECHANISM.get(),
            CreateCompat.INCOMPLETE_ELECTRONIC_SCORER.get());
    }
    @Override public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        var items = helper.withKeyFunction(BuiltInRegistries.ITEM::getKey);
        for (var item : entries()) {
            items.addStoryBoard(item, "workshop", CreatePonder::production, TAG);
            items.addStoryBoard(item, "workshop", CreatePonder::dyeing, TAG);
        }
        for (var item : componentEntries()) {
            items.addStoryBoard(item, "workshop", CreatePonder::components, TAG);
        }
        items.addStoryBoard(MahjongContent.MATCH_MONITOR_ITEM, "workshop", CreatePonder::displayLink, TAG);
    }
    @Override public void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {
        helper.registerTag(TAG).title("Mahjong Workshop").description("Automated printing, dyeing and packing")
            .item(CreateCompat.PRINTING_PLATE.get()).addToIndex().register();
        for (var item : entries()) helper.addTagToComponent(BuiltInRegistries.ITEM.getKey(item), TAG);
        for (var item : componentEntries()) helper.addTagToComponent(BuiltInRegistries.ITEM.getKey(item), TAG);
    }

    private static void production(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, util, "workshop_production", "Producing Mahjong Supplies", false);
        scene.world().setBlock(new BlockPos(1, 1, 3), AllBlocks.MECHANICAL_SAW.getDefaultState()
            .setValue(com.simibubi.create.content.kinetics.saw.SawBlock.FACING, Direction.UP), false);
        scene.world().showSection(util.select().position(1, 1, 3), Direction.DOWN);
        new com.simibubi.create.foundation.ponder.CreateSceneBuilder(scene).world().setKineticSpeed(util.select().position(1, 1, 3), 32);
        show(scene, new ItemStack(Items.BONE_BLOCK, 6));
        say(scene, "A mechanical saw cuts 24 unengraved tiles per block (6 make 144), or 32 blank point sticks from a bone block");
        show(scene, new ItemStack(MahjongContent.MAHJONG_DYE, 2));
        say(scene, "Mix five dye colors into two Mahjong Dyes, or dilute red and black into Red Dora and Undo Dyes");
        scene.world().setBlock(new BlockPos(5, 3, 3), AllBlocks.DEPLOYER.getDefaultState()
            .setValue(com.simibubi.create.content.kinetics.deployer.DeployerBlock.FACING, Direction.DOWN), false);
        scene.world().setBlock(new BlockPos(5, 1, 3), AllBlocks.DEPOT.getDefaultState(), false);
        scene.world().showSection(util.select().fromTo(5, 1, 3, 5, 3, 3), Direction.DOWN);
        show(scene, new ItemStack(CreateCompat.INCOMPLETE_BOX.get()));
        say(scene, "Deployers add leather and an iron nugget to a chest, then a mechanical press forms a mahjong box without wooden slabs");
        var blank = MahjongSupplies.tile(new TileData(-1, TileMaterial.BONE, false), 64);
        var plate = new ItemStack(CreateCompat.PRINTING_PLATE.get());
        var inputs = List.of(blank, blank.copy(), blank.copyWithCount(16), new ItemStack(MahjongContent.BOX_ITEM),
            new ItemStack(MahjongContent.MAHJONG_DYE), plate);
        scene.world().modifyBlockEntity(BASIN, BasinBlockEntity.class, basin -> {
            for (int i = 0; i < inputs.size(); i++) basin.inputInventory.setStackInSlot(i, inputs.get(i).copy());
        });
        show(scene, plate);
        say(scene, "Under a mechanical press, an empty mahjong box, 144 matching blanks, Mahjong Dye and a printing plate print Kansai faces...");
        var printed = CreateProcessing.pressing(inputs).outputs().getFirst();
        scene.world().modifyBlockEntity(BASIN.above(2), com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity.class,
            press -> press.getPressingBehaviour().start(com.simibubi.create.content.kinetics.press.PressingBehaviour.Mode.BASIN));
        scene.idle(30);
        scene.world().modifyBlockEntity(BASIN, BasinBlockEntity.class, basin -> {
            basin.inputInventory.clearContent();
            basin.getOutputInventory().setStackInSlot(0, printed.copy());
            basin.getOutputInventory().setStackInSlot(1, plate.copy());
        });
        show(scene, printed);
        say(scene, "...outputting the filled mahjong box and returning the printing plate for the next batch");
        say(scene, "A mechanical press and basin also pack tiles, marked point sticks and dice into a mahjong box");
        scene.markAsFinished();
    }

    private static void dyeing(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, util, "workshop_dyeing", "Dyeing Tiles and Point Sticks", true);
        var box = MahjongSupplies.completeBox(TileMaterial.BONE);
        scene.world().modifyBlockEntity(BASIN, BasinBlockEntity.class, basin -> {
            basin.inputInventory.setStackInSlot(0, box.copy());
            basin.inputInventory.setStackInSlot(1, box.copy());
            basin.inputInventory.setStackInSlot(2, new ItemStack(Items.BLUE_DYE));
        });
        show(scene, new ItemStack(Items.BLUE_DYE));
        say(scene, "In a basin, a mechanical mixer uses one dye to color two tile stacks or two mahjong boxes");
        var dyed = MahjongSupplies.dyeBatch(List.of(box, box.copy()), DyeColor.BLUE);
        scene.world().modifyBlockEntity(BASIN, BasinBlockEntity.class, basin -> {
            basin.inputInventory.clearContent();
            for (int i = 0; i < dyed.size(); i++) basin.getOutputInventory().setStackInSlot(i, dyed.get(i).copy());
        });
        show(scene, dyed.getFirst());
        say(scene, "Only tile backs change; glass tiles become stained glass while faces and contents stay");
        show(scene, new ItemStack(MahjongContent.UNDO_DYE));
        say(scene, "One Undo Dye clears the back color from two dyed tile stacks or mahjong boxes");
        scene.world().setBlock(BASIN.above(2), AllBlocks.DEPLOYER.getDefaultState()
            .setValue(com.simibubi.create.content.kinetics.deployer.DeployerBlock.FACING, Direction.DOWN), false);
        scene.world().setBlock(BASIN, AllBlocks.DEPOT.getDefaultState(), false);
        show(scene, MahjongSupplies.tile(new TileData(13, TileMaterial.BONE, true), 1));
        say(scene, "Deployers apply Red Dora Dye to 5s of Characters, Circles and Bamboo, and Undo Dye restores them");
        scene.world().setBlock(BASIN, AllBlocks.BASIN.getDefaultState(), false);
        scene.world().setBlock(BASIN.above(2), AllBlocks.MECHANICAL_MIXER.getDefaultState(), false);
        show(scene, new ItemStack(MahjongContent.POINT_STICK, 16));
        say(scene, "A mechanical mixer marks 16 blank point sticks per dye (white, blue, yellow, red or black)");
        scene.markAsFinished();
    }

    private static void components(SceneBuilder scene, SceneBuildingUtil util) {
        base(scene, util, "workshop_components", "Producing Table Components", false);
        var create = new CreateSceneBuilder(scene);
        var compactInputs = List.of(new ItemStack(Items.PISTON), new ItemStack(Items.COPPER_INGOT),
            new ItemStack(Items.IRON_INGOT), new ItemStack(Items.REDSTONE));
        scene.world().modifyBlockEntity(BASIN, BasinBlockEntity.class, basin -> {
            for (int i = 0; i < compactInputs.size(); i++) basin.inputInventory.setStackInSlot(i, compactInputs.get(i));
        });
        scene.world().modifyBlockEntity(BASIN.above(2), MechanicalPressBlockEntity.class,
            press -> press.getPressingBehaviour().start(PressingBehaviour.Mode.BASIN));
        scene.overlay().showControls(TARGET.add(1.25, 0.7, -1.25), Pointing.DOWN, 80)
            .withItem(new ItemStack(MahjongContent.TILE_ELEVATOR));
        scene.overlay().showControls(TARGET.add(0, 0.7, 0), Pointing.DOWN, 80)
            .withItem(new ItemStack(MahjongContent.BOX_MAGAZINE));
        scene.overlay().showControls(TARGET.add(-1.25, 0.7, 1.25), Pointing.DOWN, 80)
            .withItem(new ItemStack(MahjongContent.MATCH_MONITOR_ITEM));
        say(scene, "A mechanical press compacts basin ingredients into a tile elevator, box magazine or match monitor");
        scene.world().modifyBlockEntity(BASIN, BasinBlockEntity.class, basin -> {
            basin.inputInventory.clearContent();
            basin.getOutputInventory().setStackInSlot(0, new ItemStack(MahjongContent.TILE_ELEVATOR));
        });

        var shufflingParts = new Item[] {Items.IRON_INGOT, Items.COPPER_INGOT, Items.REDSTONE};
        for (int x = 2; x <= 5; x++) {
            BlockPos depotPos = new BlockPos(x, 1, 3);
            BlockPos topPos = new BlockPos(x, 3, 3);
            scene.world().setBlock(depotPos, AllBlocks.DEPOT.getDefaultState(), false);
            if (x < 5) {
                scene.world().setBlock(topPos, AllBlocks.DEPLOYER.getDefaultState()
                    .setValue(DeployerBlock.FACING, Direction.DOWN), false);
                ItemStack held = new ItemStack(shufflingParts[x - 2]);
                scene.world().modifyBlockEntityNBT(util.select().position(topPos), DeployerBlockEntity.class,
                    tag -> tag.put("HeldItem", held.saveOptional(scene.world().getHolderLookupProvider())));
            } else {
                scene.world().setBlock(topPos, AllBlocks.MECHANICAL_PRESS.getDefaultState(), false);
            }
        }
        create.world().setKineticSpeed(util.select().fromTo(2, 3, 3, 5, 3, 3), 32);
        scene.world().showSection(util.select().position(2, 1, 3), Direction.DOWN);
        scene.world().showSection(util.select().position(2, 3, 3), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(4, 1, 3, 5, 3, 3), Direction.DOWN);
        setDepot(scene, new BlockPos(2, 1, 3), new ItemStack(Items.HOPPER));
        setDepot(scene, new BlockPos(3, 1, 3), new ItemStack(CreateCompat.INCOMPLETE_SHUFFLING_MECHANISM.get()));
        setDepot(scene, new BlockPos(4, 1, 3), new ItemStack(CreateCompat.INCOMPLETE_SHUFFLING_MECHANISM.get()));
        setDepot(scene, new BlockPos(5, 1, 3), new ItemStack(MahjongContent.SHUFFLING_MECHANISM));
        scene.overlay().showControls(new Vec3(4.0, 2.0, 3.5), Pointing.DOWN, 85)
            .withItem(new ItemStack(CreateCompat.INCOMPLETE_SHUFFLING_MECHANISM.get()));
        scene.overlay().showControls(new Vec3(5.5, 2.0, 3.5), Pointing.DOWN, 85)
            .withItem(new ItemStack(MahjongContent.SHUFFLING_MECHANISM));
        scene.overlay().showText(95)
            .text("Assemble a shuffling mechanism on a hopper with deployers and a mechanical press across two passes")
            .pointAt(new Vec3(4.0, 1.5, 3.5)).attachKeyFrame();
        for (int x = 2; x <= 4; x++) {
            BlockPos deployerPos = new BlockPos(x, 3, 3);
            create.world().moveDeployer(deployerPos, 1, 10);
            scene.idle(11);
            create.world().moveDeployer(deployerPos, -1, 10);
            scene.idle(11);
        }
        scene.world().modifyBlockEntity(new BlockPos(5, 3, 3), MechanicalPressBlockEntity.class,
            press -> press.getPressingBehaviour().start(PressingBehaviour.Mode.BELT));
        scene.idle(39);

        var scorerParts = new Item[] {Items.COPPER_INGOT, Items.REDSTONE, Items.REDSTONE_TORCH, Items.GLASS_PANE};
        for (int x = 2; x <= 6; x++) {
            BlockPos depotPos = new BlockPos(x, 1, 3);
            BlockPos topPos = new BlockPos(x, 3, 3);
            scene.world().setBlock(depotPos, AllBlocks.DEPOT.getDefaultState(), false);
            if (x < 6) {
                scene.world().setBlock(topPos, AllBlocks.DEPLOYER.getDefaultState()
                    .setValue(DeployerBlock.FACING, Direction.DOWN), false);
                ItemStack held = new ItemStack(scorerParts[x - 2]);
                scene.world().modifyBlockEntityNBT(util.select().position(topPos), DeployerBlockEntity.class,
                    tag -> tag.put("HeldItem", held.saveOptional(scene.world().getHolderLookupProvider())));
            } else {
                scene.world().setBlock(topPos, AllBlocks.MECHANICAL_PRESS.getDefaultState(), false);
            }
        }
        create.world().setKineticSpeed(util.select().fromTo(2, 3, 3, 6, 3, 3), 32);
        scene.world().showSection(util.select().fromTo(6, 1, 3, 6, 3, 3), Direction.DOWN);
        setDepot(scene, new BlockPos(2, 1, 3), new ItemStack(Items.IRON_INGOT));
        for (int x = 3; x <= 5; x++) {
            setDepot(scene, new BlockPos(x, 1, 3), new ItemStack(CreateCompat.INCOMPLETE_ELECTRONIC_SCORER.get()));
        }
        setDepot(scene, new BlockPos(6, 1, 3), new ItemStack(MahjongContent.ELECTRONIC_SCORER));
        scene.overlay().showControls(new Vec3(4.0, 2.0, 3.5), Pointing.DOWN, 85)
            .withItem(new ItemStack(CreateCompat.INCOMPLETE_ELECTRONIC_SCORER.get()));
        scene.overlay().showControls(new Vec3(6.5, 2.0, 3.5), Pointing.DOWN, 85)
            .withItem(new ItemStack(MahjongContent.ELECTRONIC_SCORER));
        scene.overlay().showText(95)
            .text("Assemble an electronic scorer on an iron ingot with deployers and a mechanical press in one pass")
            .pointAt(new Vec3(4.5, 1.5, 3.5)).attachKeyFrame();
        for (int x = 2; x <= 5; x++) {
            BlockPos deployerPos = new BlockPos(x, 3, 3);
            create.world().moveDeployer(deployerPos, 1, 9);
            scene.idle(10);
            create.world().moveDeployer(deployerPos, -1, 9);
            scene.idle(10);
        }
        scene.world().modifyBlockEntity(new BlockPos(6, 3, 3), MechanicalPressBlockEntity.class,
            press -> press.getPressingBehaviour().start(PressingBehaviour.Mode.BELT));
        scene.idle(25);

        for (int x : new int[] {2, 4, 5, 6}) {
            scene.world().setBlock(new BlockPos(x, 1, 3), Blocks.AIR.defaultBlockState(), false);
            scene.world().setBlock(new BlockPos(x, 3, 3), Blocks.AIR.defaultBlockState(), false);
        }
        ItemStack tile = MahjongSupplies.tile(new TileData(33, TileMaterial.BONE, false), 1);
        scene.world().modifyBlockEntityNBT(util.select().position(BASIN.above(2)), DeployerBlockEntity.class,
            tag -> tag.put("HeldItem", tile.saveOptional(scene.world().getHolderLookupProvider())));
        setDepot(scene, BASIN, new ItemStack(MahjongContent.ELECTRONIC_SCORER));
        scene.overlay().showControls(TARGET.add(0.9, 0.7, -0.9), Pointing.DOWN, 80).withItem(tile);
        scene.overlay().showControls(TARGET.add(-0.9, 0.7, 0.9), Pointing.DOWN, 80)
            .withItem(new ItemStack(MahjongContent.CALCULATOR));
        scene.overlay().showText(95)
            .text("A deployer attaches a mahjong tile to an electronic scorer to make a mahjong calculator")
            .pointAt(TARGET).attachKeyFrame();
        create.world().moveDeployer(BASIN.above(2), 1, 15);
        scene.idle(16);
        setDepot(scene, BASIN, new ItemStack(MahjongContent.CALCULATOR));
        create.world().moveDeployer(BASIN.above(2), -1, 15);
        scene.idle(89);
        scene.markAsFinished();
    }

    private static void displayLink(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("monitor_display_link", "Showing a Match with a Display Link");
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.75f);
        scene.setSceneOffsetY(-0.95f);
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++)
            scene.world().setBlock(new BlockPos(x, 1, z), Blocks.AIR.defaultBlockState(), false);

        BlockPos tablePos = new BlockPos(1, 1, 2);
        scene.world().setBlock(tablePos, MahjongContent.AUTO_TABLE.defaultBlockState(), false);
        scene.world().modifyBlockEntity(tablePos, MahjongTableBlockEntity.class,
            table -> table.equipment().installCloth(new ItemStack(MahjongContent.CLOTH_ITEM)));

        BlockPos boardController = new BlockPos(4, 2, 6);
        for (int x = 1; x <= 4; x++) {
            scene.world().setBlock(new BlockPos(x, 2, 6), AllBlocks.DISPLAY_BOARD.getDefaultState()
                .setValue(FlapDisplayBlock.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(FlapDisplayBlock.UP, false).setValue(FlapDisplayBlock.DOWN, true), false);
            scene.world().setBlock(new BlockPos(x, 1, 6), AllBlocks.DISPLAY_BOARD.getDefaultState()
                .setValue(FlapDisplayBlock.HORIZONTAL_FACING, Direction.NORTH)
                .setValue(FlapDisplayBlock.UP, true).setValue(FlapDisplayBlock.DOWN, false), false);
        }
        scene.world().modifyBlockEntityNBT(util.select().position(boardController), FlapDisplayBlockEntity.class, tag -> {
            tag.putBoolean("Controller", true);
            tag.putInt("XSize", 4);
            tag.putInt("YSize", 2);
        });
        scene.world().modifyBlockEntity(boardController, FlapDisplayBlockEntity.class, board -> {
            board.markVirtual();
            board.initDefaultSections();
            board.isRunning = true;
        });
        var create = new CreateSceneBuilder(scene);
        create.world().setKineticSpeed(util.select().fromTo(1, 1, 6, 4, 2, 6), 32);

        BlockPos monitorPos = new BlockPos(5, 1, 2);
        BlockPos linkPos = new BlockPos(5, 2, 2);
        scene.world().setBlock(monitorPos, MahjongContent.MATCH_MONITOR.defaultBlockState()
            .setValue(MatchMonitorBlock.FACING, Direction.WEST)
            .setValue(MatchMonitorBlock.POWERED, true), false);
        scene.world().setBlock(linkPos, AllBlocks.DISPLAY_LINK.getDefaultState()
            .setValue(DisplayLinkBlock.FACING, Direction.UP), false);

        scene.showBasePlate();
        scene.world().showSection(util.select().position(tablePos), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(1, 1, 6, 4, 2, 6), Direction.DOWN);
        scene.world().showSection(util.select().position(monitorPos), Direction.DOWN);
        scene.idle(15);

        List<String> players = List.of("Alex", "Steve", "Noor", "Kai");
        scene.overlay().showControls(new Vec3(2.5, 2.85, 6.0), Pointing.DOWN, 65)
            .rightClick().withItem(AllBlocks.DISPLAY_LINK.asStack());
        sayAtRight(scene, "First, right-click the target display board with a display link...",
            new Vec3(2.5, 2.3, 6.0), 75);

        scene.world().showSection(util.select().position(linkPos), Direction.DOWN);
        scene.overlay().showControls(new Vec3(5.5, 2.5, 2.5), Pointing.DOWN, 65)
            .rightClick().withItem(AllBlocks.DISPLAY_LINK.asStack());
        create.world().flashDisplayLink(linkPos);
        setBoardRows(scene, boardController, players, List.of("32400", "25000", "23600", "19000"));
        sayAtRight(scene, "...then attach it to the match monitor to display that mahjong table",
            new Vec3(5.5, 2.1, 2.5), 75);

        scene.overlay().showControls(new Vec3(5.5, 2.5, 2.5), Pointing.DOWN, 75).rightClick();
        sayAtRight(scene, "Open the display link to select player scores, round status or remaining tiles",
            new Vec3(5.5, 2.2, 2.5));

        create.world().flashDisplayLink(linkPos);
        setBoardRows(scene, boardController, players, List.of("+8000", "0", "-2000", "-6000"));
        sayAtRight(scene, "Score and point-change modes list one player per line from highest to lowest",
            new Vec3(3.0, 2.0, 6.0));

        BlockPos pedestalPos = new BlockPos(5, 1, 5);
        BlockPos nixiePos = new BlockPos(5, 2, 5);
        scene.world().setBlock(pedestalPos, AllBlocks.ANDESITE_CASING.getDefaultState(), false);
        scene.world().setBlock(nixiePos, AllBlocks.ORANGE_NIXIE_TUBE.getDefaultState()
            .setValue(NixieTubeBlock.FACING, Direction.WEST), false);
        scene.world().showSection(util.select().fromTo(5, 1, 5, 5, 2, 5), Direction.DOWN);
        create.world().flashDisplayLink(linkPos);
        String nixieJson = Component.Serializer.toJson(Component.literal("70"), scene.world().getHolderLookupProvider());
        scene.world().modifyBlockEntity(nixiePos, NixieTubeBlockEntity.class, NixieTubeBlockEntity::markVirtual);
        scene.world().modifyBlockEntityNBT(util.select().position(nixiePos), NixieTubeBlockEntity.class, tag -> {
            tag.putString("RawCustomText", "70");
            tag.putString("CustomText", nixieJson);
            tag.putInt("CustomTextIndex", 0);
        });
        sayAtRight(scene, "Single-number modes such as remaining wall tiles or seated players also fit nixie tubes",
            new Vec3(5.5, 1.9, 5.5));
        scene.markAsFinished();
    }

    private static void setBoardRows(SceneBuilder scene, BlockPos controller, List<String> names, List<String> values) {
        scene.world().modifyBlockEntity(controller, FlapDisplayBlockEntity.class, board -> {
            applySampleFlapBoard(board, names, values);
            board.isRunning = true;
        });
    }

    /** Lays out sample rows the way {@link CreateDisplaySources} lays out its value lists. */
    private static void applySampleFlapBoard(FlapDisplayBlockEntity display, List<String> names, List<String> formattedValues) {
        int digits = 4;
        for (String value : formattedValues) digits = Math.max(digits, value.length());
        List<FlapDisplayLayout> lines = display.getLines();
        for (int i = 0; i < lines.size() && i < names.size() && i < formattedValues.size(); i++) {
            FlapDisplayLayout layout = lines.get(i);
            CreateDisplaySources.valueListLayout(display, layout, digits);
            List<FlapDisplaySection> sections = layout.getSections();
            if (sections.size() < 2) continue;
            sections.get(0).setText(Component.literal(names.get(i)).append(DisplaySource.WHITESPACE));
            sections.get(1).setText(Component.literal(formattedValues.get(i)).append(DisplaySource.WHITESPACE));
            sections.get(0).refresh(false);
            sections.get(1).refresh(false);
        }
    }

    private static void setDepot(SceneBuilder scene, BlockPos pos, ItemStack stack) {
        scene.world().modifyBlockEntity(pos, DepotBlockEntity.class, depot -> depot.setHeldItem(stack));
    }

    private static void sayAtRight(SceneBuilder scene, String text, Vec3 target) {
        sayAtRight(scene, text, target, 90);
    }

    private static void sayAtRight(SceneBuilder scene, String text, Vec3 target, int duration) {
        scene.overlay().showText(duration).text(text).pointAt(target).attachKeyFrame();
        scene.idle(duration + 10);
    }

    private static void base(SceneBuilder scene, SceneBuildingUtil util, String id, String title, boolean mixer) {
        scene.title(id, title);
        scene.configureBasePlate(0, 0, 7);
        scene.scaleSceneView(0.75f);
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++)
            scene.world().setBlock(new BlockPos(x, 1, z), Blocks.AIR.defaultBlockState(), false);
        scene.world().setBlock(BASIN, AllBlocks.BASIN.getDefaultState(), false);
        scene.world().setBlock(BASIN.above(2), mixer ? AllBlocks.MECHANICAL_MIXER.getDefaultState() : AllBlocks.MECHANICAL_PRESS.getDefaultState(), false);
        new com.simibubi.create.foundation.ponder.CreateSceneBuilder(scene).world().setKineticSpeed(util.select().position(BASIN.above(2)), 32);
        scene.showBasePlate();
        scene.world().showSection(util.select().fromTo(3, 1, 3, 3, 3, 3), Direction.DOWN);
        scene.idle(15);
    }
    private static void show(SceneBuilder scene, ItemStack stack) {
        scene.overlay().showControls(TARGET, Pointing.DOWN, 80).withItem(stack);
    }
    private static void say(SceneBuilder scene, String text) {
        scene.overlay().showText(90).text(text).pointAt(TARGET).placeNearTarget().attachKeyFrame();
        scene.idle(100);
    }
}
