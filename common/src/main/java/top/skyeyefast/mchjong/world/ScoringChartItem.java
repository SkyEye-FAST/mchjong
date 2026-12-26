package top.skyeyefast.mchjong.world;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import top.skyeyefast.mchjong.item.MahjongComponents;
import top.skyeyefast.mchjong.item.ScoringChartSize;

/** Wall-hanging scoring chart item supporting size cycling while sneaking and close-up reading in air. */
public final class ScoringChartItem extends Item {
    public ScoringChartItem(Properties properties) {
        super(properties);
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        Direction face = context.getClickedFace();
        if (!face.getAxis().isHorizontal()) return InteractionResult.FAIL;
        Player player = context.getPlayer();
        BlockPos pos = context.getClickedPos().relative(face);
        ItemStack stack = context.getItemInHand();
        if (player != null && !player.mayUseItemAt(pos, face, stack)) return InteractionResult.FAIL;
        Level level = context.getLevel();
        ScoringChartSize size = stack.getOrDefault(MahjongComponents.CHART_SIZE, ScoringChartSize.STANDARD);
        ScoringChartEntity entity = new ScoringChartEntity(level, pos, face, size);
        if (entity.survives()) {
            if (!level.isClientSide) {
                entity.playPlacementSound();
                level.gameEvent(player, GameEvent.ENTITY_PLACE, entity.position());
                level.addFreshEntity(entity);
            }
            stack.consume(1, player);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!level.isClientSide && player != null) {
            player.displayClientMessage(Component.translatable("message.mchjong.chart_space", size.width(), size.height()), true);
        }
        return InteractionResult.FAIL;
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                ScoringChartSize next = stack.getOrDefault(MahjongComponents.CHART_SIZE, ScoringChartSize.STANDARD).next();
                stack.set(MahjongComponents.CHART_SIZE, next);
                player.displayClientMessage(Component.translatable("message.mchjong.chart_size", next.width(), next.height()), true);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.WOOD_PLACE, SoundSource.PLAYERS, 0.4F, 1.2F);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        if (level.isClientSide) ScoringChartEntity.openClientScreen();
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        ScoringChartSize size = stack.getOrDefault(MahjongComponents.CHART_SIZE, ScoringChartSize.STANDARD);
        lines.add(Component.translatable("item.mchjong.scoring_chart.size", size.width(), size.height()).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("item.mchjong.scoring_chart.description").withStyle(ChatFormatting.GRAY));
    }
}
