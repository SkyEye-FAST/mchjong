package top.skyeyefast.mchjong.client;

import net.minecraft.resources.Identifier;

/** Shared texture identifiers for the compact riichi-stick HUD representation and chain preset. */
public final class RiichiStickModel {
    public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("mchjong", "textures/item/riichi_stick.png");
    public static final Identifier COPPER_CHAIN_TEXTURE =
        Identifier.fromNamespaceAndPath("mchjong", "textures/item/riichi_stick_copper_chain.png");
    private RiichiStickModel() {}
}
