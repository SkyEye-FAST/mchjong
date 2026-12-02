package top.skyeyefast.mchjong.hongkong.engine;

import top.skyeyefast.mchjong.engine.*;

import java.util.List;
import java.util.Objects;

/** A server-issued decision. Tile arguments are physical identities. */
public record HongKongAction(Type type, List<Integer> tiles) {
    public enum Type { SHUFFLE, BUILD_WALL, PICK_UP_DICE, ROLL_DICE, TAKE_PACKET, DRAW, DISCARD,
        CHOW, PUNG, OPEN_KONG, CONCEALED_KONG, ADDED_KONG, WIN, FLOWER_WIN, PASS }

    public HongKongAction {
        Objects.requireNonNull(type);
        tiles = List.copyOf(tiles);
        int expected = switch (type) {
            case SHUFFLE, BUILD_WALL, PICK_UP_DICE, ROLL_DICE, TAKE_PACKET, DRAW, PASS -> 0;
            case DISCARD, WIN, FLOWER_WIN, ADDED_KONG -> 1;
            case CHOW, PUNG -> 2;
            case OPEN_KONG -> 3;
            case CONCEALED_KONG -> 4;
        };
        if (tiles.size() != expected || tiles.stream().anyMatch(tile -> type == Type.FLOWER_WIN ? !Tile.isFlower(tile) : tile < 0 || tile >= 136)
            || tiles.stream().distinct().count() != expected)
            throw new IllegalArgumentException("Invalid Hong Kong action tiles");
    }

    public HongKongAction(Type type) { this(type, List.of()); }
    public HongKongAction(Type type, int tile) { this(type, List.of(tile)); }
}
