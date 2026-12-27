package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import top.skyeyefast.mchjong.item.MahjongTableMenu;
import top.skyeyefast.mchjong.world.TableEquipment;

/** Equipment summary around the native table equipment slots, with the switches of automatic tables. */
public final class MahjongTableScreen extends AbstractContainerScreen<MahjongTableMenu> {
    private static final int PANEL_WIDTH = 300;
    private static final int CONTENT_WIDTH = PANEL_WIDTH - 2 * MahjongUi.INSET;
    private static final int AUTOMATIC_HEIGHT = 220;
    private static final int ORDINARY_HEIGHT = 193;
    private static final int TOGGLE_Y = 188;
    private static final int TOGGLE_WIDTH = 140;
    private static final Component PHYSICAL_PAYMENTS_LABEL = Component.translatable("storage.mchjong.physical_payments");
    private static final Tooltip PHYSICAL_PAYMENTS_TOOLTIP =
        Tooltip.create(Component.translatable("storage.mchjong.physical_payments.description"));
    private static final Component ALTERNATE_BOXES_LABEL = Component.translatable("storage.mchjong.alternate_boxes");
    private static final Tooltip ALTERNATE_BOXES_TOOLTIP =
        Tooltip.create(Component.translatable("storage.mchjong.alternate_boxes.description"));
    private MahjongButton physicalPayments;
    private MahjongButton alternateBoxes;
    private boolean builtAutomatic;
    private boolean builtManualPayments;
    private boolean builtAlternateBoxes;
    private int panelHeight = ORDINARY_HEIGHT;
    private boolean builtGlassSetRequired;

    public net.minecraft.client.gui.navigation.ScreenRectangle browserBounds() {
        return new net.minecraft.client.gui.navigation.ScreenRectangle(leftPos, topPos, imageWidth, panelHeight);
    }
    public MahjongTableScreen(MahjongTableMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, PANEL_WIDTH, ORDINARY_HEIGHT);
    }

    private static Component toggleMessage(Component label, boolean on) {
        return Component.translatable("settings.mchjong.toggle", label,
            Component.translatable(on ? "options.on" : "options.off"));
    }

    @Override protected void init() {
        builtAutomatic = menu.isAutomatic();
        builtManualPayments = menu.manualPayments();
        builtAlternateBoxes = menu.alternateBoxes();
        builtGlassSetRequired = menu.requiresGlassSet();
        panelHeight = builtAutomatic ? AUTOMATIC_HEIGHT : ORDINARY_HEIGHT;
        super.init();
        topPos = (height - panelHeight) / 2;
        physicalPayments = null;
        alternateBoxes = null;
        if (builtAutomatic) {
            physicalPayments = addToggle(7, PHYSICAL_PAYMENTS_LABEL, PHYSICAL_PAYMENTS_TOOLTIP,
                MahjongTableMenu.PHYSICAL_PAYMENTS_BUTTON, builtManualPayments);
            if (!builtGlassSetRequired) {
                alternateBoxes = addToggle(153, ALTERNATE_BOXES_LABEL, ALTERNATE_BOXES_TOOLTIP,
                    MahjongTableMenu.ALTERNATE_BOXES_BUTTON, builtAlternateBoxes);
            }
        }
    }

    private MahjongButton addToggle(int offsetX, Component label, Tooltip tooltip, int buttonId, boolean state) {
        return addRenderableWidget(MahjongButton.create(toggleMessage(label, state), ignored -> {
            if (minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, buttonId);
            }
        }).bounds(leftPos + offsetX, topPos + TOGGLE_Y, TOGGLE_WIDTH, 20)
            .tooltip(tooltip)
            .build().option(label, Component.empty()).checked(state));
    }

    @Override protected boolean hasClickedOutside(double mouseX, double mouseY, int guiLeft, int guiTop) {
        return mouseX < guiLeft || mouseY < guiTop || mouseX >= guiLeft + imageWidth || mouseY >= guiTop + panelHeight;
    }

    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        extractPanel(graphics, partialTick, mouseX, mouseY);
    }

    private void extractPanel(GuiGraphicsExtractor graphics, float partialTick, int mouseX, int mouseY) {
        MahjongUi.panel(graphics, leftPos, topPos, imageWidth, panelHeight);
        boolean hasMagazine = menu.hasMagazine();
        for (var slot : menu.slots) {
            if (!slot.isActive()) continue;
            if (isLockedExtraBox(slot.index, hasMagazine)) {
                MahjongUi.groove(graphics, leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18, 0.45f);
            } else {
                MahjongUi.slot(graphics, leftPos + slot.x, topPos + slot.y, false);
            }
        }
    }

    private boolean isLockedExtraBox(int slotIndex, boolean hasMagazine) {
        return menu.isAutomatic() && !hasMagazine
            && slotIndex >= MahjongTableMenu.AUTO_BOX_START + TableEquipment.BASE_BOX_SLOTS
            && slotIndex < MahjongTableMenu.AUTO_BOX_START + TableEquipment.BOX_SLOTS;
    }

    @Override protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        MahjongUi.text(graphics, font, title, MahjongUi.INSET, MahjongUi.INSET, CONTENT_WIDTH, MahjongUi.TEXT, true);
        int active = menu.activeBox();
        int glass = menu.glassBox();
        if (menu.isAutomatic()) {
            boolean hasMagazine = menu.hasMagazine();
            for (int box = 0; box < TableEquipment.BOX_SLOTS; box++) {
                var target = menu.slots.get(MahjongTableMenu.AUTO_BOX_START + box);
                int labelX = 8 + box * 48, width = 48;
                MahjongUi.text(graphics, font, Component.translatable("storage.mchjong.box", box + 1),
                    labelX, 23, width, MahjongUi.MUTED, true);
                if (box < TableEquipment.BASE_BOX_SLOTS || hasMagazine) {
                    renderBoxStatus(graphics, active == box || glass == box, target.hasItem(), labelX, width);
                }
            }
            var magazine = menu.slots.get(MahjongTableMenu.MAGAZINE_SLOT);
            MahjongUi.text(graphics, font, Component.translatable("item.mchjong.box_magazine"),
                200, 23, 92, MahjongUi.MUTED, true);
            boolean installed = magazine.hasItem();
            MahjongUi.text(graphics, font, Component.translatable(installed ? "storage.mchjong.installed" : "storage.mchjong.empty"),
                200, 57, 92, installed ? MahjongUi.POSITIVE : MahjongUi.MUTED, true);
        } else {
            for (int box = 0; box < TableEquipment.BASE_BOX_SLOTS; box++) {
                var target = menu.slots.get(MahjongTableMenu.ORDINARY_BOX_START + box);
                int width = 48, labelX = target.x + 8 - width / 2;
                MahjongUi.text(graphics, font, Component.translatable("storage.mchjong.box", box + 1),
                    labelX, 23, width, MahjongUi.MUTED, true);
                renderBoxStatus(graphics, active == box || glass == box, target.hasItem(), labelX, width);
            }
            // The tile bag of a glass set takes the place of the center display.
            renderDevice(graphics, MahjongTableMenu.SCORER_SLOT, "item.mchjong.electronic_scorer", !menu.requiresGlassSet());
            renderDevice(graphics, MahjongTableMenu.BAG_SLOT, "item.mchjong.tile_bag", menu.requiresGlassSet());
        }
        boolean bagMissing = !menu.isAutomatic() && menu.requiresGlassSet()
            && !menu.slots.get(MahjongTableMenu.BAG_SLOT).hasItem();
        String status = !menu.hasCloth() ? "storage.mchjong.no_cloth" : active < 0 ? "storage.mchjong.no_set"
            : bagMissing ? "storage.mchjong.no_tile_bag" : "storage.mchjong.ready";
        MahjongUi.text(graphics, font, Component.translatable(status), 12, 79, CONTENT_WIDTH,
            menu.hasCloth() && active >= 0 && !bagMissing ? MahjongUi.POSITIVE : MahjongUi.ACCENT, true);
        MahjongUi.text(graphics, font, playerInventoryTitle, 69, 94, 162, MahjongUi.MUTED, false);
    }

    private void renderDevice(GuiGraphicsExtractor graphics, int slotIndex, String nameKey, boolean used) {
        var slot = menu.slots.get(slotIndex);
        int width = 92, labelX = slot.x + 8 - width / 2;
        MahjongUi.text(graphics, font, Component.translatable(nameKey), labelX, 23, width, MahjongUi.MUTED, true);
        String key = !slot.hasItem() ? "storage.mchjong.empty" : used ? "storage.mchjong.active" : "storage.mchjong.installed";
        MahjongUi.text(graphics, font, Component.translatable(key), labelX, 57, width,
            slot.hasItem() ? MahjongUi.POSITIVE : MahjongUi.MUTED, true);
    }

    private void renderBoxStatus(GuiGraphicsExtractor graphics, boolean working, boolean hasItem, int labelX, int width) {
        String key = working ? "storage.mchjong.active" : hasItem ? "storage.mchjong.stored" : "storage.mchjong.empty";
        MahjongUi.text(graphics, font, Component.translatable(key), labelX, 57, width,
            working ? MahjongUi.POSITIVE : MahjongUi.MUTED, true);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // The table type and rules arrive in data slots after the screen opens.
        if (menu.isAutomatic() != builtAutomatic || menu.requiresGlassSet() != builtGlassSetRequired) rebuildWidgets();
        else if (builtAutomatic) {
            if (physicalPayments != null && menu.manualPayments() != builtManualPayments) {
                builtManualPayments = menu.manualPayments();
                physicalPayments.checked(builtManualPayments);
                physicalPayments.setMessage(toggleMessage(PHYSICAL_PAYMENTS_LABEL, builtManualPayments));
            }
            if (alternateBoxes != null && menu.alternateBoxes() != builtAlternateBoxes) {
                builtAlternateBoxes = menu.alternateBoxes();
                alternateBoxes.checked(builtAlternateBoxes);
                alternateBoxes.setMessage(toggleMessage(ALTERNATE_BOXES_LABEL, builtAlternateBoxes));
            }
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        if (hoveredSlot != null && isLockedExtraBox(hoveredSlot.index, menu.hasMagazine())) {
            var lines = new java.util.ArrayList<Component>();
            if (hoveredSlot.hasItem()) lines.addAll(getTooltipFromItem(minecraft, hoveredSlot.getItem()));
            lines.add(Component.translatable("storage.mchjong.box_requires_magazine"));
            graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
        } else if (hoveredSlot != null && menu.isAutomatic() && hoveredSlot.index == MahjongTableMenu.MAGAZINE_SLOT
            && hoveredSlot.hasItem() && menu.extraBoxesOccupied()) {
            var lines = new java.util.ArrayList<>(getTooltipFromItem(minecraft, hoveredSlot.getItem()));
            lines.add(Component.translatable("storage.mchjong.magazine_in_use"));
            graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
        }
    }
}
