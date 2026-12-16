package top.skyeyefast.mchjong.engine;

/** Public admission failures; carries no case contents or private game information. */
public enum PreparationProblem {
    CLOTH, CASE, INVALID_CASE, TILES, RED_FIVES, FLOWERS, MATERIAL, BACK, FACE, UNIFORM_SET,
    DICE, POINT_STICKS, BUST_STICKS, SCORING_CARDS, DEBT_CARDS, DRAWER_SPACE, AUTOMATIC_TABLE, GLASS_TILES;

    public String translationKey() { return "room.mchjong.equipment." + name().toLowerCase(java.util.Locale.ROOT); }
}
