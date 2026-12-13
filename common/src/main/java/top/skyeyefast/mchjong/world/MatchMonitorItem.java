package top.skyeyefast.mchjong.world;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import top.skyeyefast.mchjong.item.MahjongComponents;

/** Match monitor block item that links to a mahjong table centre on sneak-use. */
public final class MatchMonitorItem extends BlockItem {
    public MatchMonitorItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        if (player != null && player.isShiftKeyDown()) {
            Level level = context.getLevel();
            BlockPos center = tableCenter(level, context.getClickedPos());
            if (center != null) {
                if (!level.isClientSide) {
                    context.getItemInHand().set(MahjongComponents.LINKED_TABLE, GlobalPos.of(level.dimension(), center));
                    player.displayClientMessage(Component.translatable("monitor.mchjong.linked_table",
                        center.getX(), center.getY(), center.getZ()), true);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
        }
        return super.useOn(context);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        GlobalPos linked = stack.get(MahjongComponents.LINKED_TABLE);
        if (linked != null) {
            BlockPos pos = linked.pos();
            lines.add(Component.translatable("monitor.mchjong.linked_table", pos.getX(), pos.getY(), pos.getZ())
                .withStyle(ChatFormatting.GRAY));
        } else {
            lines.add(Component.translatable("monitor.mchjong.unlinked_hint")
                .withStyle(ChatFormatting.GRAY));
        }
    }

    private static BlockPos tableCenter(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof MahjongTableBlock) return pos.immutable();
        if (state.is(MahjongContent.SPACE)) {
            BlockPos center = TableSpaceBlock.center(pos, state);
            if (level.getBlockState(center).getBlock() instanceof MahjongTableBlock) return center.immutable();
        }
        return null;
    }
}
