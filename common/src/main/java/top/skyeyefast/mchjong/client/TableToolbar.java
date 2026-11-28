package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.TableRoomView;

/** Shared match navigation; rule-specific actions remain beside the private hand. */
final class TableToolbar {
    private TableToolbar() {}

    static MahjongButton drawer(BlockPos pos, int side, int x, int y, float scale, Runnable before) {
        var client = Minecraft.getInstance();
        boolean cards = client.level != null && client.level.getBlockEntity(pos) instanceof top.skyeyefast.mchjong.world.MahjongTableBlockEntity table
            && table.clientVariant() != top.skyeyefast.mchjong.engine.MahjongVariant.RIICHI;
        var caption = Component.translatable(cards ? "cards.mchjong.drawer" : "ui.mchjong.drawer");
        int width = cards ? Math.max(72, client.font.width(caption) + 12) : 72;
        return MahjongButton.create(caption, ignored -> {
            before.run();
            var location = top.skyeyefast.mchjong.world.TableGeometry.world(pos,
                top.skyeyefast.mchjong.world.TableGeometry.drawerBounds(side).getCenter());
            client.gameMode.useItemOn(client.player, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(location, top.skyeyefast.mchjong.world.TableGeometry.SIDES[side], BlockPos.containing(location), false));
        }).bounds(x, y, Math.round(width * scale), Math.round(20 * scale)).build().textScale(scale);
    }

    static List<MahjongButton> build(Screen parent, BlockPos pos, TableRoomView room, int width,
                                     boolean immersive, Runnable switchView) {
        var client = Minecraft.getInstance();
        float scale = TableCanvas.interfaceScale(immersive);
        int right = width - Math.round(8 * scale), y = Math.round(8 * scale);
        var buttons = new ArrayList<MahjongButton>();
        if (room.exitVote() != null) return buttons;
        String[] keys = {"ui.mchjong.exit", "settings.mchjong.scopes", immersive ? "ui.mchjong.view_seated" : "ui.mchjong.view_immersive", "replay.mchjong.title"};
        Runnable[] actions = {() -> TableExitControls.request(parent, pos, room),
            () -> client.setScreen(new TableOptionsScreen(parent, pos)), switchView, () -> ClientReplays.list(0, "", false)};
        if (immersive) {
            // Immersive, the same actions stand as one row of icon tiles in the top-right corner, exit rightmost.
            String[] icons = {"exit", "settings", "view", "replays"};
            int size = Math.round(16 * scale), gap = Math.round(2 * scale), margin = Math.round(4 * scale);
            for (int index = 0; index < keys.length; index++) {
                int current = index;
                String icon = icons[index];
                var fullCaption = Component.translatable(index == 0 ? "ui.mchjong.exit_hint" : keys[index]);
                var button = new MahjongButton(width - margin - size - index * (size + gap), margin, size, size,
                    Component.translatable(keys[index]), ignored -> actions[current].run()) {
                    @Override protected void renderWidget(net.minecraft.client.gui.GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                        graphics.pose().pushPose();
                        graphics.pose().translate(getX(), getY(), 0);
                        graphics.pose().scale(scale, scale, 1);
                        MahjongUi.tile(graphics, 0, 0, 16, 16, style(), false, isHovered(), isFocused());
                        var texture = net.minecraft.client.Minecraft.getInstance().getGuiSprites()
                            .getSprite(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mchjong", "icon/" + icon)).contents();
                        int w = texture.width(), h = texture.height();
                        MahjongUi.icon(graphics, icon, (16 - w) / 2, MahjongUi.faceCenter(0, 16, false) + 4 - h / 2, w, h, style().caption());
                        graphics.pose().popPose();
                    }
                };
                button.setTooltip(Tooltip.create(fullCaption));
                buttons.add(button);
            }
            return buttons;
        }
        for (int index = 0; index < keys.length; index++) {
            int current = index;
            var fullCaption = Component.translatable(index == 0 ? "ui.mchjong.exit_hint" : keys[index]);
            boolean compact = !immersive && width < 560;
            var caption = Component.translatable(keys[index] + (compact && index == 3 ? ".short" : ""));
            int span = Math.round((client.font.width(caption) + (compact ? 8 : 14)) * scale);
            var button = MahjongButton.create(caption, ignored -> actions[current].run())
                .bounds(right - span, y, span, Math.round(20 * scale)).tooltip(Tooltip.create(fullCaption)).build().textScale(scale);
            buttons.add(button);
            right -= span + Math.round(4 * scale);
        }
        return buttons;
    }
}
