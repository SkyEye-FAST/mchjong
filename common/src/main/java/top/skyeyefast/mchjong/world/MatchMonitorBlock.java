package top.skyeyefast.mchjong.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import top.skyeyefast.mchjong.item.MahjongComponents;
import top.skyeyefast.mchjong.item.MatchMonitorMenu;

/** 1x1 redstone block that monitors the public state of a mahjong table. */
public final class MatchMonitorBlock extends BaseEntityBlock {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    public MatchMonitorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POWERED, false));
    }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()).setValue(POWERED, false);
    }

    // Required 1.20.1 BlockBehaviour override; callers use BlockState.
    @SuppressWarnings("deprecation")
    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    // Required 1.20.1 BlockBehaviour override; callers use BlockState.
    @SuppressWarnings("deprecation")
    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MatchMonitorBlockEntity(pos, state);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, MahjongContent.MONITOR_ENTITY, MatchMonitorBlockEntity::serverTick);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (level.isClientSide || !(level.getBlockEntity(pos) instanceof MatchMonitorBlockEntity monitor)) return;
        var linked = MahjongComponents.linkedTable(stack);
        if (linked != null) {
            if (linked.dimension().equals(level.dimension())
                && pos.getCenter().distanceToSqr(linked.pos().getCenter())
                    <= MatchMonitorBlockEntity.LINK_RANGE * MatchMonitorBlockEntity.LINK_RANGE) {
                monitor.setLinkedPos(linked.pos());
            } else {
                monitor.refreshStatus();
                if (placer instanceof ServerPlayer player) {
                    player.displayClientMessage(Component.translatable("monitor.mchjong.link_out_of_range"), true);
                }
            }
        } else {
            monitor.refreshStatus();
        }
    }

    // Required 1.20.1 BlockBehaviour override; callers use BlockState.
    @SuppressWarnings("deprecation")
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isShiftKeyDown()) return InteractionResult.PASS;
        if (player instanceof ServerPlayer serverPlayer && !serverPlayer.isSpectator()
            && level.getBlockEntity(pos) instanceof MatchMonitorBlockEntity monitor) {
            monitor.refreshStatus();
            serverPlayer.openMenu(new SimpleMenuProvider(
                (id, inventory, owner) -> new MatchMonitorMenu(id, inventory, monitor),
                getName()));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    // Required 1.20.1 BlockBehaviour override; callers use BlockState.
    @SuppressWarnings("deprecation")
    @Override public boolean isSignalSource(BlockState state) { return true; }

    // Required 1.20.1 BlockBehaviour override; callers use BlockState.
    @SuppressWarnings("deprecation")
    @Override public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(POWERED) ? 15 : 0;
    }

    // Required 1.20.1 BlockBehaviour override; callers use BlockState.
    @SuppressWarnings("deprecation")
    @Override public boolean hasAnalogOutputSignal(BlockState state) { return true; }

    // Required 1.20.1 BlockBehaviour override; callers use BlockState.
    @SuppressWarnings("deprecation")
    @Override public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof MatchMonitorBlockEntity monitor ? monitor.comparatorOutput() : 0;
    }

    // Required 1.20.1 BlockBehaviour override; callers use BlockState.
    @SuppressWarnings("deprecation")
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && state.getValue(POWERED)) {
            level.updateNeighborsAt(pos, this);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
