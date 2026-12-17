package top.skyeyefast.mchjong.world;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Carries the thrown tile stack and drops it where it lands. Throwers with infinite materials keep their stack, so
 * their tiles drop nothing.
 */
public final class ThrownMahjongTile extends ThrowableItemProjectile {
    private boolean dropsTile;

    public ThrownMahjongTile(EntityType<? extends ThrownMahjongTile> type, Level level) { super(type, level); }

    public ThrownMahjongTile(Level level, Player shooter, ItemStack tile) {
        super(MahjongContent.THROWN_TILE, shooter, level, tile);
        dropsTile = !shooter.hasInfiniteMaterials();
    }

    @Override public void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean("DropsTile", dropsTile);
    }

    @Override public void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        dropsTile = input.getBooleanOr("DropsTile", false);
    }

    @Override protected Item getDefaultItem() { return MahjongContent.TILE_ITEM; }

    @Override protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (level() instanceof ServerLevel server) result.getEntity().hurtServer(server, damageSources().thrown(this, getOwner()), 1.0F);
    }

    @Override protected void onHit(HitResult result) {
        super.onHit(result);
        if (level() instanceof ServerLevel server) {
            level().playSound(null, getX(), getY(), getZ(), MahjongSounds.TILE_HIT, SoundSource.NEUTRAL);
            if (dropsTile) spawnAtLocation(server, getItem().copy());
            discard();
        }
    }
}
