package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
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

    /**
     * The table menu along the top right, exit rightmost: settings and the view switch beside it. Replays are not
     * offered while a match is in progress.
     */
    static List<MahjongButton> build(Screen parent, BlockPos pos, TableRoomView room, int width,
                                     boolean immersive, Runnable switchView) {
        var client = Minecraft.getInstance();
        float scale = TableCanvas.interfaceScale(immersive);
        int margin = Math.round((immersive ? 4 : 8) * scale);
        int right = width - margin;
        var buttons = new ArrayList<MahjongButton>();
        if (room.exitVote() != null) return buttons;
        String[] keys = {"ui.mchjong.exit", "settings.mchjong.scopes", immersive ? "ui.mchjong.view_seated" : "ui.mchjong.view_immersive"};
        Runnable[] actions = {() -> TableExitControls.request(parent, pos, room),
            () -> client.setScreen(new TableOptionsScreen(parent, pos)), switchView};
        for (int index = 0; index < keys.length; index++) {
            int current = index;
            var caption = Component.translatable(keys[index]);
            int span = Math.round((client.font.width(caption) + 14) * scale);
            buttons.add(MahjongButton.create(caption, ignored -> actions[current].run())
                .bounds(right - span, margin, span, Math.round(20 * scale)).build().textScale(scale));
            right -= span + Math.round(4 * scale);
        }
        return buttons;
    }
}
