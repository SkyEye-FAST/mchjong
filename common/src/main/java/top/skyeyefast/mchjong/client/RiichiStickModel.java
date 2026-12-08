package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;

/** Vanilla resource-pack elements and textures, baked by each loader's native model pipeline. */
public final class RiichiStickModel {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("mchjong", "item/riichi_stick");
    /** The copper chain preset, modelled upright like a vanilla chain block. */
    public static final ResourceLocation COPPER_CHAIN = ResourceLocation.fromNamespaceAndPath("mchjong", "item/riichi_stick_copper_chain");
    /** The models each loader registers as standalone models. */
    public static final List<ResourceLocation> MODELS = List.of(ID, COPPER_CHAIN);
    public static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("mchjong", "textures/item/riichi_stick.png");
    public static final ResourceLocation COPPER_CHAIN_TEXTURE =
        ResourceLocation.fromNamespaceAndPath("mchjong", "textures/item/riichi_stick_copper_chain.png");
    private static Function<ResourceLocation, BakedModel> models;
    private RiichiStickModel() {}
    /** {@code lookup} returns the baked standalone model for one of {@link #MODELS}. */
    public static void initialize(Function<ResourceLocation, BakedModel> lookup) { models = lookup; }
    public static BakedModel copperChain() { return models.apply(COPPER_CHAIN); }
    public static void render(PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.translate(-.5, 0, -.5);
        ModelRendering.stick(pose, buffers, models.apply(ID), light);
        pose.popPose();
    }
}
