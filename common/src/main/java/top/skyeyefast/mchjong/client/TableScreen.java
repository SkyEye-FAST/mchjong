package top.skyeyefast.mchjong.client;

import net.minecraft.core.BlockPos;

/** A live table screen with its own view controls. */
interface TableScreen {
    BlockPos tablePos();
    boolean immersive();
    void resetView();
}
