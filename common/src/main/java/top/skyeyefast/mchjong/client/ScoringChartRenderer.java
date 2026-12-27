package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import top.skyeyefast.mchjong.engine.RiichiScoringTable;
import top.skyeyefast.mchjong.item.ScoringChartSize;
import top.skyeyefast.mchjong.world.ScoringChartEntity;

/** Renders the wall-hung Riichi mahjong scoring chart with a dark-oak frame and localized table text. */
public final class ScoringChartRenderer extends EntityRenderer<ScoringChartEntity, ScoringChartRenderer.State> {
    private static final Identifier PAPER_TEXTURE =
        Identifier.fromNamespaceAndPath("mchjong", "textures/gui/sprites/paper.png");

    private static final float HALF_DEPTH = 0.03125f;
    private static final float PAPER_Z = 0.016f;
    private static final float FILL_Z = 0.017f;
    private static final float GRID_Z = 0.018f;
    private static final float TEXT_Z = 0.020f;

    private static final int COLOR_TITLE_BG = 0xff1f4d42;
    private static final int COLOR_BRASS_RULE = 0xffc89c4c;
    private static final int COLOR_NONDEALER_BG = 0xff235347;
    private static final int COLOR_DEALER_BG = 0xff9e2a22;
    private static final int COLOR_SUBHEAD_BG = 0xffe0d6be;
    private static final int COLOR_ALT_ROW = 0xffe7dfd0;
    private static final int COLOR_MANGAN_BG = 0xfff3dfd8;
    private static final int COLOR_LIMIT_HEAD = 0xffe8d2c6;
    private static final int COLOR_GRID = 0xff8b7d65;
    private static final int COLOR_BORDER = 0xff3a2f22;

    private static final int INK = 0xff2b2218;
    private static final int INK_MUTED = 0xff5a4a3a;
    private static final int INK_FAINT = 0xff9a8e7a;
    private static final int INK_RED = 0xffb22c24;
    private static final int INK_HEADER = 0xfff5eedc;
    private static final int INK_GOLD = 0xfff0d48a;

    public static final class State extends EntityRenderState {
        private ScoringChartSize size = ScoringChartSize.STANDARD;
        private Direction direction = Direction.SOUTH;
    }

    public ScoringChartRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override public State createRenderState() {
        return new State();
    }

    @Override public void extractRenderState(ScoringChartEntity entity, State state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.size = entity.chartSize();
        state.direction = entity.getDirection();
    }

    @Override public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        ScoringChartSize size = state.size;
        float w = size.width();
        float h = size.height();
        float hw = w / 2f;
        float hh = h / 2f;
        float frameW = size == ScoringChartSize.COMPACT ? 0.0625f : size == ScoringChartSize.LARGE ? 0.085f : 0.075f;
        float innerW = w - 2f * frameW;
        float innerH = h - 2f * frameW;

        Layout layout = Layout.forSize(size);
        float scale = Math.min((innerW - 0.04f) / layout.canvasW, (innerH - 0.04f) / layout.canvasH);
        float originX = -(layout.canvasW * scale) / 2f;
        float originY = (layout.canvasH * scale) / 2f;
        int packedLight = state.lightCoords;

        var buffers = new DeferredBuffers(collector);
        pose.pushPose();
        // Local +Z faces away from the supporting wall, +X is viewer right, +Y is up.
        pose.mulPose(Axis.YP.rotationDegrees(-state.direction.toYRot()));

        drawFrameAndBacking(pose, buffers, hw, hh, frameW, innerW, innerH, packedLight);
        drawBoardGeometry(pose, buffers.getBuffer(TileRenderTypes.BACKS), layout, originX, originY, scale, packedLight);
        buffers.submit(pose);

        pose.pushPose();
        pose.translate(originX, originY, TEXT_Z);
        pose.scale(scale, -scale, scale);
        drawBoardText(pose, collector, Minecraft.getInstance().font, layout, packedLight);
        pose.popPose();

        pose.popPose();
        super.submit(state, pose, collector, camera);
    }

    private static void drawFrameAndBacking(PoseStack pose, MultiBufferSource buffers,
                                            float hw, float hh, float frameW, float innerW, float innerH, int light) {
        VertexConsumer wood = buffers.getBuffer(FurnitureMesh.texture("wood_dark_oak"));
        // Solid wooden backplate behind the recessed paper sheet.
        FurnitureShape.box(pose, wood, -hw, -hh, -HALF_DEPTH, hw, hh, -HALF_DEPTH + 0.016f, 0xffd8cec2, light);
        // Four mitred-look dark oak rails around the perimeter.
        FurnitureShape.box(pose, wood, -hw, hh - frameW, -HALF_DEPTH, hw, hh, HALF_DEPTH, 0xffffffff, light);
        FurnitureShape.box(pose, wood, -hw, -hh, -HALF_DEPTH, hw, -hh + frameW, HALF_DEPTH, 0xffece6de, light);
        FurnitureShape.box(pose, wood, -hw, -hh + frameW, -HALF_DEPTH, -hw + frameW, hh - frameW, HALF_DEPTH, 0xfff0ebe4, light);
        FurnitureShape.box(pose, wood, hw - frameW, -hh + frameW, -HALF_DEPTH, hw, hh - frameW, HALF_DEPTH, 0xffe0d8ce, light);

        // Brass corner inlays on the front face of the frame.
        VertexConsumer brass = buffers.getBuffer(FurnitureMesh.texture("brass"));
        float corner = frameW * 1.15f;
        float lip = frameW * 0.22f;
        float bz0 = HALF_DEPTH - 0.002f;
        float bz1 = HALF_DEPTH + 0.001f;
        for (int sx : new int[]{-1, 1}) {
            for (int sy : new int[]{-1, 1}) {
                float ox = sx < 0 ? -hw : hw - corner;
                float oy = sy < 0 ? -hh : hh - lip;
                FurnitureShape.box(pose, brass, ox, oy, bz0, ox + corner, oy + lip, bz1, 0xffffffff, light);
                float vx = sx < 0 ? -hw : hw - lip;
                float vy = sy < 0 ? -hh : hh - corner;
                FurnitureShape.box(pose, brass, vx, vy, bz0, vx + lip, vy + corner, bz1, 0xffffffff, light);
            }
        }

        // Recessed ivory paper surface tiled cleanly across the inner opening.
        VertexConsumer paper = buffers.getBuffer(RenderTypes.entityCutout(PAPER_TEXTURE));
        float x0 = -hw + frameW;
        float y0 = -hh + frameW;
        float x1 = hw - frameW;
        float y1 = hh - frameW;
        float uMax = innerW * 2f;
        float vMax = innerH * 2f;
        paper.addVertex(pose.last(), x0, y0, PAPER_Z).setColor(0xffffffff).setUv(0f, vMax)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), 0f, 0f, 1f);
        paper.addVertex(pose.last(), x1, y0, PAPER_Z).setColor(0xffffffff).setUv(uMax, vMax)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), 0f, 0f, 1f);
        paper.addVertex(pose.last(), x1, y1, PAPER_Z).setColor(0xffffffff).setUv(uMax, 0f)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), 0f, 0f, 1f);
        paper.addVertex(pose.last(), x0, y1, PAPER_Z).setColor(0xffffffff).setUv(0f, 0f)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), 0f, 0f, 1f);
    }

    private static void drawBoardGeometry(PoseStack pose, VertexConsumer out, Layout l,
                                          float originX, float originY, float scale, int light) {
        // Title bar & brass divider.
        rect(pose, out, l, originX, originY, scale, 0, 0, l.canvasW, l.titleH, FILL_Z, COLOR_TITLE_BG, light);
        rect(pose, out, l, originX, originY, scale, 0, l.titleH, l.canvasW, 2, GRID_Z, COLOR_BRASS_RULE, light);

        // Side-by-side Non-dealer & Dealer han/fu tables.
        drawHanTableGeometry(pose, out, l, originX, originY, scale, l.leftX, l.tablesY, l.tableW, COLOR_NONDEALER_BG, light);
        drawHanTableGeometry(pose, out, l, originX, originY, scale, l.rightX, l.tablesY, l.tableW, COLOR_DEALER_BG, light);

        // Limit hands section.
        if (l.stackedLimits) {
            drawStackedLimitsGeometry(pose, out, l, originX, originY, scale, light);
        } else {
            drawStripLimitsGeometry(pose, out, l, originX, originY, scale, light);
        }
    }

    private static void drawHanTableGeometry(PoseStack pose, VertexConsumer out, Layout l,
                                             float ox, float oy, float s, float x, float y, float w,
                                             int headColor, int light) {
        float tableH = l.secH + l.colH + l.fuRows.size() * l.rowH;
        rect(pose, out, l, ox, oy, s, x, y, w, l.secH, FILL_Z, headColor, light);
        rect(pose, out, l, ox, oy, s, x, y + l.secH, w, l.colH, FILL_Z, COLOR_SUBHEAD_BG, light);
        float bodyY = y + l.secH + l.colH;
        for (int r = 0; r < l.fuRows.size(); r++) {
            int fu = l.fuRows.get(r);
            float ry = bodyY + r * l.rowH;
            if (r % 2 == 1) {
                rect(pose, out, l, ox, oy, s, x, ry, w, l.rowH, FILL_Z, COLOR_ALT_ROW, light);
            }
            for (int c = 0; c < 4; c++) {
                var cell = RiichiScoringTable.cell(c + 1, fu, false);
                if (cell.mangan()) {
                    float cx = x + l.fuColW + c * l.hanColW;
                    rect(pose, out, l, ox, oy, s, cx, ry, l.hanColW, l.rowH, FILL_Z + 0.0002f, COLOR_MANGAN_BG, light);
                }
            }
        }
        // Horizontal grid lines.
        rect(pose, out, l, ox, oy, s, x, y + l.secH, w, 1, GRID_Z, COLOR_BORDER, light);
        rect(pose, out, l, ox, oy, s, x, bodyY, w, 1, GRID_Z, COLOR_BORDER, light);
        for (int r = 1; r < l.fuRows.size(); r++) {
            rect(pose, out, l, ox, oy, s, x, bodyY + r * l.rowH, w, 0.7f, GRID_Z, COLOR_GRID, light);
        }
        // Vertical grid lines.
        for (int c = 0; c < 4; c++) {
            float vx = x + l.fuColW + c * l.hanColW;
            rect(pose, out, l, ox, oy, s, vx, y + l.secH, 0.7f, l.colH + l.fuRows.size() * l.rowH, GRID_Z,
                c == 0 ? COLOR_BORDER : COLOR_GRID, light);
        }
        border(pose, out, l, ox, oy, s, x, y, w, tableH, 1.2f, COLOR_BORDER, light);
    }

    private static void drawStripLimitsGeometry(PoseStack pose, VertexConsumer out, Layout l,
                                                float ox, float oy, float s, int light) {
        var limits = RiichiScoringTable.limits();
        float x = l.leftX;
        float y = l.limitsY;
        float w = l.canvasW - 2f * l.pad;
        float colW = w / limits.size();
        rect(pose, out, l, ox, oy, s, x, y, w, l.limitHeadH, FILL_Z, COLOR_LIMIT_HEAD, light);
        rect(pose, out, l, ox, oy, s, x, y + l.limitHeadH, w, l.limitBodyH, FILL_Z, 0xfff7f1e3, light);
        rect(pose, out, l, ox, oy, s, x, y + l.limitHeadH, w, 0.9f, GRID_Z, COLOR_BORDER, light);
        for (int i = 1; i < limits.size(); i++) {
            rect(pose, out, l, ox, oy, s, x + i * colW, y, 0.8f, l.limitHeadH + l.limitBodyH, GRID_Z, COLOR_GRID, light);
        }
        border(pose, out, l, ox, oy, s, x, y, w, l.limitHeadH + l.limitBodyH, 1.2f, COLOR_BORDER, light);
    }

    private static void drawStackedLimitsGeometry(PoseStack pose, VertexConsumer out, Layout l,
                                                  float ox, float oy, float s, int light) {
        var limits = RiichiScoringTable.limits();
        float x = l.leftX;
        float y = l.limitsY;
        float w = l.canvasW - 2f * l.pad;
        float h = l.limitHeadH + limits.size() * l.limitRowH;
        rect(pose, out, l, ox, oy, s, x, y, w, l.limitHeadH, FILL_Z, COLOR_TITLE_BG, light);
        for (int r = 0; r < limits.size(); r++) {
            if (r % 2 == 1) {
                rect(pose, out, l, ox, oy, s, x, y + l.limitHeadH + r * l.limitRowH, w, l.limitRowH, FILL_Z, COLOR_ALT_ROW, light);
            }
            if (r > 0) {
                rect(pose, out, l, ox, oy, s, x, y + l.limitHeadH + r * l.limitRowH, w, 0.7f, GRID_Z, COLOR_GRID, light);
            }
        }
        float[] cols = {w * 0.28f, w * 0.44f, w * 0.72f};
        for (float cx : cols) {
            rect(pose, out, l, ox, oy, s, x + cx, y, 0.8f, h, GRID_Z, COLOR_GRID, light);
        }
        border(pose, out, l, ox, oy, s, x, y, w, h, 1.2f, COLOR_BORDER, light);
    }

    private static void drawBoardText(PoseStack pose, SubmitNodeCollector collector, Font font, Layout l, int light) {
        // Title bar.
        drawTextCentered(pose, collector, font, Component.translatable("chart.mchjong.title"),
            l.canvasW / 2f, l.titleH / 2f, l.canvasW - 24f, l.titleH * 0.62f, INK_HEADER, light);

        // Non-dealer & Dealer tables.
        drawHanTableText(pose, collector, font, l, l.leftX, l.tablesY, l.tableW, false, light);
        drawHanTableText(pose, collector, font, l, l.rightX, l.tablesY, l.tableW, true, light);

        // Limit section.
        if (l.stackedLimits) {
            drawStackedLimitsText(pose, collector, font, l, light);
        } else {
            drawStripLimitsText(pose, collector, font, l, light);
        }

        // Bottom footnote.
        drawTextCentered(pose, collector, font, Component.translatable("chart.mchjong.footnote"),
            l.canvasW / 2f, l.footY + l.footH / 2f, l.canvasW - 2f * l.pad, l.footH * 0.68f, INK_MUTED, light);
    }

    private static void drawHanTableText(PoseStack pose, SubmitNodeCollector collector, Font font, Layout l,
                                         float x, float y, float w, boolean dealer, int light) {
        Component heading = Component.translatable(dealer ? "chart.mchjong.dealer" : "chart.mchjong.nondealer");
        drawTextCentered(pose, collector, font, heading, x + w / 2f, y + l.secH / 2f, w - 8f, l.secH * 0.62f, INK_HEADER, light);

        float colY = y + l.secH;
        drawTextCentered(pose, collector, font, Component.translatable("chart.mchjong.fu"),
            x + l.fuColW / 2f, colY + l.colH / 2f, l.fuColW - 4f, l.colH * 0.62f, INK, light);
        for (int c = 0; c < 4; c++) {
            Component hanLabel = Component.translatable("chart.mchjong.han", c + 1);
            drawTextCentered(pose, collector, font, hanLabel,
                x + l.fuColW + (c + 0.5f) * l.hanColW, colY + l.colH / 2f, l.hanColW - 4f, l.colH * 0.62f, INK, light);
        }

        float bodyY = colY + l.colH;
        for (int r = 0; r < l.fuRows.size(); r++) {
            int fu = l.fuRows.get(r);
            float ry = bodyY + r * l.rowH;
            drawTextCentered(pose, collector, font, Component.literal(Integer.toString(fu)),
                x + l.fuColW / 2f, ry + l.rowH / 2f, l.fuColW - 4f, l.rowH * 0.48f, INK, light);

            for (int c = 0; c < 4; c++) {
                var cell = RiichiScoringTable.cell(c + 1, fu, false);
                float cx = x + l.fuColW + (c + 0.5f) * l.hanColW;
                if (cell.mangan()) {
                    String ron = Integer.toString(dealer ? cell.dealerRon() : cell.childRon());
                    String tsumo = dealer
                        ? Component.translatable("chart.mchjong.dealer_tsumo", cell.dealerTsumoEach()).getString()
                        : cell.childTsumoChild() + "/" + cell.childTsumoDealer();
                    drawTextCentered(pose, collector, font, Component.translatable("chart.mchjong.mangan"),
                        cx, ry + l.rowH * 0.33f, l.hanColW - 5f, l.rowH * 0.38f, INK_RED, light);
                    drawTextCentered(pose, collector, font, Component.literal(ron + " (" + tsumo + ")"),
                        cx, ry + l.rowH * 0.72f, l.hanColW - 4f, l.rowH * 0.28f, INK_MUTED, light);
                } else {
                    String ron = cell.ronAllowed()
                        ? (dealer ? cell.dealerRon() : cell.childRon()) + (cell.kiriageCandidate() ? "*" : "")
                        : "-";
                    String tsumo = cell.tsumoAllowed()
                        ? (dealer
                            ? Component.translatable("chart.mchjong.dealer_tsumo", cell.dealerTsumoEach()).getString()
                            : cell.childTsumoChild() + "/" + cell.childTsumoDealer())
                        : "-";
                    drawTextCentered(pose, collector, font, Component.literal(ron),
                        cx, ry + l.rowH * 0.34f, l.hanColW - 5f, l.rowH * 0.40f,
                        cell.ronAllowed() ? (cell.kiriageCandidate() ? INK_RED : INK) : INK_FAINT, light);
                    drawTextCentered(pose, collector, font, Component.literal(tsumo),
                        cx, ry + l.rowH * 0.73f, l.hanColW - 4f, l.rowH * 0.31f,
                        cell.tsumoAllowed() ? INK_MUTED : INK_FAINT, light);
                }
            }
        }
    }

    private static void drawStripLimitsText(PoseStack pose, SubmitNodeCollector collector, Font font, Layout l, int light) {
        var limits = RiichiScoringTable.limits();
        float x = l.leftX;
        float y = l.limitsY;
        float colW = (l.canvasW - 2f * l.pad) / limits.size();
        for (int i = 0; i < limits.size(); i++) {
            var limit = limits.get(i);
            float cx = x + (i + 0.5f) * colW;
            Component label = Component.translatable("chart.mchjong." + limit.id());
            Component hanRange = Component.translatable(hanRangeKey(limit.id()));
            drawTextCentered(pose, collector, font, label,
                cx, y + l.limitHeadH * 0.36f, colW - 6f, l.limitHeadH * 0.46f, INK_RED, light);
            drawTextCentered(pose, collector, font, hanRange,
                cx, y + l.limitHeadH * 0.77f, colW - 6f, l.limitHeadH * 0.32f, INK_MUTED, light);

            String childLine = limit.childRon() + " (" + limit.childTsumoChild() + "/" + limit.childTsumoDealer() + ")";
            String dealerLine = limit.dealerRon() + " (" + Component.translatable("chart.mchjong.dealer_tsumo", limit.dealerTsumoEach()).getString() + ")";
            drawTextCentered(pose, collector, font, Component.literal(childLine),
                cx, y + l.limitHeadH + l.limitBodyH * 0.33f, colW - 6f, l.limitBodyH * 0.34f, INK, light);
            drawTextCentered(pose, collector, font, Component.literal(dealerLine),
                cx, y + l.limitHeadH + l.limitBodyH * 0.72f, colW - 6f, l.limitBodyH * 0.34f, INK_RED, light);
        }
    }

    private static void drawStackedLimitsText(PoseStack pose, SubmitNodeCollector collector, Font font, Layout l, int light) {
        var limits = RiichiScoringTable.limits();
        float x = l.leftX;
        float y = l.limitsY;
        float w = l.canvasW - 2f * l.pad;
        float c1 = w * 0.28f;
        float c2 = w * 0.44f;
        float c3 = w * 0.72f;
        drawTextCentered(pose, collector, font, Component.translatable("chart.mchjong.limits"),
            x + c1 / 2f, y + l.limitHeadH / 2f, c1 - 6f, l.limitHeadH * 0.56f, INK_HEADER, light);
        drawTextCentered(pose, collector, font, Component.translatable("chart.mchjong.han_range"),
            x + (c1 + c2) / 2f, y + l.limitHeadH / 2f, c2 - c1 - 6f, l.limitHeadH * 0.56f, INK_HEADER, light);
        drawTextCentered(pose, collector, font, Component.translatable("chart.mchjong.nondealer"),
            x + (c2 + c3) / 2f, y + l.limitHeadH / 2f, c3 - c2 - 6f, l.limitHeadH * 0.56f, INK_GOLD, light);
        drawTextCentered(pose, collector, font, Component.translatable("chart.mchjong.dealer"),
            x + (c3 + w) / 2f, y + l.limitHeadH / 2f, w - c3 - 6f, l.limitHeadH * 0.56f, INK_GOLD, light);

        for (int r = 0; r < limits.size(); r++) {
            var limit = limits.get(r);
            float cy = y + l.limitHeadH + (r + 0.5f) * l.limitRowH;
            drawTextCentered(pose, collector, font, Component.translatable("chart.mchjong." + limit.id()),
                x + c1 / 2f, cy, c1 - 8f, l.limitRowH * 0.58f, INK_RED, light);
            drawTextCentered(pose, collector, font, Component.translatable(hanRangeKey(limit.id())),
                x + (c1 + c2) / 2f, cy, c2 - c1 - 6f, l.limitRowH * 0.50f, INK_MUTED, light);
            String child = limit.childRon() + " (" + limit.childTsumoChild() + "/" + limit.childTsumoDealer() + ")";
            String dealer = limit.dealerRon() + " (" + Component.translatable("chart.mchjong.dealer_tsumo", limit.dealerTsumoEach()).getString() + ")";
            drawTextCentered(pose, collector, font, Component.literal(child),
                x + (c2 + c3) / 2f, cy, c3 - c2 - 6f, l.limitRowH * 0.54f, INK, light);
            drawTextCentered(pose, collector, font, Component.literal(dealer),
                x + (c3 + w) / 2f, cy, w - c3 - 6f, l.limitRowH * 0.54f, INK_RED, light);
        }
    }

    private static String hanRangeKey(String id) {
        return switch (id) {
            case "mangan" -> "chart.mchjong.han_5";
            case "haneman" -> "chart.mchjong.han_6_7";
            case "baiman" -> "chart.mchjong.han_8_10";
            case "sanbaiman" -> "chart.mchjong.han_11_12";
            default -> "chart.mchjong.han_13_plus";
        };
    }

    private static void drawTextCentered(PoseStack pose, SubmitNodeCollector collector, Font font, Component text,
                                         float cx, float cy, float maxWidth, float maxHeight, int color, int light) {
        int rawW = Math.max(1, font.width(text));
        float textScale = Math.min(maxHeight / font.lineHeight, maxWidth / rawW);
        pose.pushPose();
        pose.translate(cx, cy, 0f);
        pose.scale(textScale, textScale, 1f);
        collector.submitText(pose, -rawW / 2f, -font.lineHeight / 2f, text.getVisualOrderText(), false,
            Font.DisplayMode.NORMAL, light, color, 0, 0);
        pose.popPose();
    }

    private static void rect(PoseStack pose, VertexConsumer out, Layout l, float ox, float oy, float s,
                             float x, float y, float w, float h, float z, int color, int light) {
        float x0 = ox + x * s;
        float x1 = ox + (x + w) * s;
        float yTop = oy - y * s;
        float yBot = oy - (y + h) * s;
        out.addVertex(pose.last(), x0, yBot, z).setColor(color).setUv(TileMesh.SWATCH_U, TileMesh.SWATCH_V)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), 0f, 0f, 1f);
        out.addVertex(pose.last(), x1, yBot, z).setColor(color).setUv(TileMesh.SWATCH_U, TileMesh.SWATCH_V)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), 0f, 0f, 1f);
        out.addVertex(pose.last(), x1, yTop, z).setColor(color).setUv(TileMesh.SWATCH_U, TileMesh.SWATCH_V)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), 0f, 0f, 1f);
        out.addVertex(pose.last(), x0, yTop, z).setColor(color).setUv(TileMesh.SWATCH_U, TileMesh.SWATCH_V)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose.last(), 0f, 0f, 1f);
    }

    private static void border(PoseStack pose, VertexConsumer out, Layout l, float ox, float oy, float s,
                               float x, float y, float w, float h, float t, int color, int light) {
        rect(pose, out, l, ox, oy, s, x, y, w, t, GRID_Z, color, light);
        rect(pose, out, l, ox, oy, s, x, y + h - t, w, t, GRID_Z, color, light);
        rect(pose, out, l, ox, oy, s, x, y, t, h, GRID_Z, color, light);
        rect(pose, out, l, ox, oy, s, x + w - t, y, t, h, GRID_Z, color, light);
    }

    private record Layout(
        float canvasW, float canvasH, float pad, float titleH,
        float tablesY, float leftX, float rightX, float tableW,
        float secH, float colH, float rowH, float fuColW, float hanColW,
        boolean stackedLimits, float limitsY, float limitHeadH, float limitBodyH, float limitRowH,
        float footY, float footH, List<Integer> fuRows
    ) {
        static Layout forSize(ScoringChartSize size) {
            return switch (size) {
                case COMPACT -> make(560, 260, 8, 22, 16, 13, 18.5f, 28, false, 20, 24, 0, 14, RiichiScoringTable.COMPACT_FU_ROWS);
                case MEDIUM -> make(490, 490, 10, 28, 20, 16, 22f, 26, true, 20, 0, 21, 18, RiichiScoringTable.FU_ROWS);
                case STANDARD, LARGE -> make(570, 370, 10, 26, 19, 15, 21f, 30, false, 24, 28, 0, 16, RiichiScoringTable.FU_ROWS);
            };
        }

        private static Layout make(float cw, float ch, float pad, float titleH, float secH, float colH, float rowH,
                                   float fuColW, boolean stackedLimits, float limitHeadH, float limitBodyH,
                                   float limitRowH, float footH, List<Integer> fuRows) {
            float gap = 10f;
            float tableW = (cw - 2f * pad - gap) / 2f;
            float hanColW = (tableW - fuColW) / 4f;
            float tablesY = titleH + 6f;
            float tablesBottom = tablesY + secH + colH + fuRows.size() * rowH;
            float limitsY = tablesBottom + 8f;
            float limitsH = stackedLimits ? limitHeadH + RiichiScoringTable.limits().size() * limitRowH : limitHeadH + limitBodyH;
            float footY = limitsY + limitsH + 4f;
            return new Layout(cw, ch, pad, titleH, tablesY, pad, pad + tableW + gap, tableW,
                secH, colH, rowH, fuColW, hanColW, stackedLimits, limitsY, limitHeadH, limitBodyH, limitRowH,
                footY, footH, fuRows);
        }
    }
}
