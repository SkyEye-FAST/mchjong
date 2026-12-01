package top.skyeyefast.mchjong.engine;

/** A called discard is a history reference, with ownership transferred to the claimant. */
public record ZungJungDiscard(int tile, boolean called, boolean drawn) {
    public ZungJungDiscard {
        if (tile < 0 || tile >= ZungJungWallLayout.SLOTS) throw new IllegalArgumentException("Invalid Zung Jung discard");
    }

    ZungJungDiscard markCalled() { return new ZungJungDiscard(tile, true, drawn); }
}
