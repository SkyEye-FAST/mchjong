package top.skyeyefast.mchjong.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.TimeControl;

/** A quiet, right-aligned move allowance and reserve, with a localized accessible label. */
final class TableTurnClock extends AbstractWidget {
    private TimeControl.Clock clock = new TimeControl.Clock(0, 0, false);
    private float scale = 1;
    private Tooltip currentTooltip;

    TableTurnClock() {
        super(0, 0, 96, 24, Component.empty());
        visible = false;
    }

    Tooltip activeTooltip() { return currentTooltip; }

    void update(TimeControl.Clock clock, int right, int bottom, float scale) {
        this.clock = clock;
        this.scale = scale;
        visible = clock.active();
        // As wide as the figures, so its tooltip does not answer over empty table.
        var font = net.minecraft.client.Minecraft.getInstance().font;
        int reserve = clock.moveTicks() == 0 || clock.reserveTicks() == 0 ? 0 : font.width("+" + clock.reserveSeconds()) + 3;
        setWidth(Math.round((font.width(Integer.toString(clock.moveTicks() == 0 ? clock.reserveSeconds() : clock.moveSeconds())) * 2 + reserve + 6) * scale));
        setHeight(Math.round(24 * scale));
        setX(right - getWidth());
        setY(bottom - getHeight());
        Component label = Component.translatable("ui.mchjong.clock", clock.moveSeconds(), clock.reserveSeconds());
        if (!label.equals(getMessage())) {
            setMessage(label);
            setTooltip(currentTooltip = Tooltip.create(label));
        }
    }

    void updateImmersive(TimeControl.Clock clock, int actionsLeft, int actionTop, int bottom, float scale, int leftClearance) {
        int gap = Math.round(4 * scale);
        update(clock, actionsLeft - gap, bottom, scale);
        if (getX() < leftClearance + gap) {
            // Above the strip, keep the clock between the center panel and the right-hand tile rail.
            int innerX = TableCanvas.WIDTH * 2 / 3 - getWidth() / 2;
            setX(Math.min(TableCanvas.WIDTH - gap - getWidth(), Math.max(innerX, Math.max(leftClearance + gap, actionsLeft))));
            setY(actionTop - getHeight() - gap);
        }
    }

    @Override protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        var font = Minecraft.getInstance().font;
        boolean usingReserve = clock.moveTicks() == 0;
        String move = Integer.toString(usingReserve ? clock.reserveSeconds() : clock.moveSeconds());
        String reserve = usingReserve || clock.reserveTicks() == 0 ? "" : "+" + clock.reserveSeconds();
        boolean urgent = clock.moveTicks() + clock.reserveTicks() <= 100;
        graphics.pose().pushMatrix();
        graphics.pose().translate(getX(), getY());
        graphics.pose().scale(scale, scale);
        int reserveX = Math.round(getWidth() / scale) - 5 - font.width(reserve);
        graphics.text(font, reserve, reserveX, 12, urgent ? MahjongUi.NEGATIVE : MahjongUi.ACCENT, true);
        MahjongUi.big(graphics, font, Component.literal(move), reserveX - (reserve.isEmpty() ? 0 : 3), 4,
            urgent ? MahjongUi.NEGATIVE : usingReserve ? MahjongUi.ACCENT : MahjongUi.TEXT, 2, 1);
        graphics.pose().popMatrix();
    }

    @Override protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
