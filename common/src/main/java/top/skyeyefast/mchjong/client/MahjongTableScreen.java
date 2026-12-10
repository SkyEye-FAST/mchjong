package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import top.skyeyefast.mchjong.item.MahjongTableMenu;

/** Equipment summary around the native table equipment slots, with the Physical Payments switch of automatic tables. */
public final class MahjongTableScreen extends AbstractContainerScreen<MahjongTableMenu> {
    private static final int AUTOMATIC_HEIGHT = 220;
    private static final int ORDINARY_HEIGHT = 193;
    private static final int TOGGLE_Y = 188;
    private static final Component PHYSICAL_PAYMENTS_LABEL = Component.translatable("storage.mchjong.physical_payments");
    private static final net.minecraft.client.gui.components.Tooltip PHYSICAL_PAYMENTS_TOOLTIP =
        net.minecraft.client.gui.components.Tooltip.create(Component.translatable("storage.mchjong.physical_payments.description"));
    private MahjongButton physicalPayments;
    private boolean builtAutomatic;
    private boolean builtManualPayments;

    public net.minecraft.client.gui.navigation.ScreenRectangle browserBounds() {
        return new net.minecraft.client.gui.navigation.ScreenRectangle(leftPos, topPos, imageWidth, imageHeight);
    }
    public MahjongTableScreen(MahjongTableMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 230;
    }

    private static Component toggleMessage(boolean on) {
        return Component.translatable("settings.mchjong.toggle", PHYSICAL_PAYMENTS_LABEL,
            Component.translatable(on ? "options.on" : "options.off"));
    }

    @Override protected void init() {
        builtAutomatic = menu.isAutomatic();
        builtManualPayments = menu.manualPayments();
        imageHeight = builtAutomatic ? AUTOMATIC_HEIGHT : ORDINARY_HEIGHT;
        super.init();
        physicalPayments = null;
        if (builtAutomatic) {
            physicalPayments = addRenderableWidget(MahjongButton.create(toggleMessage(builtManualPayments), ignored -> {
                if (minecraft != null && minecraft.gameMode != null) {
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId, MahjongTableMenu.PHYSICAL_PAYMENTS_BUTTON);
                }
            }).bounds(leftPos + 34, topPos + TOGGLE_Y, 162, 20)
                .tooltip(PHYSICAL_PAYMENTS_TOOLTIP)
                .build().option(PHYSICAL_PAYMENTS_LABEL, Component.empty()).checked(builtManualPayments));
        }
    }

    @Override public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        renderBg(graphics, partialTick, mouseX, mouseY);
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        MahjongUi.panel(graphics, leftPos, topPos, imageWidth, imageHeight);
        for (var slot : menu.slots) if (slot.isActive()) MahjongUi.slot(graphics, leftPos + slot.x, topPos + slot.y, false);
        if (menu.isAutomatic()) {
            // An automatic table's scorer is part of the machine, so its column shows the item without a usable slot.
            var scorer = menu.slots.get(MahjongTableMenu.SCORER_SLOT);
            MahjongUi.slot(graphics, leftPos + scorer.x, topPos + scorer.y, false);
            graphics.renderItem(new net.minecraft.world.item.ItemStack(top.skyeyefast.mchjong.world.MahjongContent.ELECTRONIC_SCORER),
                leftPos + scorer.x, topPos + scorer.y);
        }
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        MahjongUi.text(graphics, font, title, MahjongUi.INSET, MahjongUi.INSET, 206, MahjongUi.TEXT, true);
        int active = menu.activeBox();
        for (int slot = 0; slot < MahjongTableMenu.TABLE_SLOTS; slot++) {
            boolean scorer = slot == MahjongTableMenu.SCORER_SLOT;
            var target = menu.slots.get(slot);
            int width = scorer ? 92 : 52, labelX = target.x + 8 - width / 2;
            MahjongUi.text(graphics, font, scorer ? Component.translatable("item.mchjong.electronic_scorer")
                : Component.translatable("storage.mchjong.box", slot + 1), labelX, 23, width, MahjongUi.MUTED, true);
            boolean working = scorer ? menu.isAutomatic() || target.hasItem() : active == slot;
            String key = scorer && menu.isAutomatic() ? "storage.mchjong.built_in"
                : working ? "storage.mchjong.active" : target.hasItem() ? "storage.mchjong.stored" : "storage.mchjong.empty";
            MahjongUi.text(graphics, font, Component.translatable(key), labelX, 57, width,
                working ? MahjongUi.POSITIVE : MahjongUi.MUTED, true);
        }
        String status = !menu.hasCloth() ? "storage.mchjong.no_cloth" : active < 0 ? "storage.mchjong.no_set" : "storage.mchjong.ready";
        MahjongUi.text(graphics, font, Component.translatable(status), 12, 79, 206,
            menu.hasCloth() && active >= 0 ? MahjongUi.POSITIVE : MahjongUi.ACCENT, true);
        MahjongUi.text(graphics, font, playerInventoryTitle, 34, 94, 162, MahjongUi.MUTED, false);
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // The table type arrives in a data slot after the screen opens; rebuild before drawing the wrong layout.
        if (menu.isAutomatic() != builtAutomatic) rebuildWidgets();
        else if (physicalPayments != null && menu.manualPayments() != builtManualPayments) {
            builtManualPayments = menu.manualPayments();
            physicalPayments.checked(builtManualPayments);
            physicalPayments.setMessage(toggleMessage(builtManualPayments));
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
