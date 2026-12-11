package top.skyeyefast.mchjong.engine;

import java.util.List;
import java.util.Objects;

/** Private persisted state of an active free play table. Never sent directly to clients. */
public record FreePlayTableState(List<Integer> identities, List<Integer> loose, List<WallSlot> wall,
                                 List<Seat> seats, int builtSides, boolean shuffled, List<Integer> dice,
                                 boolean diceHeld, int openSide, int openStack, int lastDiscard,
                                 FreePlayView.Markers markers, long sequence) {
    public FreePlayTableState {
        identities = List.copyOf(Objects.requireNonNull(identities));
        loose = List.copyOf(Objects.requireNonNull(loose));
        wall = List.copyOf(Objects.requireNonNull(wall));
        seats = List.copyOf(Objects.requireNonNull(seats));
        dice = List.copyOf(Objects.requireNonNull(dice));
        Objects.requireNonNull(markers);
        int seatCount = seats.size();
        if (seatCount != 3 && seatCount != 4 || identities.isEmpty() || identities.size() % 2 != 0
            || wall.size() != identities.size()
            || builtSides < 0 || builtSides >= (1 << seatCount)
            || dice.size() != 2 && dice.size() != 3
            || (openSide == -1) != (openStack == -1)
            || openSide < -1 || openSide >= seatCount || openStack < -1
            || lastDiscard < -1 || lastDiscard >= identities.size()
            || markers.dealer() >= seatCount || sequence < 0)
            throw new IllegalArgumentException("Invalid free play table state");
    }

    public record WallSlot(int tile, boolean faceUp) {
        public WallSlot {
            if (tile < -1 || tile == -1 && faceUp)
                throw new IllegalArgumentException("Invalid free play wall slot");
        }
    }

    public record HandTile(int index, int sourceSeat) {
        public HandTile {
            if (index < 0 || sourceSeat < -1 || sourceSeat > 3)
                throw new IllegalArgumentException("Invalid free play hand tile");
        }
    }

    public record RiverTile(int index, boolean sideways) {
        public RiverTile {
            if (index < 0) throw new IllegalArgumentException("Invalid free play river tile");
        }
    }

    public record MeldTile(int index, boolean faceUp, int sourceSeat, boolean added) {
        public MeldTile {
            if (index < 0 || sourceSeat < -1 || sourceSeat > 3)
                throw new IllegalArgumentException("Invalid free play meld tile");
        }
    }

    public record Meld(List<MeldTile> tiles) {
        public Meld {
            tiles = List.copyOf(Objects.requireNonNull(tiles));
            if (tiles.size() < 2 || tiles.size() > 4)
                throw new IllegalArgumentException("Invalid free play meld");
        }
    }

    public record Seat(List<HandTile> hand, List<RiverTile> river, List<Meld> melds,
                       List<Integer> flowers, boolean revealed) {
        public Seat {
            hand = List.copyOf(Objects.requireNonNull(hand));
            river = List.copyOf(Objects.requireNonNull(river));
            melds = List.copyOf(Objects.requireNonNull(melds));
            flowers = List.copyOf(Objects.requireNonNull(flowers));
            if (flowers.stream().anyMatch(index -> index < 0))
                throw new IllegalArgumentException("Invalid free play flower index");
        }
    }
}
