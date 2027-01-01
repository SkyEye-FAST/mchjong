package top.skyeyefast.mchjong.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Reserves the complete footprint; each collider is clipped to the visible tabletop. */
public final class TableSpaceBlock extends Block {
    private static final int RADIUS = TableGeometry.FOOTPRINT_RADIUS;
    public static final IntegerProperty X = IntegerProperty.create("x", 0, RADIUS * 2);
    public static final IntegerProperty Z = IntegerProperty.create("z", 0, RADIUS * 2);
    private static final VoxelShape[][] SHAPES = shapes();

    private static VoxelShape[][] shapes() {
        var shapes = new VoxelShape[RADIUS * 2 + 1][RADIUS * 2 + 1];
        double half = TableGeometry.OUTER_HALF_WIDTH;
        for (int x = 0; x <= RADIUS * 2; x++) for (int z = 0; z <= RADIUS * 2; z++) {
            double originX = x - RADIUS - .5;
            double originZ = z - RADIUS - .5;
            shapes[x][z] = box(Math.max(0, -half - originX) * 16, 12, Math.max(0, -half - originZ) * 16,
                Math.min(1, half - originX) * 16, 16, Math.min(1, half - originZ) * 16);
        }
        return shapes;
    }

    public TableSpaceBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(X, RADIUS).setValue(Z, RADIUS));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(X, Z); }

    /** The center of the table that the block at this position belongs to, or the position itself. */
    static BlockPos center(BlockGetter level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.is(MahjongContent.SPACE) ? center(pos, state) : pos;
    }

    public static BlockPos center(BlockPos pos, BlockState state) { return pos.offset(RADIUS - state.getValue(X), 0, RADIUS - state.getValue(Z)); }
    // Vanilla/Fabric hook; Forge's player-aware hook delegates to this method.
    @SuppressWarnings("deprecation")
    @Override public net.minecraft.world.item.ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState state) {
        BlockPos center = center(pos, state);
        BlockState table = level.getBlockState(center);
        return table.getBlock() instanceof MahjongTableBlock
            ? table.getBlock().getCloneItemStack(level, center, table) : net.minecraft.world.item.ItemStack.EMPTY;
    }
    // Required 1.20.1 BlockBehaviour override; callers use BlockState.
    @SuppressWarnings("deprecation")
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    // Required 1.20.1 BlockBehaviour override; callers use BlockState.
    @SuppressWarnings("deprecation")
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = SHAPES[state.getValue(X)][state.getValue(Z)];
        BlockPos center = center(pos, state);
        if (level.getBlockEntity(center) instanceof MahjongTableBlockEntity table ? table.manualPayments()
                : level.getBlockState(center).is(MahjongContent.TABLE)) {
            var cell = new net.minecraft.world.phys.AABB(pos);
            for (int side = 0; side < 4; side++) {
                var drawer = TableGeometry.drawerBounds(side).move(center.getX() + .5, center.getY(), center.getZ() + .5);
                if (drawer.intersects(cell)) shape = net.minecraft.world.phys.shapes.Shapes.or(shape,
                    net.minecraft.world.phys.shapes.Shapes.create(drawer.intersect(cell).move(-pos.getX(), -pos.getY(), -pos.getZ())));
            }
        }
        return shape;
    }
    // Required 1.20.1 BlockBehaviour override; callers use BlockState.
    @SuppressWarnings("deprecation")
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
            net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        BlockPos center = center(pos, state);
        BlockState table = level.getBlockState(center);
        return table.getBlock() instanceof MahjongTableBlock
            ? table.use(level, player, hand, hit.withPosition(center)) : InteractionResult.PASS;
    }
    @Override public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative()) {
            BlockPos center = center(pos, state);
            if (level.getBlockState(center).getBlock() instanceof MahjongTableBlock) level.destroyBlock(center, false);
        }
        super.playerWillDestroy(level, pos, state, player);
    }
    // Required 1.20.1 BlockBehaviour override; callers use BlockState.
    @SuppressWarnings("deprecation")
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!level.isClientSide && !state.is(replacement.getBlock())) {
            BlockPos center = center(pos, state);
            if (level.getBlockState(center).getBlock() instanceof MahjongTableBlock) level.destroyBlock(center, true);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
