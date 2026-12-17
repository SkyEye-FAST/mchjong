package top.skyeyefast.mchjong.item;

import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import top.skyeyefast.mchjong.world.MahjongSounds;
import top.skyeyefast.mchjong.world.ThrownMahjongTile;

public class MahjongTileItem extends MahjongSupplyItem {
    public MahjongTileItem(Properties properties) { super(properties); }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            ThrownMahjongTile tile = new ThrownMahjongTile(level, player);
            tile.setItem(stack);
            tile.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 1.5F, 1.0F);
            if (!level.addFreshEntity(tile)) return InteractionResultHolder.fail(stack);
            level.playSound(null, player.getX(), player.getY(), player.getZ(), MahjongSounds.TILE_THROW,
                SoundSource.NEUTRAL, 0.5F, 0.4F / (level.getRandom().nextFloat() * 0.4F + 0.8F));
            player.awardStat(Stats.ITEM_USED.get(this));
            if (!player.getAbilities().instabuild) stack.shrink(1);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
