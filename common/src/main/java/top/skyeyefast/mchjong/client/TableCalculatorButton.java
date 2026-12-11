package top.skyeyefast.mchjong.client;

import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.world.MahjongContent;

/**
 * Opens the calculator on the player's current hand from the table. It stands at the right end of the wait display's
 * row while the room allows convenience hints and the player carries a calculator.
 */
final class TableCalculatorButton extends MahjongButton {
    private static final ItemStack ICON = new ItemStack(MahjongContent.CALCULATOR);
    private final Consumer<CalculatorInput> open;
    private float scale = 1;
    private Object source;
    private CalculatorInput hand;
    private boolean allowEmpty;

    TableCalculatorButton(Consumer<CalculatorInput> open) {
        super(0, 0, 20, 20, Component.translatable("item.mchjong.mahjong_calculator"), ignored -> {});
        this.open = open;
        visible = active = false;
    }

    @Override public void onPress(InputWithModifiers input) { if (hand != null || allowEmpty) open.accept(hand); }

    /**
     * Shows the button with its right edge at {@code right} and its bottom at {@code bottom}, or hides it. The hand is
     * imported from {@code view} once per view instance; a view without an importable hand hides the button.
     */
    <V> void update(TableRoomView room, V view, Function<V, CalculatorInput> importer, int right, int bottom, float scale) {
        update(room, view, importer, true, false, right, bottom, scale);
    }

    <V> void update(TableRoomView room, V view, Function<V, CalculatorInput> importer,
                    boolean requireHints, boolean allowEmpty, int right, int bottom, float scale) {
        this.allowEmpty = allowEmpty;
        var player = Minecraft.getInstance().player;
        if (view != source) {
            source = view;
            hand = view == null ? null : importer.apply(view);
        }
        visible = active = (hand != null || allowEmpty && view != null) && room != null && room.viewerSeat() >= 0
            && (!requireHints || room.convenienceHints()) && room.exitVote() == null
            && player != null && player.getInventory().hasAnyOf(Set.of(MahjongContent.CALCULATOR));
        if (!visible) setFocused(false);
        this.scale = scale;
        setWidth(Math.round(20 * scale));
        setHeight(Math.round(20 * scale));
        setX(right - getWidth());
        setY(bottom - getHeight());
    }

    void hide() { visible = active = false; setFocused(false); }

    @Override protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        renderSurface(graphics);
        graphics.pose().pushMatrix();
        graphics.pose().translate(getX() + (width - 16 * scale) / 2f, getY() + (height - 16 * scale) / 2f);
        graphics.pose().scale(scale, scale);
        graphics.item(ICON, 0, 0);
        graphics.pose().popMatrix();
    }
}
