package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.Function;
import net.minecraft.client.renderer.rendertype.RenderType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.Blocks;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Physical deposits share four central lanes, above the machine panel or directly on the felt. */
public final class RiichiDeposits {
    public static final float LANE_Z = .136f;
    public static final float HALF_LENGTH = .11f;
    public static final float HALF_WIDTH = .011f;
    public static final float HEIGHT = .012f;
    public record Stick(int seat, int layer, boolean declared) {}
    private RiichiDeposits() {}

    public static List<Stick> sticks(RiichiView view) {
        int count = view.riichiSticks();
        int declarations = (int) view.seats().stream().filter(RiichiView.Seat::riichi).count();
        int carried = Math.max(0, count - declarations);
        int[] layers = new int[view.seats().size()];
        var result = new ArrayList<Stick>();
        for (int i = 0; i < carried; i++) {
            int seat = i % layers.length;
            result.add(new Stick(seat, layers[seat]++, false));
        }
        for (int seat = 0; seat < layers.length && result.size() < count; seat++)
            if (view.seats().get(seat).riichi()) result.add(new Stick(seat, layers[seat]++, true));
        return List.copyOf(result);
    }

    public static void render(RiichiView view, boolean console, RiichiAnimation animation, boolean animated, long now,
                              PoseStack pose, Function<RenderType, VertexConsumer> buffers, net.minecraft.client.renderer.SubmitNodeCollector collector, int light) {
        for (var stick : sticks(view)) {
            double progress = animated && stick.declared() ? animation.riichiProgress(stick.seat(), now) : 1;
            var id = stick.seat() == view.viewerSeat() ? TableSettings.get().riichiStickPreset
                : RiichiStickPresets.forPlayer(view.seats().get(stick.seat()).name());
            var block = RiichiStickPresets.block(id);
            boolean bamboo = block == Blocks.BAMBOO, chain = RiichiStickPresets.isCopperChain(id);
            var preset = RiichiStickPresets.definition(id);
            float length = preset == null ? 1 : preset.length() / RiichiStickPresets.DEFAULT_LENGTH;
            float width = preset == null ? 1 : preset.width() / RiichiStickPresets.DEFAULT_WIDTH;
            float height = preset == null ? 1 : preset.height() / RiichiStickPresets.DEFAULT_HEIGHT;
            float nativeCross = chain ? .14f : bamboo ? .12f : .08f;
            // The copper chain model is two crossed planes, each three texels wide, centered on the block axis and turned 45 degrees.
            float chainRadius = (float) (nativeCross * 1.5 / (16 * Math.sqrt(2)));
            float renderedHeight = chain ? 2 * chainRadius : bamboo ? .025f : block != null ? .02f : HEIGHT * height;
            boolean upright = chain || block != null;
            pose.pushPose();
            pose.rotateDegrees(Axis.YP, stick.seat() * 90);
            pose.translate(0, TableGeometry.FELT_Y + (console ? .044 : .002) + stick.layer() * (renderedHeight + .002)
                + Math.sin(progress * Math.PI) * .09, RiichiTableScene.HAND_Z + (LANE_Z - RiichiTableScene.HAND_Z) * progress);
            if (upright) {
                // Block models stand upright. Lay their long axis along the deposit lane.
                float nativeLength = bamboo ? HALF_LENGTH * 2 : HALF_LENGTH * 1.45f;
                pose.translate(nativeLength / 2, chain ? chainRadius - nativeCross / 2 : 0, -nativeCross / 2);
                pose.rotateDegrees(Axis.ZP, 90);
                pose.scale(nativeCross, nativeLength, nativeCross);
                var renderedBlock = chain ? Blocks.COPPER_CHAIN.weathering().unaffected() : block;
                var renderState = new net.minecraft.client.renderer.block.BlockModelRenderState();
                new net.minecraft.client.renderer.block.BlockModelResolver(Minecraft.getInstance().getModelManager())
                    .update(renderState, renderedBlock.defaultBlockState(),
                    net.minecraft.client.renderer.block.model.BlockDisplayContext.create());
                renderState.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, 0);
            } else {
                pose.scale(HALF_LENGTH / FurnitureMesh.STICK_HALF_LENGTH * length,
                    renderedHeight / FurnitureMesh.STICK_HEIGHT,
                    HALF_WIDTH / FurnitureMesh.STICK_HALF_WIDTH * width);
                if (preset == null) FurnitureMesh.stick(pose, buffers, light, 1000);
                else FurnitureMesh.customStick(pose, buffers, light, preset.texture());
            }
            pose.popPose();
        }
    }

    /** Renders {@code count} 1000-point centre sticks across the table's central deposit lanes. */
    static void renderCount(int count, int seats, boolean console, PoseStack pose, Function<RenderType, VertexConsumer> buffers, int light) {
        if (count <= 0 || seats <= 0) return;
        int[] layers = new int[seats];
        for (int i = 0; i < count; i++) {
            int seat = i % seats;
            int layer = layers[seat]++;
            pose.pushPose();
            pose.rotateDegrees(Axis.YP, seat * 90);
            pose.translate(0, TableGeometry.FELT_Y + (console ? .044 : .002) + layer * (HEIGHT + .002), LANE_Z);
            pose.scale(HALF_LENGTH / FurnitureMesh.STICK_HALF_LENGTH,
                HEIGHT / FurnitureMesh.STICK_HEIGHT,
                HALF_WIDTH / FurnitureMesh.STICK_HALF_WIDTH);
            FurnitureMesh.stick(pose, buffers, light, 1000);
            pose.popPose();
        }
    }
}
