package top.skyeyefast.mchjong.item;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** Supported wall sizes for the Riichi mahjong scoring chart, all sharing one wooden frame. */
public enum ScoringChartSize implements StringRepresentable {
    COMPACT("2x1", 2, 1),
    MEDIUM("2x2", 2, 2),
    STANDARD("3x2", 3, 2),
    LARGE("4x3", 4, 3);

    public static final Codec<ScoringChartSize> CODEC = StringRepresentable.fromEnum(ScoringChartSize::values);

    private final String serializedName;
    private final int width;
    private final int height;

    ScoringChartSize(String serializedName, int width, int height) {
        this.serializedName = serializedName;
        this.width = width;
        this.height = height;
    }

    public int width() { return width; }
    public int height() { return height; }
    @Override public String getSerializedName() { return serializedName; }

    public ScoringChartSize next() {
        ScoringChartSize[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static ScoringChartSize byName(String name) {
        for (ScoringChartSize candidate : values()) {
            if (candidate.serializedName.equals(name)) return candidate;
        }
        return STANDARD;
    }

    public static ScoringChartSize byOrdinal(int ordinal) {
        ScoringChartSize[] all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : STANDARD;
    }
}
