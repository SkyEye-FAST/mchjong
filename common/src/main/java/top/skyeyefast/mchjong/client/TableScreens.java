package top.skyeyefast.mchjong.client;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;

/** Identifies the table interaction screens shared by all variants. */
public final class TableScreens {
    private TableScreens() {}

    interface Lobby {
        BlockPos tablePos();
    }

    public static boolean isOpen(Screen screen) {
        var root = TableChildScreen.root(screen);
        return root instanceof TableScreen || root instanceof Lobby || root instanceof TableResultsScreen;
    }
}
