package top.skyeyefast.mchjong.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import top.skyeyefast.mchjong.item.MahjongComponents;
import top.skyeyefast.mchjong.item.ScoringChartSize;

/** Wall-mounted Riichi mahjong scoring chart hanging entity with a single frame and selectable sizes. */
public final class ScoringChartEntity extends HangingEntity {
    private static final EntityDataAccessor<Integer> DATA_SIZE =
        SynchedEntityData.defineId(ScoringChartEntity.class, EntityDataSerializers.INT);
    private static Runnable clientOpener;

    public static void setClientOpener(Runnable opener) {
        clientOpener = opener;
    }

    public static void openClientScreen() {
        if (clientOpener != null) clientOpener.run();
    }

    public ScoringChartEntity(EntityType<? extends ScoringChartEntity> type, Level level) {
        super(type, level);
    }

    public ScoringChartEntity(Level level, BlockPos pos, Direction direction, ScoringChartSize size) {
        super(MahjongContent.SCORING_CHART_ENTITY, level, pos);
        // Set size before direction so HangingEntity.setDirection recalculates with the final dimensions.
        setChartSize(size);
        setDirection(direction);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_SIZE, ScoringChartSize.STANDARD.ordinal());
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        if (DATA_SIZE.equals(key)) recalculateBoundingBox();
    }

    public ScoringChartSize chartSize() {
        return ScoringChartSize.byOrdinal(entityData.get(DATA_SIZE));
    }

    public void setChartSize(ScoringChartSize size) {
        entityData.set(DATA_SIZE, size.ordinal());
        if (direction != null) recalculateBoundingBox();
    }

    @Override protected AABB calculateBoundingBox(BlockPos pos, Direction direction) {
        Vec3 base = Vec3.atCenterOf(pos).relative(direction, -0.46875);
        ScoringChartSize size = chartSize();
        double hOffset = size.width() % 2 == 0 ? 0.5 : 0.0;
        double vOffset = size.height() % 2 == 0 ? 0.5 : 0.0;
        Vec3 center = base.relative(direction.getCounterClockWise(), hOffset).relative(Direction.UP, vOffset);
        Direction.Axis axis = direction.getAxis();
        double sizeX = axis == Direction.Axis.X ? 0.0625 : size.width();
        double sizeZ = axis == Direction.Axis.Z ? 0.0625 : size.width();
        return AABB.ofSize(center, sizeX, size.height(), sizeZ);
    }

    @Override public Vec3 trackingPosition() {
        return Vec3.atLowerCornerOf(pos);
    }

    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(ServerEntity entity) {
        return new ClientboundAddEntityPacket(this, direction.get3DDataValue(), getPos());
    }

    @Override public void recreateFromPacket(ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        setDirection(Direction.from3DDataValue(packet.getData()));
    }

    @Override public void moveTo(double x, double y, double z, float yRot, float xRot) {
        setPos(x, y, z);
    }

    @Override public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        setPos(x, y, z);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte("facing", (byte) direction.get2DDataValue());
        tag.putString("size", chartSize().getSerializedName());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setChartSize(ScoringChartSize.byName(tag.getString("size")));
        setDirection(Direction.from2DDataValue(tag.getByte("facing")));
    }

    @Override public void playPlacementSound() {
        playSound(SoundEvents.PAINTING_PLACE, 1.0F, 1.0F);
    }

    @Override public void dropItem(@Nullable Entity breaker) {
        if (!level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS)) return;
        playSound(SoundEvents.PAINTING_BREAK, 1.0F, 1.0F);
        if (breaker instanceof Player player && player.hasInfiniteMaterials()) return;
        spawnAtLocation(itemStack());
    }

    @Override public ItemStack getPickResult() {
        return itemStack();
    }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) openClientScreen();
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    private ItemStack itemStack() {
        ItemStack stack = new ItemStack(MahjongContent.SCORING_CHART);
        stack.set(MahjongComponents.CHART_SIZE, chartSize());
        return stack;
    }
}
