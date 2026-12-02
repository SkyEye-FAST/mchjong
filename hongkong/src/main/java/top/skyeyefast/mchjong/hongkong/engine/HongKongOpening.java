package top.skyeyefast.mchjong.hongkong.engine;

import java.util.Random;
import top.skyeyefast.mchjong.engine.WallLayout;

/** East's roll selects the wall and counts the stacks from its owner's right. */
public record HongKongOpening(int dealer, int firstDie, int secondDie, int thirdDie) {
    public HongKongOpening {
        if (dealer < 0 || dealer > 3 || firstDie < 1 || firstDie > 6
            || secondDie < 1 || secondDie > 6 || thirdDie < 1 || thirdDie > 6)
            throw new IllegalArgumentException("Invalid Hong Kong opening");
    }

    static HongKongOpening roll(int dealer, Random random) {
        return new HongKongOpening(dealer, random.nextInt(6) + 1, random.nextInt(6) + 1, random.nextInt(6) + 1);
    }

    public int total() { return firstDie + secondDie + thirdDie; }
    public int wallBreaker() { return (dealer + total() - 1) % 4; }
    public int breakOffset(int size) { return WallLayout.breakOffset(dealer, total(), size, 4); }
}
