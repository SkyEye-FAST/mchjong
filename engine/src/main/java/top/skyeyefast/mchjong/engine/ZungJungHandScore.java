package top.skyeyefast.mchjong.engine;

import java.util.List;
import java.util.Objects;

/** The counted awards and chosen decomposition, in engine tile kinds. */
public record ZungJungHandScore(int points, int rawPoints, List<Award> awards, Shape shape, Integer winningGroupIndex) {
    private static final int MAX_LISTED_POINTS = 480;

    public enum Form { REGULAR, SEVEN_PAIRS, THIRTEEN_TERMINALS }
    public enum GroupType { SEQUENCE, TRIPLET }

    public record Award(String id, int points) {
        public Award {
            if (id == null || !id.matches("[a-z][a-z_]*") || points < 1)
                throw new IllegalArgumentException("Invalid Zung Jung pattern award");
        }
    }

    public record Group(GroupType type, int kind) {
        public Group {
            Objects.requireNonNull(type);
            if (kind < 0 || kind >= 34 || type == GroupType.SEQUENCE && (kind >= 27 || kind % 9 > 6))
                throw new IllegalArgumentException("Invalid Zung Jung scoring group");
        }
    }

    /** Eyes for a regular hand, the pair kinds for Seven Pairs, or the duplicate for Thirteen Terminals. */
    public record Shape(Form form, List<Integer> pairs, List<Group> groups) {
        public Shape {
            Objects.requireNonNull(form);
            pairs = List.copyOf(pairs);
            groups = List.copyOf(groups);
            if (pairs.size() != (form == Form.SEVEN_PAIRS ? 7 : 1)
                || pairs.stream().anyMatch(kind -> kind < 0 || kind >= 34)
                || groups.size() > 4 || form != Form.REGULAR && !groups.isEmpty())
                throw new IllegalArgumentException("Invalid Zung Jung scoring shape");
        }
    }

    public ZungJungHandScore {
        awards = List.copyOf(awards);
        Objects.requireNonNull(shape);
        if (points < 1 || points > MAX_LISTED_POINTS || rawPoints < points || awards.size() > 44
            || awards.isEmpty() && (points != 1 || rawPoints != 1)
            || winningGroupIndex != null && (winningGroupIndex < 0 || winningGroupIndex >= shape.groups().size()))
            throw new IllegalArgumentException("Invalid Zung Jung hand score");
    }
}
