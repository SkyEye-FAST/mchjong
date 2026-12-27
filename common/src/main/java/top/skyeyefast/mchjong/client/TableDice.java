package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.RiichiAction;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.world.MahjongContent;
import top.skyeyefast.mchjong.world.TableGeometry;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** The same public roll drives the physical dice, native pickup target and face tooltip. */
final class TableDice extends MahjongButton {
    // A console corner between two seat panels fits one smaller die.
    private static final double CORNER = .2;
    private int first, second, third;

    TableDice(Runnable pickup) {
        super(0, 0, 40, 20, Component.translatable("action.mchjong.pick_up_dice"), ignored -> pickup.run());
        visible = active = false;
        setTooltip(null);
    }

    static boolean onTable(RiichiView view) {
        return view != null && !view.rules().holeWall() && onTable(view.handling(), view.phase().name(), view.rules().players());
    }

    private static boolean onTable(top.skyeyefast.mchjong.engine.ManualHandlingView handling, String phase, int players) {
        return handling != null && !handling.diceHeld() && !phase.equals("SHUFFLE") && !phase.equals("MATCH_END")
            && (!phase.equals("BUILD_WALL") || handling.builtWalls() == (1 << players) - 1);
    }

    void update(RiichiView view, boolean console, Function<Vec3, SeatedTableProjection.Point> project,
                boolean seated, boolean pending) {
        update(view.handling(), onTable(view), view.actions().stream().anyMatch(action -> action.type() == RiichiAction.Type.PICK_UP_DICE),
            area(positions(2, console, view.dealer()), console, project), seated, pending);
    }

    void update(ChineseTableModel model, boolean console, Function<Vec3, SeatedTableProjection.Point> project,
                boolean seated, boolean pending) {
        var handling = model.handling();
        update(handling.state(), onTable(handling.state(), handling.phase(), model.board().players()),
            handling.actions().contains("PICK_UP_DICE"),
            area(positions(handling.diceCount(), console, model.board().dealer()), console, project), seated, pending);
    }

    static boolean onTable(top.skyeyefast.mchjong.engine.FreePlayView view) {
        if (view == null) return false;
        int allSides = (1 << view.seatCount()) - 1;
        return view.builtSides() == allSides && !view.diceHeld();
    }

    void update(top.skyeyefast.mchjong.engine.FreePlayView view, boolean console,
                Function<Vec3, SeatedTableProjection.Point> project, boolean seated, boolean pending) {
        boolean visibleOnTable = onTable(view);
        boolean pickup = visibleOnTable && view.viewerSeat() >= 0 && view.dealWaitTicks() == 0;
        var dice = view == null ? List.<Integer>of() : view.dice();
        int d1 = dice.size() > 0 ? dice.get(0) : 0;
        int d2 = dice.size() > 1 ? dice.get(1) : 0;
        int d3 = dice.size() > 2 ? dice.get(2) : 0;
        int count = view == null ? 2 : view.diceCount();
        int dealer = view == null ? 0 : view.markers().dealer();
        update(d1, d2, d3, visibleOnTable, pickup, area(positions(count, console, dealer), console, project), seated, pending);
    }

    private void update(top.skyeyefast.mchjong.engine.ManualHandlingView handling, boolean onTable, boolean pickup,
                        net.minecraft.client.gui.navigation.ScreenRectangle area, boolean seated, boolean pending) {
        update(handling == null ? 0 : handling.diceOne(), handling == null ? 0 : handling.diceTwo(),
            handling == null ? 0 : handling.diceThree(), onTable, pickup, area, seated, pending);
    }

    private void update(int d1, int d2, int d3, boolean onTable, boolean pickup,
                        net.minecraft.client.gui.navigation.ScreenRectangle area, boolean seated, boolean pending) {
        visible = seated && onTable;
        active = visible && !pending && pickup;
        first = d1;
        second = d2;
        third = d3;
        setRectangle(area.width(), area.height(), area.left(), area.top());
        setMessage(first == 0 ? Component.translatable("action.mchjong.pick_up_dice") : third == 0
            ? Component.translatable("ui.mchjong.dice_result", first, second, first + second)
            : Component.translatable("ui.mchjong.dice_result_three", first, second, third, first + second + third));
        setTooltip(null);
        if (!visible) setFocused(false);
    }

    @Override protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (active && isHoveredOrFocused()) graphics.outline(getX(), getY(), getWidth(), getHeight(), MahjongUi.ACCENT);
    }

    void renderTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (!visible || !isHoveredOrFocused()) return;
        if (!isHovered()) {
            mouseX = getX() + getWidth() / 2;
            mouseY = Math.max(RiichiHud.SEATED_CONTENT_TOP + 28, Math.min(getBottom(), graphics.guiHeight() / 2));
        }
        var font = Minecraft.getInstance().font;
        if (first == 0) {
            graphics.setTooltipForNextFrame(font, getMessage(), mouseX, mouseY);
            return;
        }
        int[] faces = third == 0 ? new int[]{first, second} : new int[]{first, second, third};
        int total = java.util.Arrays.stream(faces).sum();
        int width = 28 * faces.length + 10 + font.width(Integer.toString(total));
        int x = Math.max(4, Math.min(mouseX + 12, graphics.guiWidth() - width - 4));
        int y = Math.max(4, Math.min(mouseY - 28, graphics.guiHeight() - 28));
        graphics.nextStratum();
        MahjongUi.groove(graphics, x, y, width, 24);
        for (int index = 0; index < faces.length; index++) {
            face(graphics, faces[index], x + 4 + 28 * index, y + 4);
            if (index > 0) graphics.text(font, "+", x + 28 * index - 5, y + 8, MahjongUi.TEXT, false);
        }
        graphics.text(font, "= " + total, x + 28 * faces.length - 5, y + 8, MahjongUi.TEXT, false);
    }

    private static void face(GuiGraphicsExtractor graphics, int face, int x, int y) {
        graphics.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
            MahjongContent.id("textures/item/dice_" + face + ".png"), x, y, 0, 0, 16, 16, 32, 32, 32, 32);
    }

    /**
     * Table-relative centers of the dice. Without a console they lie in the middle of the table; with one they rest
     * in the console corners beside the dealer's panel, and a third die takes the corner after the dealer's right.
     */
    static List<Vec3> positions(int count, boolean console, int dealer) {
        var result = new ArrayList<Vec3>(count);
        for (int index = 0; index < count; index++) {
            if (console) result.add(TableGeometry.orient(index == 0 ? -CORNER : CORNER,
                TableGeometry.FELT_Y + TableIndicator.CONSOLE_HEIGHT + halfSize(true), index == 2 ? -CORNER : CORNER, dealer));
            // Keep every entire cube inside the central 0.3-block square; a third die sits ahead of the pair.
            else result.add(new Vec3(index == 2 ? 0 : index == 0 ? -.065 : .065, TableGeometry.FELT_Y + halfSize(false),
                count == 3 ? index == 2 ? .05 : -.075 : -.06));
        }
        return result;
    }

    private static float scale(boolean console) { return console ? .09f : .12f; }
    private static double halfSize(boolean console) { return .3125 * scale(console); }

    /** The pickup target covers every projected die; it moves off screen when any die cannot be projected. */
    private static net.minecraft.client.gui.navigation.ScreenRectangle area(List<Vec3> dice, boolean console,
                                                                          Function<Vec3, SeatedTableProjection.Point> project) {
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY, top = left, bottom = right;
        for (var die : dice) {
            var point = project.apply(die.add(0, halfSize(console), 0));
            if (point == null) return new net.minecraft.client.gui.navigation.ScreenRectangle(-100, -100, 24, 20);
            double radius = Math.max(12, point.scale() * 1.5 * halfSize(console));
            left = Math.min(left, point.x() - radius);
            right = Math.max(right, point.x() + radius);
            top = Math.min(top, point.y() - 10);
            bottom = Math.max(bottom, point.y() + 10);
        }
        return new net.minecraft.client.gui.navigation.ScreenRectangle((int) left, (int) top,
            (int) Math.ceil(right - left), (int) Math.ceil(bottom - top));
    }

    static void renderWorld(RiichiView view, boolean console, PoseStack pose, SubmitNodeCollector collector, int light) {
        if (!onTable(view)) return;
        renderWorld(view.handling(), positions(2, console, view.dealer()), console, pose, collector, light);
    }

    static void renderWorld(ChineseTableModel model, boolean console, PoseStack pose, SubmitNodeCollector collector, int light) {
        var handling = model.handling();
        if (!onTable(handling.state(), handling.phase(), model.board().players())) return;
        renderWorld(handling.state(), positions(handling.diceCount(), console, model.board().dealer()), console,
            pose, collector, light);
    }

    static void renderWorld(top.skyeyefast.mchjong.engine.FreePlayView view, boolean console,
                            PoseStack pose, SubmitNodeCollector collector, int light) {
        if (!onTable(view)) return;
        var dice = view.dice();
        int[] faces = {dice.size() > 0 ? dice.get(0) : 0, dice.size() > 1 ? dice.get(1) : 0, dice.size() > 2 ? dice.get(2) : 0};
        renderWorld(faces, positions(view.diceCount(), console, view.markers().dealer()), console, pose, collector, light);
    }

    private static void renderWorld(top.skyeyefast.mchjong.engine.ManualHandlingView handling, List<Vec3> dice, boolean console,
                                    PoseStack pose, SubmitNodeCollector collector, int light) {
        renderWorld(new int[]{handling.diceOne(), handling.diceTwo(), handling.diceThree()}, dice, console, pose, collector, light);
    }

    private static void renderWorld(int[] faces, List<Vec3> dice, boolean console,
                                    PoseStack pose, SubmitNodeCollector collector, int light) {
        var client = Minecraft.getInstance();
        for (int index = 0; index < dice.size(); index++) {
            int face = Math.max(1, faces[index]);
            var center = dice.get(index);
            pose.pushPose();
            pose.translate(center.x, center.y, center.z);
            pose.scale(scale(console), scale(console), scale(console));
            pose.mulPose(Axis.YP.rotationDegrees(face * 17 + index * 23));
            if (face == 2 || face == 5 || face == 6)
                pose.mulPose(Axis.XP.rotationDegrees(face == 2 ? 90 : face == 5 ? -90 : 180));
            if (face == 3 || face == 4) pose.mulPose(Axis.ZP.rotationDegrees(face == 3 ? 90 : -90));
            var renderState = new ItemStackRenderState();
            client.getItemModelResolver().updateForTopItem(renderState, new ItemStack(MahjongContent.DICE),
                ItemDisplayContext.NONE, client.level, client.player, index);
            renderState.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, 0);
            pose.popPose();
        }
    }
}
