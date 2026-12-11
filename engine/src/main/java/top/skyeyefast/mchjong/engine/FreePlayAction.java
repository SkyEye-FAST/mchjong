package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** A physical table action or table-wide proposal response in free play. */
public record FreePlayAction(Type type, List<Integer> arguments) {
    public enum Type {
        SHUFFLE,
        BUILD_WALL,
        PICK_UP_DICE,
        ROLL_DICE,
        OPEN_WALL,
        DEAL,
        TAKE_BLOCK,
        DRAW,
        DRAW_TAIL,
        FLIP,
        DISCARD,
        TAKE_DISCARD,
        MELD,
        CONCEALED_KAN,
        ADD_TO_MELD,
        FLOWER,
        REVEAL,
        SET_DEALER,
        NEXT_ROUND_WIND,
        REPEAT_COUNT,
        PROPOSE,
        ANSWER
    }

    public enum ProposalType { UNDO, COLLECT }

    public FreePlayAction {
        Objects.requireNonNull(type);
        arguments = List.copyOf(Objects.requireNonNull(arguments));
    }

    public FreePlayAction(Type type, int... arguments) {
        this(type, boxed(arguments));
    }

    private static List<Integer> boxed(int... arguments) {
        var list = new ArrayList<Integer>(arguments.length);
        for (int value : arguments) list.add(value);
        return list;
    }
}
