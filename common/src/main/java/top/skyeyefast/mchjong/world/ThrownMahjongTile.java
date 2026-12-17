package top.skyeyefast.mchjong.world;

import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Carries the thrown tile stack and drops it where it lands. Throwers with infinite materials keep their stack, so
 * their tiles drop nothing.
 */
public final class ThrownMahjongTile extends ThrowableItemProjectile {
    public ThrownMahjongTile(EntityType<? extends ThrownMahjongTile> type, Level level) { super(type, level); }

    public ThrownMahjongTile(Level level, LivingEntity shooter) { super(MahjongContent.THROWN_TILE, shooter, level); }

    @Override protected Item getDefaultItem() { return MahjongContent.TILE_ITEM; }

    @Override protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        result.getEntity().hurt(damageSources().thrown(this, getOwner()), 1.0F);
    }

    @Override protected void onHit(HitResult result) {
        super.onHit(result);
        if (!level().isClientSide) {
            level().playSound(null, getX(), getY(), getZ(), MahjongSounds.TILE_HIT, SoundSource.NEUTRAL);
            if (!(getOwner() instanceof Player player && player.hasInfiniteMaterials())) {
                spawnAtLocation(getItem().copy());
            }
            discard();
        }
    }
}
