package top.skyeyefast.mchjong.engine;

/** Runtime controls shared by the tables of one server. */
public final class TableDebugSettings {
    public boolean autoplay;
    public boolean clock = true;
    public boolean unattended;
    public int paceMillis;
    public int resultDelayMillis;
    public Long seed;

    int actionTicks() {
        return paceMillis == 0 ? TableSession.AUTO_ACTION_TICKS : ticks(paceMillis);
    }

    @VariantApi
    public int resultTicks(int defaultTicks) {
        return resultDelayMillis == 0 ? defaultTicks : ticks(resultDelayMillis);
    }

    @VariantApi
    public long wallSeed(long normal, int handIndex) {
        return seed == null ? normal : seed + 0x9e3779b97f4a7c15L * handIndex;
    }

    private static int ticks(int millis) { return (millis - 1) / 50 + 1; }
}
