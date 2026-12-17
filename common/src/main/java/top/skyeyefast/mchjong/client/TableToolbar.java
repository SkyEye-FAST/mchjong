package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.PaymentMedium;
import top.skyeyefast.mchjong.engine.TableRoomView;

/** Shared match navigation; rule-specific actions remain beside the private hand. */
final class TableToolbar {
    private TableToolbar() {}

    static MahjongButton drawer(BlockPos pos, int side, int x, int y, float scale, Runnable before) {
        var client = Minecraft.getInstance();
        boolean cards = client.level != null && client.level.getBlockEntity(pos) instanceof top.skyeyefast.mchjong.world.MahjongTableBlockEntity table
            && table.clientRoom() != null && table.clientRoom().paymentMedium() == PaymentMedium.SCORING_CARDS;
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

    /** Places the drawer button right-aligned below the right seat card in immersive view, or below the toolbar when seat cards are hidden. */
    static MahjongButton immersiveDrawer(BlockPos pos, int side, Runnable before) {
        float scale = TableCanvas.interfaceScale(true);
        int top = TableSettings.get().show(TableSettings.Information.SEAT_CARDS)
            ? TableCanvas.card(1).bottom() + Math.round(6 * scale)
            : Math.round(30 * scale);
        var button = drawer(pos, side, 0, top, scale, before);
        button.setX(TableCanvas.WIDTH - Math.round(4 * scale) - button.getWidth());
        return button;
    }

    private interface SlotConsumer {
        void accept(int index, Component caption, int x, int y, int width, int height);
    }

    private static int layout(int width, boolean immersive, boolean framed, boolean compact, SlotConsumer consumer) {
        var client = Minecraft.getInstance();
        float scale = TableCanvas.interfaceScale(immersive);
        // Over an expanded settlement the menu joins the page tabs' row inside the frame's border.
        int margin = Math.round((immersive ? 4 : 8) * scale);
        int top = framed ? ResultFrame.contentStart(scale) : compact ? Math.round(scale) : margin;
        int right = framed ? ResultFrame.contentEnd(width, scale) : width - margin;
        if (client == null) return right;
        int gap = Math.round((compact ? 2 : 4) * scale), height = Math.round((compact ? 15 : 20) * scale);
        String[] keys = {"ui.mchjong.exit", "settings.mchjong.scopes", immersive ? "ui.mchjong.view_seated" : "ui.mchjong.view_immersive"};
        int left = right;
        for (int index = 0; index < keys.length; index++) {
            var caption = Component.translatable(keys[index]);
            int span = Math.round((client.font.width(caption) + (compact ? 4 : 14)) * scale);
            left = right - span;
            consumer.accept(index, caption, left, top, span, height);
            right = left - gap;
        }
        return left;
    }

    /** Left edge of the top-right toolbar in the same coordinates as {@code width}. */
    static int left(int width, boolean immersive, boolean framed) {
        return left(width, immersive, framed, false);
    }

    static int left(int width, boolean immersive, boolean framed, boolean compact) {
        return layout(width, immersive, framed, compact, (index, caption, x, y, span, height) -> {});
    }

    /**
     * The table menu along the top right, exit rightmost: settings and the view switch beside it. Replays are not
     * offered while a match is in progress. {@code framed} places it in the tab row of an expanded settlement.
     */
    static List<MahjongButton> build(Screen parent, BlockPos pos, TableRoomView room, int width,
                                     boolean immersive, boolean framed, Runnable switchView) {
        return build(parent, pos, room, width, immersive, framed, false, switchView);
    }

    static List<MahjongButton> build(Screen parent, BlockPos pos, TableRoomView room, int width,
                                     boolean immersive, boolean framed, boolean compact, Runnable switchView) {
        var buttons = new ArrayList<MahjongButton>();
        if (room.exitVote() != null) return buttons;
        var client = Minecraft.getInstance();
        float scale = TableCanvas.interfaceScale(immersive);
        Runnable[] actions = {() -> TableExitControls.request(parent, pos, room),
            () -> client.gui.setScreen(new TableOptionsScreen(parent, pos)), switchView};
        layout(width, immersive, framed, compact, (index, caption, x, y, span, height) -> {
            var button = MahjongButton.create(caption, ignored -> actions[index].run())
                .bounds(x, y, span, height).build().textScale(scale);
            if (index == 2 && TableKeyMappings.keyHint(TableKeyMappings.TOGGLE_VIEW) != null) {
                button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                    TableKeyMappings.withShortcut(caption, TableKeyMappings.TOGGLE_VIEW)));
            }
            buttons.add(button);
        });
        return buttons;
    }
}
