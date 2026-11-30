package top.skyeyefast.mchjong.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import top.skyeyefast.mchjong.world.SeatEntity;

/**
 * Seated at a table in first person, the local player's standing hand leans back around each tile's bottom edge by
 * the seated camera pitch, so the faces point at the camera as in the immersive view. Other players still see the hand
 * upright. Rendering and picking must read the same leaned poses; animation sources stay unleaned.
 */
final class SeatedLean {
    private SeatedLean() {}

    /** The lean in degrees for the viewer's hand at this table, or zero when the viewer is not seated there in first person. */
    static float degrees(BlockPos table) {
        var minecraft = Minecraft.getInstance();
        if (table == null || minecraft.player == null || !(minecraft.player.getVehicle() instanceof SeatEntity seat)
            || !seat.tablePos().equals(table) || !minecraft.options.getCameraType().isFirstPerson()) return 0;
        // The seated pitch itself, not the rendering camera, which shader passes may turn while drawing the same frame.
        return net.minecraft.util.Mth.clamp(TableSettings.get().camera().pitch(), 0f, 75f);
    }

    /** The center of a standing tile of this height after it leans back by {@code lean} degrees around its bottom edge. */
    static Vec3 position(Vec3 center, float yaw, float lean, double height) {
        double half = height / 2;
        var up = new Matrix4f().rotateY((float) Math.toRadians(yaw)).rotateX((float) Math.toRadians(-lean))
            .transformDirection(new Vector3f(0, (float) half, 0));
        return center.add(up.x, up.y - half, up.z);
    }
}
