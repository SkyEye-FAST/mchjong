package top.skyeyefast.mchjong.client;

import java.util.List;
import top.skyeyefast.mchjong.engine.ManualHandlingView;

/** Recipient-safe board, physical wall and controls for a Chinese mahjong table. */
record ChineseTableModel(TableBoardState board, TileDimensions dimensions, Wall wall, Handling handling,
                         LooseTiles looseTiles, boolean turnLamp, boolean seatWinds) {
    /** Physical slots stay in engine order, including empty and hidden slots. */
    record Wall(List<Integer> tiles, List<WallSlot> slots) {
        Wall {
            tiles = List.copyOf(tiles);
            slots = List.copyOf(slots);
        }
    }

    record WallSlot(int seat, int column, int stacks, boolean upper) {}

    record Handling(String phase, List<String> actions, ManualHandlingView state, List<Integer> packetSlots,
                    double wallBuildZ, int diceCount) {
        Handling {
            actions = List.copyOf(actions);
            packetSlots = List.copyOf(packetSlots);
        }

        boolean hasLooseTiles() {
            return state != null && (phase.equals("SHUFFLE") || phase.equals("BUILD_WALL"));
        }
    }

    record LooseTiles(long seed, boolean blocksPublicArea) {}
}
