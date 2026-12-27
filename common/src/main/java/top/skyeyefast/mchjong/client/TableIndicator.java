package top.skyeyefast.mchjong.client;

import java.util.function.Function;
import net.minecraft.client.renderer.rendertype.RenderType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Central console readouts of automatic tables and of ordinary tables holding an electronic scorer. */
public final class TableIndicator {
    public static final double HALF_WIDTH = .265;
    public static final float CONSOLE_HEIGHT = .039f;
    static final Identifier CONSOLE_TEXTURE = Identifier.fromNamespaceAndPath("mchjong", "textures/furniture/console.png");
    private static final float SURFACE = (float) TableGeometry.FELT_Y + CONSOLE_HEIGHT;
    private static final int LAMP = 0xffffd58a;
    private static final int DIGIT = 0xffb9efcf;
    private static final int[] DIGITS = {0x3f, 0x06, 0x5b, 0x4f, 0x66, 0x6d, 0x7d, 0x07, 0x7f, 0x6f};
    private static final String[] WINDS = {"east", "south", "west", "north"};
    private TableIndicator() {}

    public static int segments(char character) {
        if (character == '-') return 0x40;
        if (character == '+') return 0xc0;
        if (character < '0' || character > '9') throw new IllegalArgumentException("Not a display digit");
        return DIGITS[character - '0'];
    }

    /** Whether a flat tile centered on the cell, turned and shifted by at most the given amounts, can reach the console. */
    static boolean overlapsConsole(double cellX, double cellZ, TileDimensions dimensions,
                                   double maxYawDegrees, double jitter, double margin) {
        double maxAngle = Math.toRadians(maxYawDegrees);
        double w = dimensions.width(), h = dimensions.height();
        double ax = Math.min(maxAngle, Math.atan2(h, w));
        double az = Math.min(maxAngle, Math.atan2(w, h));
        double halfX = (w * Math.cos(ax) + h * Math.sin(ax)) / 2;
        double halfZ = (w * Math.sin(az) + h * Math.cos(az)) / 2;
        return Math.abs(cellX) < HALF_WIDTH + halfX + jitter + margin
            && Math.abs(cellZ) < HALF_WIDTH + halfZ + jitter + margin;
    }

    /** The machine housing remains visible even before a match snapshot exists. */
    public static void renderStandby(PoseStack pose, Function<RenderType, VertexConsumer> buffers, int light) {
        housing(pose, buffers, light);
        var console = buffers.apply(FurnitureMesh.texture("console"));
        for (int seat = 0; seat < 4; seat++) {
            pose.pushPose();
            pose.rotateDegrees(Axis.YP, seat * 90);
            scoreBay(pose, console, light);
            pose.popPose();
        }
        var vertices = buffers.apply(TileRenderTypes.BACKS);
        for (int seat = 0; seat < 4; seat++) {
            pose.pushPose();
            pose.rotateDegrees(Axis.YP, seat * 90);
            panel(pose, vertices, -.14f, .237f, .14f, .242f, 0xff405052, light);
            pose.popPose();
        }
    }

    private static void housing(PoseStack pose, Function<RenderType, VertexConsumer> buffers, int light) {
        var console = buffers.apply(FurnitureMesh.texture("console"));
        texturedBox(pose, console, (float) -HALF_WIDTH, (float) TableGeometry.FELT_Y, (float) -HALF_WIDTH,
            (float) HALF_WIDTH, SURFACE - .004f, (float) HALF_WIDTH, light,
            0, 0, 48, 48, 0, 48, 48, 54);
        texturedBox(pose, console, -.25f, SURFACE - .004f, -.25f, .25f, SURFACE, .25f, light,
            2, 2, 46, 46, 0, 54, 48, 56);
    }

    private static void scoreBay(PoseStack pose, VertexConsumer out, int light) {
        texturedBox(pose, out, -.15f, SURFACE, .166f, .15f, SURFACE + .001f, .244f, light,
            0, 56, 30, 64, 1, 56, 29, 57);
    }

    private static void texturedBox(PoseStack pose, VertexConsumer out,
                                    float x0, float y0, float z0, float x1, float y1, float z1, int light,
                                    int tu0, int tv0, int tu1, int tv1, int su0, int sv0, int su1, int sv1) {
        float u0 = tu0 / 64f, v0 = tv0 / 64f, u1 = tu1 / 64f, v1 = tv1 / 64f;
        float e0 = su0 / 64f, f0 = sv0 / 64f, e1 = su1 / 64f, f1 = sv1 / 64f;
        // Top and bottom use the faceplate region; all four side walls use the side strip.
        quad(pose, out, light, e0, f0, e1, f1, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        quad(pose, out, light, e0, f0, e1, f1, 0, 0, -1, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
        quad(pose, out, light, u0, v0, u1, v1, 0, 1, 0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0);
        quad(pose, out, light, e0, f0, e1, f1, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(pose, out, light, e0, f0, e1, f1, 1, 0, 0, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
        quad(pose, out, light, e0, f0, e1, f1, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
    }

    private static void quad(PoseStack pose, VertexConsumer out, int light, float u0, float v0, float u1, float v1,
                             float nx, float ny, float nz, float... p) {
        float[] us = {u0, u1, u1, u0};
        float[] vs = {v1, v1, v0, v0};
        for (int i = 0; i < 4; i++) {
            out.addVertex(pose.last(), p[i * 3], p[i * 3 + 1], p[i * 3 + 2])
                .setColor(0xffffffff).setUv(us[i], vs[i]).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose.last(), nx, ny, nz);
        }
    }

    public static void render(RiichiView view, BlockPos tablePos, PoseStack pose, Function<RenderType, VertexConsumer> buffers, SubmitNodeCollector collector, int light) {
        var board = TableBoardState.live(view);
        render(board, view.phase() == RiichiView.Phase.TURN || view.phase() == RiichiView.Phase.REACTION,
            true, TablePointDisplay.active(tablePos), board.riichiDeposits().size(), pose, buffers, collector, light);
    }
    static void render(ChineseTableModel model, BlockPos tablePos, PoseStack pose, Function<RenderType, VertexConsumer> buffers, SubmitNodeCollector collector, int light) {
        render(model.board(), model.turnLamp(), model.seatWinds(), tablePos, pose, buffers, collector, light);
    }
    static void render(TableBoardState view, boolean playing, boolean winds, BlockPos tablePos,
                       PoseStack pose, Function<RenderType, VertexConsumer> buffers, SubmitNodeCollector collector, int light) {
        render(view, playing, winds, TablePointDisplay.active(tablePos), view.riichiSticks(), pose, buffers, collector, light);
    }
    private static void render(TableBoardState view, boolean playing, boolean winds, boolean differences, int deposited,
                               PoseStack pose, Function<RenderType, VertexConsumer> buffers, SubmitNodeCollector collector, int light) {
        housing(pose, buffers, light);
        var console = buffers.apply(FurnitureMesh.texture("console"));
        for (int seat = 0; seat < view.seats().size(); seat++) {
            pose.pushPose();
            pose.rotateDegrees(Axis.YP, seat * 90);
            scoreBay(pose, console, light);
            pose.popPose();
        }
        var vertices = buffers.apply(TileRenderTypes.BACKS);
        for (int seat = 0; seat < view.seats().size(); seat++) {
            pose.pushPose();
            pose.rotateDegrees(Axis.YP, seat * 90);
            panel(pose, vertices, -.14f, .237f, .14f, .242f,
                playing && seat == view.turn() ? LAMP : 0xff405052, light);
            boolean diff = TablePointDisplay.showDifference(view, seat, differences);
            long points = TablePointDisplay.displayedValue(view, seat, differences);
            number(pose, vertices, TablePointDisplay.formatted(points, diff), .032f, .176f, .048f, .214f,
                TablePointDisplay.color(points, diff, DIGIT), light);
            pose.popPose();
        }
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, Math.max(0, view.viewerSeat()) * 90);
        // Round number is a row of pips; the wall and stick pictograms identify their counters.
        for (int pip = 0; pip <= view.round() % view.players(); pip++)
            panel(pose, vertices, .002f + pip * .022f, -.066f, .012f + pip * .022f, -.056f, LAMP, light);
        for (int tile = 0; tile < 3; tile++)
            panel(pose, vertices, -.083f + tile * .015f, -.012f, -.071f + tile * .015f, .016f, DIGIT, light);
        number(pose, vertices, view.remaining(), .03f, -.022f, .046f, .08f, DIGIT, light);
        if (view.honba() >= 0) {
        panel(pose, vertices, -.104f, .065f, -.059f, .071f, LAMP, light);
        number(pose, vertices, view.honba(), -.026f, .047f, .036f, .068f, LAMP, light);
        panel(pose, vertices, .023f, .065f, .068f, .071f, DIGIT, light);
        number(pose, vertices, deposited, .102f, .047f, .036f, .068f, DIGIT, light);
        }
        pose.popPose();

        // Font rendering switches buffers; finish the machine mesh before drawing any text.
        for (int seat = 0; seat < view.seats().size(); seat++) {
            pose.pushPose();
            pose.rotateDegrees(Axis.YP, seat * 90);
            if (winds) wind(pose, collector, Math.floorMod(seat - view.dealer(), view.players()), -.119f, .202f, light);
            else label(pose, collector, Component.literal(Integer.toString(seat + 1)), -.119f, .202f, light);
            if (seat == view.dealer())
                label(pose, collector, Component.translatable("ui.mchjong.dealer"), .10f, .231f, .08f, .012f, light);
            pose.popPose();
        }
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, Math.max(0, view.viewerSeat()) * 90);
        if (winds) wind(pose, collector, Math.min(3, view.round() / view.players()), -.04f, -.061f, light);
        if (view.indicator() != null)
            label(pose, collector, view.indicator().title(), 0, .065f, .23f, .035f, light);
        pose.popPose();
    }

    private static void wind(PoseStack pose, SubmitNodeCollector collector, int wind, float x, float z, int light) {
        label(pose, collector, Component.translatable("wind.mchjong." + WINDS[wind] + ".short"), x, z, light);
    }
    private static void label(PoseStack pose, SubmitNodeCollector collector, Component text, float x, float z, int light) {
        label(pose, collector, text, x, z, .05f, .05f, light);
    }
    private static void label(PoseStack pose, SubmitNodeCollector collector, Component text, float x, float z,
                              float width, float height, int light) {
        var font = Minecraft.getInstance().font;
        float scale = Math.min(height / font.lineHeight, width / Math.max(1, font.width(text)));
        pose.pushPose();
        pose.translate(x, SURFACE + .004f, z);
        pose.rotateDegrees(Axis.XP, 90);
        pose.scale(scale, scale, scale);
        collector.submitText(pose, -font.width(text) / 2f, -font.lineHeight / 2f, text.getVisualOrderText(), false,
            Font.DisplayMode.NORMAL, light, LAMP, 0, 0);
        pose.popPose();
    }

    private static void number(PoseStack pose, VertexConsumer out, long value, float center, float z,
                               float height, float maxWidth, int color, int light) {
        number(pose, out, Long.toString(value), center, z, height, maxWidth, color, light);
    }

    private static void number(PoseStack pose, VertexConsumer out, String digits, float center, float z,
                               float height, float maxWidth, int color, int light) {
        height = Math.min(height, maxWidth / (.5f + (digits.length() - 1) * .675f));
        float width = height * .5f, pitch = width * 1.35f;
        float x = center - (digits.length() * pitch - (pitch - width)) / 2;
        for (char digit : digits.toCharArray()) {
            int mask = segments(digit);
            float t = height * .12f, middle = height / 2;
            float arm = width / 2 - t;
            float[][] bars = {
                {t, 0, width - t, t}, {width - t, t, width, middle - t / 2},
                {width - t, middle + t / 2, width, height - t}, {t, height - t, width - t, height},
                {0, middle + t / 2, t, height - t}, {0, t, t, middle - t / 2},
                {t, middle - t / 2, width - t, middle + t / 2},
                {width / 2 - t / 2, middle - arm, width / 2 + t / 2, middle + arm}
            };
            for (int bar = 0; bar < bars.length; bar++) if ((mask & 1 << bar) != 0) {
                var b = bars[bar];
                panel(pose, out, x + b[0], z + b[1], x + b[2], z + b[3], color, light);
            }
            x += pitch;
        }
    }

    /** One upward-facing surface, rather than coplanar top/bottom faces of a thin cuboid. */
    private static void panel(PoseStack pose, VertexConsumer out, float x0, float z0, float x1, float z1, int color, int light) {
        for (float[] p : new float[][]{{x0,z1}, {x1,z1}, {x1,z0}, {x0,z0}})
            out.addVertex(pose.last(), p[0], SURFACE + .003f, p[1]).setColor(color).setUv(TileMesh.SWATCH_U, TileMesh.SWATCH_V)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), 0, 1, 0);
    }
}
