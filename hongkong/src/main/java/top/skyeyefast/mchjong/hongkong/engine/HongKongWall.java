package top.skyeyefast.mchjong.hongkong.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import top.skyeyefast.mchjong.engine.Tile;

final class HongKongWall {
    private final HongKongOpening opening;
    private final List<Integer> tiles;
    private int front;
    private int tail;
    private int remaining;
    private int replacementsTaken;

    HongKongWall(HongKongGameState.Deal deal) {
        opening = deal.opening();
        tiles = new ArrayList<>(deal.wall());
        remaining = tiles.size();
    }

    static HongKongGameState.Deal shuffled(int dealer, List<Integer> stock, long seed, List<Integer> points) {
        var random = new Random(seed);
        var slots = new ArrayList<>(stock);
        Collections.shuffle(slots, random);
        return new HongKongGameState.Deal(HongKongOpening.roll(dealer, random), slots, points);
    }

    int remaining() { return remaining; }
    int replacementsTaken() { return replacementsTaken; }
    List<Integer> tiles() { return List.copyOf(tiles); }

    int nextSlot(boolean replacement) {
        if (remaining == 0) throw new IllegalStateException("The Hong Kong wall is empty");
        return replacement ? tailSlot() : frontSlot();
    }

    int draw(boolean replacement) {
        int tile = take(nextSlot(replacement));
        if (replacement) replacementsTaken++;
        return tile;
    }

    int take(int slot) {
        if (tiles.get(slot) == Tile.ABSENT || slot % 2 == 1 && tiles.get(slot - 1) != Tile.ABSENT)
            throw new IllegalStateException("Invalid Hong Kong wall take");
        int tile = tiles.set(slot, Tile.ABSENT);
        remaining--;
        while (front < tiles.size() && tiles.get(frontSlot()) == Tile.ABSENT) front++;
        while (tail < tiles.size() && tiles.get(tailSlot()) == Tile.ABSENT) tail++;
        return tile;
    }

    private int frontSlot() { return HongKongWallLayout.drawSlot(tiles.size(), opening, front); }
    private int tailSlot() { return HongKongWallLayout.replacementSlot(tiles.size(), opening, tail); }
}
