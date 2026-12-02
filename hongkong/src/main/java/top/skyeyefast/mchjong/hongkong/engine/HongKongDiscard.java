package top.skyeyefast.mchjong.hongkong.engine;

/** A called discard is a history reference, with ownership transferred to the claimant. */
public record HongKongDiscard(int tile, boolean called, boolean drawn) {
    public HongKongDiscard {
        if (tile < 0 || tile >= 136) throw new IllegalArgumentException("Invalid Hong Kong discard");
    }

    HongKongDiscard markCalled() { return new HongKongDiscard(tile, true, drawn); }
}
