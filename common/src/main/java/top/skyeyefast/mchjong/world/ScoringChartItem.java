package top.skyeyefast.mchjong.world;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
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
            if (!level.isClientSide()) {
                entity.playPlacementSound();
                level.gameEvent(player, GameEvent.ENTITY_PLACE, entity.position());
                level.addFreshEntity(entity);
            }
            stack.consume(1, player);
            return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER;
        }
        if (player instanceof ServerPlayer server) {
            server.sendOverlayMessage(Component.translatable("message.mchjong.chart_space", size.width(), size.height()));
        }
        return InteractionResult.FAIL;
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide()) {
                ScoringChartSize next = stack.getOrDefault(MahjongComponents.CHART_SIZE, ScoringChartSize.STANDARD).next();
                stack.set(MahjongComponents.CHART_SIZE, next);
                if (player instanceof ServerPlayer server) {
                    server.sendOverlayMessage(Component.translatable("message.mchjong.chart_size", next.width(), next.height()));
                }
                var sound = level.registryAccess().lookup(Registries.BLOCK_SOUND_SET)
                    .flatMap(sets -> sets.get(BlockSoundSets.WOOD))
                    .flatMap(holder -> holder.value().placeSound())
                    .map(Holder::value)
                    .orElse(SoundEvents.PAINTING_PLACE);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    sound, SoundSource.PLAYERS, 0.4F, 1.2F);
            }
            return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER;
        }
        if (level.isClientSide()) ScoringChartEntity.openClientScreen();
        return level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.SUCCESS_SERVER;
    }

    @SuppressWarnings("deprecation")
    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                          Consumer<Component> lines, TooltipFlag flag) {
        ScoringChartSize size = stack.getOrDefault(MahjongComponents.CHART_SIZE, ScoringChartSize.STANDARD);
        lines.accept(Component.translatable("item.mchjong.scoring_chart.size", size.width(), size.height()).withStyle(ChatFormatting.GRAY));
        lines.accept(Component.translatable("item.mchjong.scoring_chart.description").withStyle(ChatFormatting.GRAY));
    }
}
