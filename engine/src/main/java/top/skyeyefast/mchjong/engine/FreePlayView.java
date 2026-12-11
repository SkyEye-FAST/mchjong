package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/** Recipient-projected free play table view. Tile indices the viewer may not see are never included. */
public record FreePlayView(String profileId, int tileSet, int seatCount, boolean manual, int diceCount, int handSize,
                           int viewerSeat, int looseCount, List<Integer> wall, int headSlot, int tailSlot,
                           List<Seat> seats, int lastDiscard, List<Integer> dice, boolean diceHeld,
                           int builtSides, boolean shuffled, boolean opened, Markers markers,
                           Proposal proposal, boolean canUndo, List<Long> holdings, int centreSticks,
                           int dealWaitTicks, long sequence) {
    public FreePlayView {
        Objects.requireNonNull(profileId);
        Objects.requireNonNull(markers);
        wall = List.copyOf(Objects.requireNonNull(wall));
        seats = List.copyOf(Objects.requireNonNull(seats));
        dice = List.copyOf(Objects.requireNonNull(dice));
        holdings = List.copyOf(Objects.requireNonNull(holdings));
        int tileCount = wall.size();
        int allSides = seatCount == 3 ? 0b111 : seatCount == 4 ? 0b1111 : -1;
        var resolvedProfile = VariantDefinitions.freePlayProfile(profileId).orElse(null);
        if (profileId.isBlank() || tileSet < 0
            || resolvedProfile != null && tileSet >= resolvedProfile.tileSets().size()
            || allSides < 0 || seats.size() != seatCount
            || diceCount != 2 && diceCount != 3 || dice.size() != diceCount
            || handSize != 13 && handSize != 16 || viewerSeat < -1 || viewerSeat >= seatCount
            || tileCount % 2 != 0 || tileCount < seatCount * handSize
            || looseCount < 0 || looseCount > tileCount
            || builtSides < 0 || builtSides > allSides
            || builtSides != 0 && !shuffled
            || !manual && (builtSides != allSides || !shuffled || looseCount != 0)
            || markers.dealer() >= seatCount
            || !holdings.isEmpty() && holdings.size() != seatCount
            || centreSticks < 0
            || resolvedProfile != null && resolvedProfile.medium() != PaymentMedium.POINT_STICKS && centreSticks != 0
            || dealWaitTicks < 0 || dealWaitTicks > TableSession.DEAL_TICKS || manual && dealWaitTicks != 0
            || sequence < 0)
            throw new IllegalArgumentException("Invalid free play view");

        boolean allZeroDice = dice.stream().allMatch(value -> value == 0);
        boolean allRolledDice = dice.stream().allMatch(value -> value >= 1 && value <= 6);
        if (!allZeroDice && !allRolledDice
            || (diceHeld || allRolledDice) && builtSides != allSides
            || opened && (builtSides != allSides || !allRolledDice))
            throw new IllegalArgumentException("Invalid free play dice or opening flags");

        int occupiedWall = 0;
        for (int slot = 0; slot < tileCount; slot++) {
            int entry = wall.get(slot);
            if (entry == Tile.ABSENT) continue;
            int side = FreePlayWallLayout.sideOfSlot(seatCount, tileCount, slot);
            if ((builtSides & (1 << side)) == 0)
                throw new IllegalArgumentException("Unbuilt side contains a wall tile");
            if (entry != Tile.HIDDEN) Tile.physicalId(entry);
            occupiedWall++;
        }

        if (!opened) {
            if (headSlot != -1 || tailSlot != -1 || lastDiscard != -1)
                throw new IllegalArgumentException("Unopened free play wall cannot expose head, tail or discard");
        } else if (occupiedWall == 0) {
            if (headSlot != -1 || tailSlot != -1)
                throw new IllegalArgumentException("Empty free play wall cannot expose head or tail");
        } else {
            if (headSlot < 0 || headSlot >= tileCount || tailSlot < 0 || tailSlot >= tileCount
                || wall.get(headSlot) == Tile.ABSENT || wall.get(tailSlot) == Tile.ABSENT)
                throw new IllegalArgumentException("Invalid free play head or tail slot");
        }

        if (proposal != null && (proposal.proposer() >= seatCount
            || proposal.requiredVoters().stream().anyMatch(voter -> voter >= seatCount || voter == proposal.proposer())))
            throw new IllegalArgumentException("Invalid free play proposal");

        var seenIndices = new HashSet<Integer>();
        int seatTileCount = 0;
        boolean foundLastDiscard = lastDiscard == -1;
        for (int seat = 0; seat < seatCount; seat++) {
            var player = seats.get(seat);
            if (!opened && (player.handCount() != 0 || !player.hand().isEmpty() || player.revealed()
                || !player.river().isEmpty() || !player.melds().isEmpty() || !player.flowers().isEmpty()))
                throw new IllegalArgumentException("Unopened free play table cannot hold seat tiles");
            boolean handVisible = seat == viewerSeat || player.revealed();
            if (handVisible) {
                if (player.hand().size() != player.handCount())
                    throw new IllegalArgumentException("Visible hand count mismatch");
                for (var tile : player.hand()) {
                    if (tile.index() >= tileCount || !seenIndices.add(tile.index())
                        || tile.sourceSeat() >= seatCount || tile.sourceSeat() == seat
                        || seat != viewerSeat && tile.sourceSeat() != -1)
                        throw new IllegalArgumentException("Invalid visible hand tile");
                }
            } else if (!player.hand().isEmpty()) {
                throw new IllegalArgumentException("Concealed hand leaked tile entries");
            }
            seatTileCount += player.handCount();

            for (var discard : player.river()) {
                if (discard.index() >= tileCount || !seenIndices.add(discard.index()))
                    throw new IllegalArgumentException("Invalid river tile");
            }
            if (lastDiscard >= 0 && !player.river().isEmpty()
                && player.river().get(player.river().size() - 1).index() == lastDiscard) {
                foundLastDiscard = true;
            }
            seatTileCount += player.river().size();

            for (var meld : player.melds()) {
                for (var tile : meld.tiles()) {
                    boolean visible = seat == viewerSeat || player.revealed() || tile.faceUp();
                    if (visible) {
                        if (tile.tile() == Tile.HIDDEN || tile.index() < 0 || tile.index() >= tileCount
                            || !seenIndices.add(tile.index())
                            || tile.sourceSeat() >= seatCount || tile.sourceSeat() == seat)
                            throw new IllegalArgumentException("Invalid visible meld tile");
                    } else if (tile.tile() != Tile.HIDDEN || tile.index() != -1 || tile.faceUp() || tile.sourceSeat() != -1) {
                        throw new IllegalArgumentException("Concealed meld tile leaked information");
                    }
                }
                seatTileCount += meld.tiles().size();
            }

            for (var flower : player.flowers()) {
                if (flower.index() >= tileCount || !seenIndices.add(flower.index())
                    || resolvedProfile != null && !FreePlayTable.canExposeTile(resolvedProfile, flower.tile())
                    || resolvedProfile == null && seatCount != 3 && !Tile.isFlower(flower.tile()))
                    throw new IllegalArgumentException("Invalid flower tile");
            }
            seatTileCount += player.flowers().size();
        }
        if (!foundLastDiscard || looseCount + occupiedWall + seatTileCount != tileCount)
            throw new IllegalArgumentException("Inconsistent free play tile accounting");
    }

    public record HandTile(int index, int tile, int sourceSeat) {
        public HandTile {
            if (index < 0 || sourceSeat < -1 || sourceSeat > 3)
                throw new IllegalArgumentException("Invalid free play hand tile");
            Tile.physicalId(tile);
        }
    }

    public record RiverTile(int index, int tile, boolean sideways) {
        public RiverTile {
            if (index < 0) throw new IllegalArgumentException("Invalid free play river tile");
            Tile.physicalId(tile);
        }
    }

    public record MeldTile(int index, int tile, boolean faceUp, int sourceSeat, boolean added) {
        public MeldTile {
            if (tile == Tile.HIDDEN) {
                if (index != -1 || faceUp || sourceSeat != -1)
                    throw new IllegalArgumentException("Invalid hidden free play meld tile");
            } else {
                if (index < 0 || sourceSeat < -1 || sourceSeat > 3)
                    throw new IllegalArgumentException("Invalid free play meld tile");
                Tile.physicalId(tile);
            }
        }
    }

    public record Meld(List<MeldTile> tiles) {
        public Meld {
            tiles = List.copyOf(Objects.requireNonNull(tiles));
            if (tiles.size() < 2 || tiles.size() > 4)
                throw new IllegalArgumentException("Invalid free play meld size");
        }
    }

    public record Flower(int index, int tile) {
        public Flower {
            if (index < 0 || !Tile.isFlower(tile) && Tile.kind(tile) != Tile.NORTH)
                throw new IllegalArgumentException("Invalid free play flower tile");
        }
    }

    public record Seat(int handCount, List<HandTile> hand, boolean revealed,
                       List<RiverTile> river, List<Meld> melds, List<Flower> flowers) {
        public Seat {
            hand = List.copyOf(Objects.requireNonNull(hand));
            river = List.copyOf(Objects.requireNonNull(river));
            melds = List.copyOf(Objects.requireNonNull(melds));
            flowers = List.copyOf(Objects.requireNonNull(flowers));
            if (handCount < 0) throw new IllegalArgumentException("Invalid free play hand count");
        }
    }

    public record Markers(int dealer, int roundWind, int repeatCount) {
        public Markers {
            if (dealer < 0 || dealer > 3 || roundWind < 0 || roundWind > 3 || repeatCount < 0 || repeatCount > 99)
                throw new IllegalArgumentException("Invalid free play markers");
        }
    }

    public record Proposal(int id, FreePlayAction.ProposalType type, int proposer,
                           List<Integer> requiredVoters, List<Integer> agreedVoters, int secondsLeft) {
        public Proposal {
            Objects.requireNonNull(type);
            requiredVoters = List.copyOf(Objects.requireNonNull(requiredVoters));
            agreedVoters = List.copyOf(Objects.requireNonNull(agreedVoters));
            var requiredSet = new HashSet<>(requiredVoters);
            var agreedSet = new HashSet<>(agreedVoters);
            if (id < 1 || proposer < 0 || proposer > 3
                || requiredVoters.isEmpty() || requiredSet.size() != requiredVoters.size()
                || requiredVoters.stream().anyMatch(voter -> voter < 0 || voter > 3 || voter == proposer)
                || agreedSet.size() != agreedVoters.size() || !requiredSet.containsAll(agreedSet)
                || agreedVoters.size() >= requiredVoters.size()
                || secondsLeft < 1 || secondsLeft > ExitVote.DURATION_TICKS / 20)
                throw new IllegalArgumentException("Invalid free play proposal");
        }
    }

    static FreePlayView project(FreePlayProfile profile, int tileSet, boolean manual, FreePlayTable table, int viewerSeat,
                                Proposal proposal, boolean canUndo, List<Long> holdings, int centreSticks,
                                int dealWaitTicks) {
        int seatCount = profile.seats();
        var seats = new ArrayList<Seat>(seatCount);
        for (int seat = 0; seat < seatCount; seat++) {
            boolean revealed = table.revealed(seat);
            boolean handVisible = seat == viewerSeat || revealed;
            var rawHand = table.hand(seat);
            var hand = new ArrayList<HandTile>(handVisible ? rawHand.size() : 0);
            if (handVisible) {
                for (var entry : rawHand) {
                    hand.add(new HandTile(entry.index(), table.identity(entry.index()),
                        seat == viewerSeat ? entry.sourceSeat() : -1));
                }
            }
            var river = new ArrayList<RiverTile>();
            for (var entry : table.river(seat)) {
                river.add(new RiverTile(entry.index(), table.identity(entry.index()), entry.sideways()));
            }
            var melds = new ArrayList<Meld>();
            for (var rawMeld : table.melds(seat)) {
                var tiles = new ArrayList<MeldTile>(rawMeld.size());
                for (var entry : rawMeld) {
                    boolean visible = seat == viewerSeat || revealed || entry.faceUp();
                    if (visible) {
                        tiles.add(new MeldTile(entry.index(), table.identity(entry.index()),
                            entry.faceUp(), entry.sourceSeat(), entry.added()));
                    } else {
                        tiles.add(new MeldTile(-1, Tile.HIDDEN, false, -1, entry.added()));
                    }
                }
                melds.add(new Meld(tiles));
            }
            var flowers = new ArrayList<Flower>();
            for (int index : table.flowers(seat)) {
                flowers.add(new Flower(index, table.identity(index)));
            }
            seats.add(new Seat(rawHand.size(), hand, revealed, river, melds, flowers));
        }
        return new FreePlayView(profile.id(), tileSet, seatCount, manual, profile.dice(), profile.handSize(),
            viewerSeat, table.looseCount(), table.publicWall(), table.headSlot(), table.tailSlot(),
            seats, table.lastDiscard(), table.dice(), table.diceHeld(),
            table.builtSides(), table.shuffled(), table.opened(), table.markers(),
            proposal, canUndo, holdings, centreSticks, dealWaitTicks, table.sequence());
    }
}
