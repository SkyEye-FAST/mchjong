package top.skyeyefast.mchjong.engine;

/**
 * Physical wall slot geometry for free play tables.
 *
 * <p>Slots follow {@link SichuanWallLayout}: side offset, then stack, then layer ({@code 0} upper, {@code 1} lower).
 * Draw order increases stack within a side and then moves to the previous seat's side.
 */
public final class FreePlayWallLayout {
    public static final int UPPER = 0;
    public static final int LOWER = 1;

    private FreePlayWallLayout() {}

    public static int stacks(int seats, int tileCount, int side) {
        checkGeometry(seats, tileCount);
        checkSide(seats, side);
        int totalStacks = tileCount / 2;
        int base = totalStacks / seats;
        int extra = totalStacks % seats;
        boolean receivesExtra = switch (side) {
            case 0 -> extra >= 1;
            case 2 -> extra >= 2;
            case 1 -> extra >= 3;
            default -> false;
        };
        return base + (receivesExtra ? 1 : 0);
    }

    public static int sideOffset(int seats, int tileCount, int side) {
        checkGeometry(seats, tileCount);
        checkSide(seats, side);
        int offset = 0;
        for (int owner = 0; owner < side; owner++) offset += stacks(seats, tileCount, owner) * 2;
        return offset;
    }

    public static int slot(int seats, int tileCount, int side, int stack, int layer) {
        int sideStacks = stacks(seats, tileCount, side);
        if (stack < 0 || stack >= sideStacks || layer != UPPER && layer != LOWER)
            throw new IllegalArgumentException("Invalid free play wall slot");
        return sideOffset(seats, tileCount, side) + stack * 2 + layer;
    }

    public static int sideOfSlot(int seats, int tileCount, int slot) {
        checkSlot(seats, tileCount, slot);
        int remaining = slot;
        for (int side = 0; side < seats; side++) {
            remaining -= stacks(seats, tileCount, side) * 2;
            if (remaining < 0) return side;
        }
        throw new IllegalStateException("Unreachable free play wall slot");
    }

    public static int stackOfSlot(int seats, int tileCount, int slot) {
        int side = sideOfSlot(seats, tileCount, slot);
        return (slot - sideOffset(seats, tileCount, side)) / 2;
    }

    public static int layerOfSlot(int slot) {
        if (slot < 0) throw new IllegalArgumentException("Invalid free play wall slot");
        return slot % 2;
    }

    /** Upper-layer slots for every stack in draw order starting at {@code (openSide, openStack)}. */
    public static int[] drawOrderStackSlots(int seats, int tileCount, int openSide, int openStack) {
        int sideStacks = stacks(seats, tileCount, openSide);
        if (openStack < 0 || openStack >= sideStacks) throw new IllegalArgumentException("Invalid opening stack");
        int totalStacks = tileCount / 2;
        int[] upperSlots = new int[totalStacks];
        int side = openSide;
        int stack = openStack;
        for (int index = 0; index < totalStacks; index++) {
            upperSlots[index] = slot(seats, tileCount, side, stack, UPPER);
            if (++stack >= stacks(seats, tileCount, side)) {
                stack = 0;
                side = Math.floorMod(side - 1, seats);
            }
        }
        return upperSlots;
    }

    private static void checkGeometry(int seats, int tileCount) {
        if (seats != 3 && seats != 4 || tileCount <= 0 || tileCount % 2 != 0 || tileCount / 2 < seats)
            throw new IllegalArgumentException("Invalid free play wall geometry");
    }

    private static void checkSide(int seats, int side) {
        if (side < 0 || side >= seats) throw new IllegalArgumentException("Invalid free play wall side");
    }

    private static void checkSlot(int seats, int tileCount, int slot) {
        checkGeometry(seats, tileCount);
        if (slot < 0 || slot >= tileCount) throw new IllegalArgumentException("Invalid free play wall slot");
    }
}
