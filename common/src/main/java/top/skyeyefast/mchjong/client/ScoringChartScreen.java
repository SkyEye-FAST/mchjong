package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.RiichiScoringTable;

/** Interactive close-up viewer for the complete Riichi mahjong scoring chart. */
public final class ScoringChartScreen extends Screen {
    private static final int MAX_PANEL_W = 560;
    private static final int WIDE_THRESHOLD = 450;
    private static final int FOOTER_H = 18;
    private static final int HEADER_H = 16;
    private static final int TAB_H = 18;

    private static final int INK = MahjongUi.INK;
    private static final int INK_RED = MahjongUi.RED_INK;
    private static final int INK_MUTED = 0xff5a4a3a;
    private static final int INK_FAINT = 0xff9a8e7a;
    private static final int INK_HEADER = 0xfff5eedc;
    private static final int NONDEALER_BG = 0xff235347;
    private static final int DEALER_BG = 0xff9e2a22;
    private static final int SUBHEAD_BG = 0xffe0d6be;
    private static final int ALT_ROW_BG = 0xffe6ddca;
    private static final int MANGAN_BG = 0xfff3dfd8;
    private static final int KIRIAGE_BG = 0xfff6ecc9;
    private static final int LIMIT_HEAD_BG = 0xffe8d2c6;
    private static final int GRID_COLOR = 0xff8b7d65;
    private static final int BORDER_COLOR = 0xff3a2f22;

    private record CellBox(int x, int y, int w, int h, List<Component> tooltip) {
        boolean contains(int mx, int my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<CellBox> hitBoxes = new ArrayList<>();
    private boolean kiriageMangan;
    private int compactTab;
    private boolean wide;
    private int panelX, panelY, panelW, panelH;
    private int sheetX, sheetY, sheetW, sheetH;

    public ScoringChartScreen() {
        super(Component.translatable("chart.mchjong.title"));
    }

    public static void open() {
        Minecraft.getInstance().setScreen(new ScoringChartScreen());
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {}

    @Override protected void init() {
        clearWidgets();
        panelW = Math.min(MAX_PANEL_W, width - 2 * MahjongUi.PANEL_MARGIN);
        panelH = Math.min(340, height - 2 * MahjongUi.PANEL_MARGIN);
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;
        wide = panelW >= WIDE_THRESHOLD;

        int innerX = panelX + MahjongUi.INSET;
        int innerW = panelW - 2 * MahjongUi.INSET;
        int headerY = panelY + MahjongUi.INSET;

        Component toggleLabel = Component.translatable("chart.mchjong.kiriage_toggle");
        int toggleW = Math.min(innerW / 2, MahjongButton.checkWidth(font, toggleLabel));
        addRenderableWidget(MahjongButton.create(toggleLabel, ignored -> {
            kiriageMangan = !kiriageMangan;
            rebuildWidgets();
        }).bounds(innerX + innerW - toggleW, headerY, toggleW, HEADER_H).build().check(toggleLabel, kiriageMangan));

        int contentTop = headerY + HEADER_H + 4;
        if (!wide) {
            int gap = 4;
            int tabW = (innerW - 2 * gap) / 3;
            String[] keys = {"chart.mchjong.nondealer", "chart.mchjong.dealer", "chart.mchjong.limits"};
            for (int i = 0; i < 3; i++) {
                int tab = i;
                addRenderableWidget(MahjongButton.create(Component.translatable(keys[i]), ignored -> {
                    compactTab = tab;
                    rebuildWidgets();
                }).bounds(innerX + i * (tabW + gap), contentTop, tabW, TAB_H).build().selected(compactTab == i));
            }
            contentTop += TAB_H + 4;
        }

        int footerY = panelY + panelH - MahjongUi.INSET - FOOTER_H;
        sheetX = innerX;
        sheetY = contentTop;
        sheetW = innerW;
        sheetH = Math.max(80, footerY - 5 - sheetY);

        boolean hasManual = RuleHelp.hasHandbook();
        int btnW = hasManual ? Math.min(100, (innerW - 6) / 2) : Math.min(100, innerW);
        int totalBtnW = hasManual ? btnW * 2 + 6 : btnW;
        int btnX = panelX + (panelW - totalBtnW) / 2;
        addRenderableWidget(MahjongButton.create(Component.translatable("gui.done"), ignored -> onClose())
            .bounds(btnX, footerY, btnW, FOOTER_H).build().primary());
        if (hasManual) {
            addRenderableWidget(MahjongButton.create(Component.translatable("rules.mchjong.manual"),
                ignored -> RuleHelp.openPage("manual.mchjong.entry.riichi_points.chart"))
                .bounds(btnX + btnW + 6, footerY, btnW, FOOTER_H).build());
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, MahjongUi.BACKDROP);
        MahjongUi.panel(g, panelX, panelY, panelW, panelH);

        int innerX = panelX + MahjongUi.INSET;
        int innerW = panelW - 2 * MahjongUi.INSET;
        int headerY = panelY + MahjongUi.INSET;
        Component toggleLabel = Component.translatable("chart.mchjong.kiriage_toggle");
        int toggleW = Math.min(innerW / 2, MahjongButton.checkWidth(font, toggleLabel));
        MahjongUi.text(g, font, title, innerX, headerY + (HEADER_H - 8) / 2,
            innerW - toggleW - 8, MahjongUi.ACCENT, false, true);

        MahjongUi.receipt(g, sheetX, sheetY, sheetW, sheetH);
        hitBoxes.clear();
        if (wide) {
            renderWideSheet(g);
        } else {
            renderCompactSheet(g);
        }

        super.extractRenderState(g, mouseX, mouseY, partialTick);

        for (CellBox box : hitBoxes) {
            if (box.contains(mouseX, mouseY)) {
                g.setComponentTooltipForNextFrame(font, box.tooltip, mouseX, mouseY);
                break;
            }
        }
    }

    private void renderWideSheet(GuiGraphicsExtractor g) {
        int pad = 5;
        int gap = 6;
        int x = sheetX + pad;
        int y = sheetY + pad;
        int w = sheetW - 2 * pad;
        int h = sheetH - 2 * pad;

        int legendH = 10;
        int limitsH = Math.clamp(h / 5, 32, 42);
        int tablesH = h - limitsH - legendH - 6;
        int tableW = (w - gap) / 2;

        renderHanTable(g, x, y, tableW, tablesH, false);
        renderHanTable(g, x + tableW + gap, y, w - tableW - gap, tablesH, true);
        renderLimitStrip(g, x, y + tablesH + 3, w, limitsH);

        Component legend = Component.translatable(kiriageMangan ? "chart.mchjong.legend_kiriage" : "chart.mchjong.footnote");
        drawScaledCentered(g, legend, x + w / 2f, y + h - legendH / 2f, w - 4, legendH - 1, INK_MUTED);
    }

    private void renderCompactSheet(GuiGraphicsExtractor g) {
        int pad = 4;
        int x = sheetX + pad;
        int y = sheetY + pad;
        int w = sheetW - 2 * pad;
        int h = sheetH - 2 * pad;
        int legendH = 10;

        if (compactTab == 2) {
            renderStackedLimits(g, x, y, w, h - legendH - 2);
        } else {
            renderHanTable(g, x, y, w, h - legendH - 2, compactTab == 1);
        }
        Component legend = Component.translatable(kiriageMangan ? "chart.mchjong.legend_kiriage" : "chart.mchjong.footnote");
        drawScaledCentered(g, legend, x + w / 2f, y + h - legendH / 2f, w - 4, legendH - 1, INK_MUTED);
    }

    private void renderHanTable(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean dealer) {
        List<Integer> fuRows = RiichiScoringTable.FU_ROWS;
        int secH = Math.clamp(h / 12, 11, 14);
        int colH = Math.clamp(h / 14, 9, 12);
        int bodyY = y + secH + colH;
        int bodyH = h - secH - colH;
        float rowH = bodyH / (float) fuRows.size();
        int fuW = Math.clamp(w / 9, 20, 32);
        float hanW = (w - fuW) / 4f;

        g.fill(x, y, x + w, y + secH, dealer ? DEALER_BG : NONDEALER_BG);
        g.fill(x, y + secH, x + w, bodyY, SUBHEAD_BG);
        drawScaledCentered(g, Component.translatable(dealer ? "chart.mchjong.dealer" : "chart.mchjong.nondealer"),
            x + w / 2f, y + secH / 2f, w - 6, secH - 2, INK_HEADER);
        drawScaledCentered(g, Component.translatable("chart.mchjong.fu"),
            x + fuW / 2f, y + secH + colH / 2f, fuW - 3, colH - 2, INK);
        for (int c = 0; c < 4; c++) {
            float cx = x + fuW + (c + 0.5f) * hanW;
            drawScaledCentered(g, Component.translatable("chart.mchjong.han", c + 1),
                cx, y + secH + colH / 2f, hanW - 4, colH - 2, INK);
        }

        for (int r = 0; r < fuRows.size(); r++) {
            int fu = fuRows.get(r);
            int ry0 = Math.round(bodyY + r * rowH);
            int ry1 = Math.round(bodyY + (r + 1) * rowH);
            int rh = ry1 - ry0;
            if (r % 2 == 1) {
                g.fill(x, ry0, x + w, ry1, ALT_ROW_BG);
            }
            drawScaledCentered(g, Component.literal(Integer.toString(fu)),
                x + fuW / 2f, ry0 + rh / 2f, fuW - 3, Math.min(8f, rh - 2f), INK);

            for (int c = 0; c < 4; c++) {
                int cx0 = Math.round(x + fuW + c * hanW);
                int cx1 = Math.round(x + fuW + (c + 1) * hanW);
                int cw = cx1 - cx0;
                var cell = RiichiScoringTable.cell(c + 1, fu, kiriageMangan);
                if (cell.mangan()) {
                    g.fill(cx0, ry0, cx1, ry1, cell.kiriageCandidate() && kiriageMangan ? KIRIAGE_BG : MANGAN_BG);
                } else if (cell.kiriageCandidate()) {
                    g.fill(cx0, ry0, cx1, ry1, KIRIAGE_BG);
                }

                float centerX = cx0 + cw / 2f;
                boolean stacked = rh >= 13;
                if (cell.mangan()) {
                    String ron = Integer.toString(dealer ? cell.dealerRon() : cell.childRon());
                    String tsumo = dealer
                        ? Component.translatable("chart.mchjong.dealer_tsumo", cell.dealerTsumoEach()).getString()
                        : cell.childTsumoChild() + "/" + cell.childTsumoDealer();
                    if (stacked) {
                        drawScaledCentered(g, Component.translatable("chart.mchjong.mangan"),
                            centerX, ry0 + rh * 0.32f, cw - 3, rh * 0.44f, INK_RED);
                        drawScaledCentered(g, Component.literal(ron + " (" + tsumo + ")"),
                            centerX, ry0 + rh * 0.72f, cw - 3, rh * 0.36f, INK_MUTED);
                    } else {
                        drawScaledCentered(g, Component.translatable("chart.mchjong.mangan"),
                            centerX, ry0 + rh / 2f, cw - 3, rh - 2f, INK_RED);
                    }
                } else if (!cell.ronAllowed() && !cell.tsumoAllowed()) {
                    drawScaledCentered(g, Component.literal("-"),
                        centerX, ry0 + rh / 2f, cw - 3, Math.min(8f, rh - 2f), INK_FAINT);
                } else {
                    String ron = cell.ronAllowed()
                        ? (dealer ? cell.dealerRon() : cell.childRon()) + (cell.kiriageCandidate() ? "*" : "")
                        : "-";
                    String tsumo = cell.tsumoAllowed()
                        ? (dealer
                            ? Component.translatable("chart.mchjong.dealer_tsumo", cell.dealerTsumoEach()).getString()
                            : cell.childTsumoChild() + "/" + cell.childTsumoDealer())
                        : "-";
                    if (stacked) {
                        drawScaledCentered(g, Component.literal(ron),
                            centerX, ry0 + rh * 0.33f, cw - 3, rh * 0.45f,
                            cell.ronAllowed() ? (cell.kiriageCandidate() ? INK_RED : INK) : INK_FAINT);
                        drawScaledCentered(g, Component.literal(tsumo),
                            centerX, ry0 + rh * 0.73f, cw - 3, rh * 0.36f,
                            cell.tsumoAllowed() ? INK_MUTED : INK_FAINT);
                    } else {
                        String inline = ron + " / " + tsumo;
                        drawScaledCentered(g, Component.literal(inline),
                            centerX, ry0 + rh / 2f, cw - 3, Math.min(8f, rh - 2f),
                            cell.kiriageCandidate() ? INK_RED : INK);
                    }
                }
                hitBoxes.add(new CellBox(cx0, ry0, cw, rh, buildTooltip(cell, dealer)));
            }
            if (r > 0) g.fill(x, ry0, x + w, ry0 + 1, GRID_COLOR);
        }

        g.fill(x, y + secH, x + w, y + secH + 1, BORDER_COLOR);
        g.fill(x, bodyY, x + w, bodyY + 1, BORDER_COLOR);
        for (int c = 0; c < 4; c++) {
            int vx = Math.round(x + fuW + c * hanW);
            g.fill(vx, y + secH, vx + 1, y + h, c == 0 ? BORDER_COLOR : GRID_COLOR);
        }
        g.outline(x, y, w, h, BORDER_COLOR);
    }

    private void renderLimitStrip(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        var limits = RiichiScoringTable.limits();
        int headH = Math.clamp(h / 2, 16, 20);
        int bodyH = h - headH;
        float colW = w / (float) limits.size();

        g.fill(x, y, x + w, y + headH, LIMIT_HEAD_BG);
        for (int i = 0; i < limits.size(); i++) {
            var limit = limits.get(i);
            int cx0 = Math.round(x + i * colW);
            int cx1 = Math.round(x + (i + 1) * colW);
            int cw = cx1 - cx0;
            float centerX = cx0 + cw / 2f;

            drawScaledCentered(g, Component.translatable("chart.mchjong." + limit.id()),
                centerX, y + headH * 0.34f, cw - 4, headH * 0.48f, INK_RED);
            drawScaledCentered(g, Component.translatable(hanRangeKey(limit.id())),
                centerX, y + headH * 0.76f, cw - 4, headH * 0.36f, INK_MUTED);

            String childLine = limit.childRon() + " (" + limit.childTsumoChild() + "/" + limit.childTsumoDealer() + ")";
            String dealerLine = limit.dealerRon() + " (" + Component.translatable("chart.mchjong.dealer_tsumo", limit.dealerTsumoEach()).getString() + ")";
            drawScaledCentered(g, Component.literal(childLine),
                centerX, y + headH + bodyH * 0.32f, cw - 4, bodyH * 0.40f, INK);
            drawScaledCentered(g, Component.literal(dealerLine),
                centerX, y + headH + bodyH * 0.74f, cw - 4, bodyH * 0.40f, INK_RED);

            if (i > 0) g.fill(cx0, y, cx0 + 1, y + h, GRID_COLOR);
            hitBoxes.add(new CellBox(cx0, y, cw, h, buildLimitTooltip(limit)));
        }
        g.fill(x, y + headH, x + w, y + headH + 1, BORDER_COLOR);
        g.outline(x, y, w, h, BORDER_COLOR);
    }

    private void renderStackedLimits(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        var limits = RiichiScoringTable.limits();
        int headH = Math.clamp(h / 7, 14, 18);
        float rowH = (h - headH) / (float) limits.size();
        int c1 = Math.round(w * 0.27f);
        int c2 = Math.round(w * 0.43f);
        int c3 = Math.round(w * 0.72f);

        g.fill(x, y, x + w, y + headH, NONDEALER_BG);
        drawScaledCentered(g, Component.translatable("chart.mchjong.limits"),
            x + c1 / 2f, y + headH / 2f, c1 - 4, headH - 3, INK_HEADER);
        drawScaledCentered(g, Component.translatable("chart.mchjong.han_range"),
            x + (c1 + c2) / 2f, y + headH / 2f, c2 - c1 - 4, headH - 3, INK_HEADER);
        drawScaledCentered(g, Component.translatable("chart.mchjong.nondealer"),
            x + (c2 + c3) / 2f, y + headH / 2f, c3 - c2 - 4, headH - 3, MahjongUi.ACCENT);
        drawScaledCentered(g, Component.translatable("chart.mchjong.dealer"),
            x + (c3 + w) / 2f, y + headH / 2f, w - c3 - 4, headH - 3, MahjongUi.ACCENT);

        for (int r = 0; r < limits.size(); r++) {
            var limit = limits.get(r);
            int ry0 = Math.round(y + headH + r * rowH);
            int ry1 = Math.round(y + headH + (r + 1) * rowH);
            int rh = ry1 - ry0;
            if (r % 2 == 1) g.fill(x, ry0, x + w, ry1, ALT_ROW_BG);
            if (r > 0) g.fill(x, ry0, x + w, ry0 + 1, GRID_COLOR);

            drawScaledCentered(g, Component.translatable("chart.mchjong." + limit.id()),
                x + c1 / 2f, ry0 + rh / 2f, c1 - 6, Math.min(9f, rh - 4f), INK_RED);
            drawScaledCentered(g, Component.translatable(hanRangeKey(limit.id())),
                x + (c1 + c2) / 2f, ry0 + rh / 2f, c2 - c1 - 4, Math.min(8f, rh - 4f), INK_MUTED);
            String child = limit.childRon() + " (" + limit.childTsumoChild() + "/" + limit.childTsumoDealer() + ")";
            String dealer = limit.dealerRon() + " (" + Component.translatable("chart.mchjong.dealer_tsumo", limit.dealerTsumoEach()).getString() + ")";
            drawScaledCentered(g, Component.literal(child),
                x + (c2 + c3) / 2f, ry0 + rh / 2f, c3 - c2 - 4, Math.min(8f, rh - 4f), INK);
            drawScaledCentered(g, Component.literal(dealer),
                x + (c3 + w) / 2f, ry0 + rh / 2f, w - c3 - 4, Math.min(8f, rh - 4f), INK_RED);

            hitBoxes.add(new CellBox(x, ry0, w, rh, buildLimitTooltip(limit)));
        }
        for (int vx : new int[]{x + c1, x + c2, x + c3}) {
            g.fill(vx, y, vx + 1, y + h, GRID_COLOR);
        }
        g.outline(x, y, w, h, BORDER_COLOR);
    }

    private List<Component> buildTooltip(RiichiScoringTable.Cell cell, boolean dealer) {
        var lines = new ArrayList<Component>();
        Component role = Component.translatable(dealer ? "chart.mchjong.dealer" : "chart.mchjong.nondealer");
        lines.add(Component.translatable("chart.mchjong.tooltip.header", role, cell.han(), cell.fu())
            .withStyle(ChatFormatting.GOLD));
        if (!cell.ronAllowed() && !cell.tsumoAllowed()) {
            lines.add(Component.translatable("chart.mchjong.tooltip.impossible").withStyle(ChatFormatting.GRAY));
            return lines;
        }
        if (cell.mangan()) {
            lines.add(Component.translatable("chart.mchjong.tooltip.mangan_note").withStyle(ChatFormatting.RED));
        }
        if (cell.ronAllowed()) {
            lines.add(Component.translatable("chart.mchjong.tooltip.ron", dealer ? cell.dealerRon() : cell.childRon()));
        } else {
            lines.add(Component.translatable("chart.mchjong.tooltip.ron_impossible").withStyle(ChatFormatting.GRAY));
        }
        if (cell.tsumoAllowed()) {
            if (dealer) {
                lines.add(Component.translatable("chart.mchjong.tooltip.dealer_tsumo", cell.dealerTsumoEach()));
            } else {
                lines.add(Component.translatable("chart.mchjong.tooltip.child_tsumo", cell.childTsumoDealer(), cell.childTsumoChild()));
            }
        } else {
            lines.add(Component.translatable("chart.mchjong.tooltip.tsumo_impossible").withStyle(ChatFormatting.GRAY));
        }
        if (cell.kiriageCandidate()) {
            lines.add(Component.translatable("chart.mchjong.tooltip.kiriage_note").withStyle(ChatFormatting.YELLOW));
        }
        return lines;
    }

    private List<Component> buildLimitTooltip(RiichiScoringTable.Limit limit) {
        return List.of(
            Component.translatable("chart.mchjong." + limit.id()).withStyle(ChatFormatting.GOLD)
                .append(Component.literal(" (").withStyle(ChatFormatting.GRAY))
                .append(Component.translatable(hanRangeKey(limit.id())).withStyle(ChatFormatting.GRAY))
                .append(Component.literal(")").withStyle(ChatFormatting.GRAY)),
            Component.translatable("chart.mchjong.tooltip.limit_nondealer",
                limit.childRon(), limit.childTsumoDealer(), limit.childTsumoChild()),
            Component.translatable("chart.mchjong.tooltip.limit_dealer",
                limit.dealerRon(), limit.dealerTsumoEach())
        );
    }

    private void drawScaledCentered(GuiGraphicsExtractor g, Component text, float cx, float cy,
                                    float maxW, float maxH, int color) {
        int rawW = Math.max(1, font.width(text));
        float scale = Math.min(1f, Math.min(maxH / font.lineHeight, maxW / rawW));
        g.pose().pushMatrix();
        g.pose().translate(cx - rawW * scale / 2f, cy - font.lineHeight * scale / 2f);
        g.pose().scale(scale, scale);
        g.text(font, text, 0, 0, color, false);
        g.pose().popMatrix();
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
}
