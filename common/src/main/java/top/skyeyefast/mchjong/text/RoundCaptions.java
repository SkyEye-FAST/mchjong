package top.skyeyefast.mchjong.text;

import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.RiichiView;

/** Server-safe wind and round captions shared by live tables, replays and match monitors. */
public final class RoundCaptions {
    private static final String[] WINDS = {"east", "south", "west", "north"};

    private RoundCaptions() {}

    public static Component wind(int wind) {
        return Component.translatable("wind.mchjong." + WINDS[wind]);
    }

    public static Component shortWind(int wind) {
        return Component.translatable("wind.mchjong." + WINDS[wind] + ".short");
    }

    public static Component riichi(RiichiView view) {
        return riichi(view.round(), view.rules().players(), view.honba());
    }

    public static Component riichi(int round, int players, int honba) {
        return Component.translatable("ui.mchjong.round", wind(Math.min(3, round / players)),
            round % players + 1, honba);
    }
}
