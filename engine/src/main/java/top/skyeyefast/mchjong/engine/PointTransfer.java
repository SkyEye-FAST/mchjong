package top.skyeyefast.mchjong.engine;

/** A payment between two seats, excluding points awarded or held by the table. */
public record PointTransfer(int payer, int receiver, long points) {
    public PointTransfer {
        if (payer < 0 || payer > 3 || receiver < 0 || receiver > 3 || payer == receiver || points <= 0)
            throw new IllegalArgumentException("Invalid point transfer");
    }
}
