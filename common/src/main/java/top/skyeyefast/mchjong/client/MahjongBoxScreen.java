package top.skyeyefast.mchjong.client;

import top.skyeyefast.mchjong.text.CountedText;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import top.skyeyefast.mchjong.item.MahjongBoxMenu;
import top.skyeyefast.mchjong.item.MahjongSupplies;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.world.MahjongContent;

/** Dedicated compartments and server-authorized face printing over native inventory synchronization. */
public final class MahjongBoxScreen extends AbstractContainerScreen<MahjongBoxMenu> {
    private boolean openingPreset;
    private MahjongButton fillTiles;
    private MahjongButton dyeBack;
    private MahjongButton presetChoice;
    private MahjongButton backChoice;
    private MahjongButton apply;
    private TileFacePreset selectedFace;
    private net.minecraft.resources.Identifier selectedBack;
    public net.minecraft.client.gui.navigation.ScreenRectangle browserBounds() {
        return new net.minecraft.client.gui.navigation.ScreenRectangle(leftPos, topPos, imageWidth, imageHeight);
    }
    public MahjongBoxScreen(MahjongBoxMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 304, 234);
    }

    @Override protected void init() {
        super.init();
        // Leave room for a recipe browser's bottom controls when the viewport can fit both.
        if (height - imageHeight >= 24 + MahjongUi.PANEL_MARGIN) topPos = Math.min(topPos, height - imageHeight - 24);
        fillTiles = addRenderableWidget(MahjongButton.create(Component.translatable("box.mchjong.fill_tiles"), ignored ->
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, MahjongBoxMenu.FILL_TILES_BUTTON))
            .bounds(leftPos + 196, topPos + 56, 94, 18).build());
        presetChoice = addRenderableWidget(MahjongButton.create(Component.empty(), ignored ->
            openPreset(new MahjongBoxFaceScreen(this)))
            .bounds(leftPos + 196, topPos + 133, 94, 20).build());
        dyeBack = addRenderableWidget(MahjongButton.create(Component.translatable("box.mchjong.dye_back"), ignored ->
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, MahjongBoxMenu.DYE_BACK_BUTTON))
            .bounds(leftPos + 196, topPos + 143, 94, 20).build().primary());
        backChoice = addRenderableWidget(MahjongButton.create(Component.empty(), ignored ->
            openPreset(new MahjongBoxBackScreen(this)))
            .bounds(leftPos + 196, topPos + 167, 94, 20).build());
        apply = addRenderableWidget(MahjongButton.create(Component.translatable("box.mchjong.apply"), ignored ->
            minecraft.getConnection().send(top.skyeyefast.mchjong.network.PayloadPackets.serverbound(
                new top.skyeyefast.mchjong.network.BoxPrintPayload(menu.containerId, facePreset(), backPreset()))))
            .bounds(leftPos + 196, topPos + 197, 94, 20).build().primary());
        updateActions();
    }

    private void openPreset(net.minecraft.client.gui.screens.Screen screen) {
        openingPreset = true;
        try { minecraft.gui.setScreen(screen); }
        finally { openingPreset = false; }
    }

    @Override public void removed() {
        if (!openingPreset) super.removed();
    }

    @Override protected void containerTick() {
        super.containerTick();
        updateActions();
    }

    private void updateActions() {
        fillTiles.active = menu.canFillTiles();
        presetChoice.setMessage(Component.translatable("box.mchjong.preset_choice", TileFacePresets.label(facePreset())));
        presetChoice.setTooltip(TileFacePresets.source(facePreset()).tooltip(TileFacePresets.label(facePreset()), facePreset().id()));
        var reagent = menu.getSlot(MahjongSupplies.DYE_SLOT).getItem();
        boolean printing = MahjongSupplies.mahjongDye(reagent);
        presetChoice.setVisible(printing);
        presetChoice.active = !TileFacePresets.choices().isEmpty();
        boolean undo = reagent.is(MahjongContent.UNDO_DYE);
        dyeBack.setVisible(undo || MahjongSupplies.dyeColor(reagent) != null);
        dyeBack.active = dyeBack.isVisible() && menu.canDyeBack();
        dyeBack.setMessage(Component.translatable(undo ? "box.mchjong.undo_dye_back" : "box.mchjong.dye_back"));
        backChoice.setMessage(Component.translatable("box.mchjong.back_choice", TileBackPresets.label(backPreset())));
        backChoice.setTooltip(TileBackPresets.source(backPreset()).tooltip(TileBackPresets.label(backPreset()), backPreset()));
        backChoice.setVisible(printing);
        backChoice.active = MahjongSupplies.tileCount(menu.items()) > 0 && printing;
        apply.setVisible(printing);
        apply.active = printing && menu.canApplyAppearance(facePreset(), backPreset());
        if (getFocused() instanceof net.minecraft.client.gui.components.AbstractWidget widget && !widget.isVisible())
            setFocused(null);
    }

    net.minecraft.resources.Identifier backPreset() {
        if (selectedBack != null) return selectedBack;
        return menu.items().stream().filter(stack -> stack.is(MahjongContent.TILE_ITEM))
            .findFirst().map(MahjongSupplies::backPreset).orElse(TileBackPresets.DEFAULT);
    }

    TileFacePreset facePreset() {
        if (selectedFace != null) return selectedFace;
        return menu.items().stream().filter(stack -> stack.is(MahjongContent.TILE_ITEM))
            .findFirst().map(MahjongSupplies::facePreset).orElse(TileFacePreset.KANSAI);
    }

    MahjongBoxMenu boxMenu() { return menu; }
    void selectFace(TileFacePreset preset) { selectedFace = preset; }
    void selectBack(net.minecraft.resources.Identifier preset) { selectedBack = preset; }

    @Override public void extractBackground(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        float partialTick = graphics.partialTicks();
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        extractPanel(graphics, partialTick, mouseX, mouseY);
    }

    private void extractPanel(GuiGraphicsExtractor graphics, float partialTick, int mouseX, int mouseY) {
        MahjongUi.panel(graphics, leftPos, topPos, imageWidth, imageHeight);
        graphics.fill(leftPos + 189, topPos + 23, leftPos + 190, topPos + 111, MahjongUi.EDGE);
        graphics.fill(leftPos + 189, topPos + 141, leftPos + 190, topPos + imageHeight - MahjongUi.INSET, MahjongUi.EDGE);
        graphics.fill(leftPos + 196, topPos + 119, leftPos + 290, topPos + 120, MahjongUi.EDGE);
        for (Slot slot : menu.slots) MahjongUi.slot(graphics, leftPos + slot.x, topPos + slot.y, carrier(slot));
    }

    @Override protected void extractLabels(GuiGraphicsExtractor graphics) {
        MahjongUi.text(graphics, font, title, 14, MahjongUi.INSET, 276, MahjongUi.TEXT, false);
        MahjongUi.text(graphics, font, Component.translatable("box.mchjong.supply_storage"), 14, 111, 136, MahjongUi.MUTED, false);
        MahjongUi.text(graphics, font, Component.translatable("item.mchjong.dice"), 154, 111, 40, MahjongUi.MUTED, true);
        MahjongUi.text(graphics, font, playerInventoryTitle, 14, 139, 160, MahjongUi.MUTED, false);
        var items = menu.items();
        int tiles = MahjongSupplies.tileCount(items);
        int supplies = items.stream().filter(stack -> stack.is(MahjongContent.POINT_STICK) || stack.is(MahjongContent.SCORING_CARD)).mapToInt(stack -> stack.getCount()).sum();
        var deck = MahjongSupplies.deck(items);
        boolean ready = deck != null;
        MahjongUi.text(graphics, font, CountedText.of("box.mchjong.tiles", 0, tiles), 196, 22, 94, MahjongUi.TEXT, false);
        MahjongUi.text(graphics, font, CountedText.of("box.mchjong.supplies", 0, supplies), 196, 33, 94, MahjongUi.MUTED, false);
        MahjongUi.text(graphics, font, ready ? Component.translatable(deck.sanma() ? "box.mchjong.sanma_set" : "box.mchjong.set", Component.translatable(deck.redFives().translationKey()))
            : Component.translatable("box.mchjong.incomplete"), 196, 44, 94,
            ready ? MahjongUi.POSITIVE : MahjongUi.ACCENT, false);
        MahjongUi.text(graphics, font, Component.translatable("box.mchjong.dye_storage"), 196, 77, 94, MahjongUi.TEXT, false);
        var reagent = items.get(MahjongSupplies.DYE_SLOT);
        if (!reagent.isEmpty()) MahjongUi.text(graphics, font, Component.translatable(reagent.is(MahjongContent.CREATIVE_MAHJONG_DYE)
            ? "box.mchjong.unlimited" : "box.mchjong.dye_cost"), 218, 94, 72, MahjongUi.MUTED, false);
        if (presetChoice.isVisible()) {
            MahjongUi.text(graphics, font, Component.translatable("box.mchjong.preset"), 196, 122, 94, MahjongUi.TEXT, false);
            MahjongUi.text(graphics, font, Component.translatable("box.mchjong.back_title"), 196, 156, 94, MahjongUi.TEXT, false);
        } else if (dyeBack.isVisible()) {
            MahjongUi.text(graphics, font, reagent.getHoverName(), 196, 129, 94, MahjongUi.TEXT, false);
        } else paragraph(graphics, Component.translatable("box.mchjong.insert_dye"), 131, MahjongUi.MUTED);
    }

    private int paragraph(GuiGraphicsExtractor graphics, Component text, int y, int color) {
        for (var line : font.split(text, 94)) {
            graphics.text(font, line, 196, y, color, false);
            y += 10;
        }
        return y;
    }

    private boolean carrier(Slot slot) {
        return slot.container == minecraft.player.getInventory() && slot.getContainerSlot() == menu.ownerSlot();
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        super.extractRenderState(graphics);
        var hoveredSlot = getHoveredSlot() == null ? null : getHoveredSlot().slot();
        if (hoveredSlot != null && carrier(hoveredSlot) && menu.getCarried().isEmpty()) {
            var lines = new java.util.ArrayList<>(getTooltipFromItem(minecraft, hoveredSlot.getItem()));
            lines.add(Component.translatable("box.mchjong.locked").withStyle(net.minecraft.ChatFormatting.GOLD));
            graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
        }
    }
}
