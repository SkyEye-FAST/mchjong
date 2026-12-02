package top.skyeyefast.mchjong.hongkong.engine;

import java.util.List;
import java.util.Objects;

/** Award amounts and the selected reading in engine tile kinds. Flower wins have no shape. */
public record HongKongHandScore(int faan, int rawFaan, List<Award> awards, Shape shape, Integer winningGroupIndex) {
    public enum Form { REGULAR, THIRTEEN_ORPHANS }
    public enum GroupType { SEQUENCE, TRIPLET }

    public record Award(String id, int faan) {
        public Award {
            HongKongPattern.fromId(id);
            if (faan < 1 || faan > 10) throw new IllegalArgumentException("Invalid Hong Kong award amount");
        }
    }

    public record Group(GroupType type, int kind) {
        public Group {
            Objects.requireNonNull(type);
            if (kind < 0 || kind >= 34 || type == GroupType.SEQUENCE && (kind >= 27 || kind % 9 > 6))
                throw new IllegalArgumentException("Invalid Hong Kong scoring group");
        }
    }

    /** The eyes or the duplicated kind, plus the undeclared groups. */
    public record Shape(Form form, int pair, List<Group> groups) {
        public Shape {
            Objects.requireNonNull(form);
            groups = List.copyOf(groups);
            if (pair < 0 || pair >= 34 || groups.size() > 4 || form != Form.REGULAR && !groups.isEmpty())
                throw new IllegalArgumentException("Invalid Hong Kong scoring shape");
        }
    }

    public HongKongHandScore {
        awards = List.copyOf(awards);
        boolean flowers = awards.stream().anyMatch(award -> award.id().equals(HongKongPattern.SMALL_FLOWER_WIN.id())
            || award.id().equals(HongKongPattern.BIG_FLOWER_WIN.id()));
        if (rawFaan != awards.stream().mapToInt(Award::faan).sum() || faan != Math.min(rawFaan, 10)
            || awards.stream().map(Award::id).distinct().count() != awards.size() || flowers != (shape == null)
            || winningGroupIndex != null && (shape == null || winningGroupIndex < 0 || winningGroupIndex >= shape.groups().size()))
            throw new IllegalArgumentException("Invalid Hong Kong hand score");
    }

    public boolean meetsMinimum() { return faan >= 3; }
}
