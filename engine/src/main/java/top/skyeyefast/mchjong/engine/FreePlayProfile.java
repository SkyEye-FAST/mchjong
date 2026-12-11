package top.skyeyefast.mchjong.engine;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Equipment and calculator rule profile borrowed from a built-in or registered variant preset. */
@VariantApi
public record FreePlayProfile(String id, MahjongVariant variant, int seats, List<TileSet> tileSets,
                              int dice, int handSize, PaymentMedium medium, int startingBalance,
                              boolean closedKanEndsDown) {
    public static final int ID_LIMIT = 128;
    static final UUID TEMPLATE_TABLE = new UUID(0L, 0L);

    /** One complete tile set accepted by a profile together with its matching calculator rules. */
    public record TileSet(TableRules rules, List<Integer> tiles) {
        public TileSet {
            tiles = List.copyOf(Objects.requireNonNull(tiles));
            if (tiles.isEmpty() || tiles.size() % 2 != 0)
                throw new IllegalArgumentException("Invalid free play tile set");
            var physical = new HashSet<Integer>(tiles.size());
            for (int tile : tiles) {
                if (!physical.add(Tile.physicalId(tile)))
                    throw new IllegalArgumentException("Duplicate physical tile in free play tile set");
            }
        }
    }

    public FreePlayProfile {
        Objects.requireNonNull(id);
        Objects.requireNonNull(variant);
        Objects.requireNonNull(medium);
        tileSets = List.copyOf(Objects.requireNonNull(tileSets));
        if (id.length() > ID_LIMIT || !id.matches("[a-z0-9_]+/[a-z0-9_]+") || !id.startsWith(variant.key() + "/")
            || seats != 3 && seats != 4 || dice != 2 && dice != 3
            || handSize != 13 && handSize != 16 || startingBalance < 0
            || tileSets.isEmpty())
            throw new IllegalArgumentException("Invalid free play profile: " + id);
        int count = tileSets.get(0).tiles().size();
        if (count < seats * handSize)
            throw new IllegalArgumentException("Invalid free play profile: " + id);
        var multisets = new HashSet<List<Integer>>(tileSets.size());
        for (var set : tileSets) {
            if (set.tiles().size() != count)
                throw new IllegalArgumentException("Mismatched tile count in free play profile: " + id);
            if (!multisets.add(set.tiles().stream().sorted().toList()))
                throw new IllegalArgumentException("Duplicate tile set in free play profile: " + id);
        }
    }

    /** A well-formed profile identifier with no registered free play profile. */
    public static final class UnknownProfile extends IllegalArgumentException {
        private final String profileId;

        private UnknownProfile(String profileId) {
            super("Unknown free play profile: " + profileId);
            this.profileId = profileId;
        }

        public String profileId() { return profileId; }
    }

    static IllegalArgumentException missingProfile(String id) {
        if (id == null || id.length() > ID_LIMIT || !id.matches("[a-z0-9_]+/[a-z0-9_]+"))
            return new IllegalArgumentException("Invalid free play profile: " + id);
        return new UnknownProfile(id);
    }
}
