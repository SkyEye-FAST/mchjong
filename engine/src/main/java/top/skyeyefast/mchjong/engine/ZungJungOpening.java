package top.skyeyefast.mchjong.engine;

import java.util.Random;

/** East's roll determines both the wall breaker and the number of stacks to count. */
public record ZungJungOpening(int dealer, int firstDie, int secondDie) {
    public ZungJungOpening {
        if (dealer < 0 || dealer > 3 || firstDie < 1 || firstDie > 6 || secondDie < 1 || secondDie > 6)
            throw new IllegalArgumentException("Invalid Zung Jung opening");
    }

    static ZungJungOpening roll(int dealer, Random random) {
        return new ZungJungOpening(dealer, random.nextInt(6) + 1, random.nextInt(6) + 1);
    }

    public int total() { return firstDie + secondDie; }
    public int wallBreaker() { return (dealer + total() - 1) % 4; }
    public int breakOffset() { return WallLayout.breakOffset(dealer, total(), ZungJungWallLayout.SLOTS, 4); }
}
