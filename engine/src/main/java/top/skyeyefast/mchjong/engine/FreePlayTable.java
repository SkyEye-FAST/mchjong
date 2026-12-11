package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

/** Mutable physical table state for free play: tracks tile locations, faces, dice, opening and markers. */
final class FreePlayTable {
    private final FreePlayProfile profile;
    private final int seatCount;
    private final int tileCount;
    private final int allSides;
    private final int[] identities;
    private final List<Integer> loose;
    private final int[] wallTile;
    private final boolean[] wallFaceUp;
    private final List<List<FreePlayTableState.HandTile>> hands;
    private final List<List<FreePlayTableState.RiverTile>> rivers;
    private final List<List<List<FreePlayTableState.MeldTile>>> melds;
    private final List<List<Integer>> flowers;
    private final boolean[] revealed;
    private int builtSides;
    private boolean shuffled;
    private final int[] dice;
    private boolean diceHeld;
    private int openSide = -1;
    private int openStack = -1;
    private int lastDiscard = -1;
    private int dealer;
    private int roundWind;
    private int repeatCount;
    private long sequence;

    private FreePlayTable(FreePlayProfile profile, int tileCount) {
        this.profile = profile;
        this.seatCount = profile.seats();
        this.tileCount = tileCount;
        this.allSides = (1 << seatCount) - 1;
        this.identities = new int[tileCount];
        this.loose = new ArrayList<>(tileCount);
        this.wallTile = new int[tileCount];
        Arrays.fill(this.wallTile, -1);
        this.wallFaceUp = new boolean[tileCount];
        this.hands = new ArrayList<>(seatCount);
        this.rivers = new ArrayList<>(seatCount);
        this.melds = new ArrayList<>(seatCount);
        this.flowers = new ArrayList<>(seatCount);
        for (int seat = 0; seat < seatCount; seat++) {
            hands.add(new ArrayList<>());
            rivers.add(new ArrayList<>());
            melds.add(new ArrayList<>());
            flowers.add(new ArrayList<>());
        }
        this.revealed = new boolean[seatCount];
        this.dice = new int[profile.dice()];
    }

    static FreePlayTable create(FreePlayProfile profile, List<Integer> stock, boolean manual, Random random) {
        var table = new FreePlayTable(profile, stock.size());
        table.resetTiles(stock, manual, random);
        return table;
    }

    static FreePlayTable restore(FreePlayProfile profile, List<Integer> tiles, boolean manual, FreePlayTableState state) {
        validateState(profile, tiles, manual, state);
        var table = new FreePlayTable(profile, tiles.size());
        for (int i = 0; i < table.tileCount; i++) {
            table.identities[i] = state.identities().get(i);
            var slot = state.wall().get(i);
            table.wallTile[i] = slot.tile();
            table.wallFaceUp[i] = slot.faceUp();
        }
        table.loose.addAll(state.loose());
        for (int seat = 0; seat < table.seatCount; seat++) {
            var savedSeat = state.seats().get(seat);
            table.hands.get(seat).addAll(savedSeat.hand());
            table.rivers.get(seat).addAll(savedSeat.river());
            for (var meld : savedSeat.melds()) table.melds.get(seat).add(new ArrayList<>(meld.tiles()));
            table.flowers.get(seat).addAll(savedSeat.flowers());
            table.revealed[seat] = savedSeat.revealed();
        }
        table.builtSides = state.builtSides();
        table.shuffled = state.shuffled();
        for (int i = 0; i < table.dice.length; i++) table.dice[i] = state.dice().get(i);
        table.diceHeld = state.diceHeld();
        table.openSide = state.openSide();
        table.openStack = state.openStack();
        table.lastDiscard = state.lastDiscard();
        table.dealer = state.markers().dealer();
        table.roundWind = state.markers().roundWind();
        table.repeatCount = state.markers().repeatCount();
        table.sequence = state.sequence();
        return table;
    }

    static void validateState(FreePlayProfile profile, List<Integer> tiles, boolean manual, FreePlayTableState state) {
        int seatCount = profile.seats();
        int tileCount = tiles.size();
        int allSides = (1 << seatCount) - 1;
        if (state.seats().size() != seatCount || state.wall().size() != tileCount
            || state.identities().size() != tileCount || state.dice().size() != profile.dice()
            || !FreePlaySession.matchesStock(state.identities(), tiles)
            || state.builtSides() < 0 || state.builtSides() > allSides
            || state.markers().dealer() >= seatCount)
            throw new IllegalArgumentException("Free play table state does not match its profile");

        boolean allZeroDice = state.dice().stream().allMatch(v -> v == 0);
        boolean allRolledDice = state.dice().stream().allMatch(v -> v >= 1 && v <= 6);
        boolean allBuilt = state.builtSides() == allSides;
        boolean opened = state.openSide() >= 0;
        if (!allZeroDice && !allRolledDice
            || state.builtSides() != 0 && !state.shuffled()
            || !manual && (!allBuilt || !state.shuffled() || !state.loose().isEmpty())
            || (state.diceHeld() || allRolledDice) && !allBuilt
            || opened && (!allBuilt || !allRolledDice))
            throw new IllegalArgumentException("Inconsistent free play table flags");

        if (opened) {
            if (state.openSide() >= seatCount
                || state.openStack() < 0
                || state.openStack() >= FreePlayWallLayout.stacks(seatCount, tileCount, state.openSide())
                || !state.loose().isEmpty())
                throw new IllegalArgumentException("Invalid free play wall opening");
            int[] stackSlots = FreePlayWallLayout.drawOrderStackSlots(seatCount, tileCount, state.openSide(), state.openStack());
            int first = -1, last = -1;
            for (int i = 0; i < stackSlots.length; i++) {
                boolean hasUpper = state.wall().get(stackSlots[i]).tile() >= 0;
                boolean hasLower = state.wall().get(stackSlots[i] + 1).tile() >= 0;
                if (hasUpper && !hasLower)
                    throw new IllegalArgumentException("Upper wall tile cannot sit on an empty lower slot");
                if (hasLower) {
                    if (first < 0) first = i;
                    last = i;
                }
            }
            if (first >= 0) {
                for (int i = first + 1; i < last; i++) {
                    if (state.wall().get(stackSlots[i]).tile() < 0 || state.wall().get(stackSlots[i] + 1).tile() < 0)
                        throw new IllegalArgumentException("Free play wall contains an interior gap");
                }
            }
        } else {
            if (state.lastDiscard() != -1)
                throw new IllegalArgumentException("Unopened free play table cannot have a last discard");
            int expectedLoose = 0;
            for (int slot = 0; slot < tileCount; slot++) {
                int side = FreePlayWallLayout.sideOfSlot(seatCount, tileCount, slot);
                boolean built = (state.builtSides() & (1 << side)) != 0;
                boolean occupied = state.wall().get(slot).tile() >= 0;
                if (built != occupied)
                    throw new IllegalArgumentException("Unopened wall occupancy disagrees with built sides");
                if (!built) expectedLoose++;
            }
            if (state.loose().size() != expectedLoose)
                throw new IllegalArgumentException("Loose tile count disagrees with unbuilt wall sides");
        }

        var seen = new boolean[tileCount];
        for (int index : state.loose()) markSeen(seen, index);
        for (var slot : state.wall()) if (slot.tile() >= 0) markSeen(seen, slot.tile());
        boolean foundLastDiscard = state.lastDiscard() == -1;
        for (int seat = 0; seat < seatCount; seat++) {
            var player = state.seats().get(seat);
            if (!opened && (!player.hand().isEmpty() || !player.river().isEmpty()
                || !player.melds().isEmpty() || !player.flowers().isEmpty() || player.revealed()))
                throw new IllegalArgumentException("Unopened free play table cannot contain seat state");
            for (var handTile : player.hand()) {
                markSeen(seen, handTile.index());
                if (handTile.sourceSeat() >= seatCount || handTile.sourceSeat() == seat)
                    throw new IllegalArgumentException("Invalid hand tile source seat");
            }
            for (var riverTile : player.river()) markSeen(seen, riverTile.index());
            if (state.lastDiscard() >= 0 && !player.river().isEmpty()
                && player.river().get(player.river().size() - 1).index() == state.lastDiscard()) {
                foundLastDiscard = true;
            }
            for (var meld : player.melds()) {
                for (var meldTile : meld.tiles()) {
                    markSeen(seen, meldTile.index());
                    if (meldTile.sourceSeat() >= seatCount || meldTile.sourceSeat() == seat)
                        throw new IllegalArgumentException("Invalid meld tile source seat");
                }
            }
            for (int flowerIndex : player.flowers()) {
                markSeen(seen, flowerIndex);
                if (!canExposeTile(profile, state.identities().get(flowerIndex)))
                    throw new IllegalArgumentException("Invalid tile in free play flower area");
            }
        }
        if (!foundLastDiscard) throw new IllegalArgumentException("Last discard is not at the end of any river");
        for (boolean present : seen) {
            if (!present) throw new IllegalArgumentException("Missing physical tile index in free play table state");
        }
    }

    private static void markSeen(boolean[] seen, int index) {
        if (index < 0 || index >= seen.length || seen[index])
            throw new IllegalArgumentException("Invalid or duplicate tile index: " + index);
        seen[index] = true;
    }

    FreePlayTableState save() {
        var savedIdentities = new ArrayList<Integer>(tileCount);
        var savedWall = new ArrayList<FreePlayTableState.WallSlot>(tileCount);
        for (int i = 0; i < tileCount; i++) {
            savedIdentities.add(identities[i]);
            savedWall.add(new FreePlayTableState.WallSlot(wallTile[i], wallFaceUp[i]));
        }
        var savedSeats = new ArrayList<FreePlayTableState.Seat>(seatCount);
        for (int seat = 0; seat < seatCount; seat++) {
            var savedMelds = new ArrayList<FreePlayTableState.Meld>(melds.get(seat).size());
            for (var meld : melds.get(seat)) savedMelds.add(new FreePlayTableState.Meld(meld));
            savedSeats.add(new FreePlayTableState.Seat(hands.get(seat), rivers.get(seat), savedMelds,
                flowers.get(seat), revealed[seat]));
        }
        return new FreePlayTableState(savedIdentities, loose, savedWall, savedSeats, builtSides, shuffled,
            dice(), diceHeld, openSide, openStack, lastDiscard, markers(), sequence);
    }

    private void resetTiles(List<Integer> stock, boolean manual, Random random) {
        permuteIdentities(stock, random);
        loose.clear();
        Arrays.fill(wallTile, -1);
        Arrays.fill(wallFaceUp, false);
        for (int seat = 0; seat < seatCount; seat++) {
            hands.get(seat).clear();
            rivers.get(seat).clear();
            melds.get(seat).clear();
            flowers.get(seat).clear();
            revealed[seat] = false;
        }
        Arrays.fill(dice, 0);
        diceHeld = false;
        openSide = -1;
        openStack = -1;
        lastDiscard = -1;
        if (manual) {
            for (int i = 0; i < tileCount; i++) loose.add(i);
            builtSides = 0;
            shuffled = false;
        } else {
            for (int slot = 0; slot < tileCount; slot++) wallTile[slot] = slot;
            builtSides = allSides;
            shuffled = true;
        }
    }

    private void permuteIdentities(List<Integer> stock, Random random) {
        var copy = new ArrayList<>(stock);
        Collections.shuffle(copy, random);
        for (int i = 0; i < tileCount; i++) identities[i] = copy.get(i);
    }

    void collect(List<Integer> stock, boolean manual, Random random) {
        resetTiles(stock, manual, random);
        sequence++;
    }

    long sequence() { return sequence; }

    void advanceSequence(long next) { sequence = Math.max(sequence, next); }

    int identity(int index) { return identities[index]; }
    int looseCount() { return loose.size(); }
    boolean allLoose() { return loose.size() == tileCount; }
    int builtSides() { return builtSides; }
    boolean shuffled() { return shuffled; }
    boolean diceHeld() { return diceHeld; }
    boolean diceRolled() { return dice[0] != 0; }
    boolean opened() { return openSide >= 0; }
    int lastDiscard() { return lastDiscard; }
    int dealer() { return dealer; }
    boolean revealed(int seat) { return revealed[seat]; }
    List<FreePlayTableState.HandTile> hand(int seat) { return hands.get(seat); }
    List<FreePlayTableState.RiverTile> river(int seat) { return rivers.get(seat); }
    List<List<FreePlayTableState.MeldTile>> melds(int seat) { return melds.get(seat); }
    List<Integer> flowers(int seat) { return flowers.get(seat); }
    FreePlayView.Markers markers() { return new FreePlayView.Markers(dealer, roundWind, repeatCount); }

    List<Integer> dice() {
        var list = new ArrayList<Integer>(dice.length);
        for (int value : dice) list.add(value);
        return list;
    }

    int wallRemaining() {
        int count = 0;
        for (int tile : wallTile) if (tile >= 0) count++;
        return count;
    }

    List<Integer> publicWall() {
        var view = new ArrayList<Integer>(tileCount);
        for (int slot = 0; slot < tileCount; slot++) {
            int tile = wallTile[slot];
            if (tile < 0) view.add(Tile.ABSENT);
            else view.add(wallFaceUp[slot] ? identities[tile] : Tile.HIDDEN);
        }
        return view;
    }

    int headSlot() {
        if (!opened()) return -1;
        int[] stackSlots = FreePlayWallLayout.drawOrderStackSlots(seatCount, tileCount, openSide, openStack);
        for (int upper : stackSlots) {
            if (wallTile[upper] >= 0) return upper;
            if (wallTile[upper + 1] >= 0) return upper + 1;
        }
        return -1;
    }

    int tailSlot() {
        if (!opened()) return -1;
        int[] stackSlots = FreePlayWallLayout.drawOrderStackSlots(seatCount, tileCount, openSide, openStack);
        for (int i = stackSlots.length - 1; i >= 0; i--) {
            int upper = stackSlots[i];
            if (wallTile[upper] >= 0) return upper;
            if (wallTile[upper + 1] >= 0) return upper + 1;
        }
        return -1;
    }

    private int takeWallSlot(int slot) {
        int tile = wallTile[slot];
        if (tile < 0) throw new IllegalStateException("Wall slot is empty");
        wallTile[slot] = -1;
        wallFaceUp[slot] = false;
        return tile;
    }

    private void drawHeadToHand(int seat) {
        int slot = headSlot();
        int tile = takeWallSlot(slot);
        hands.get(seat).add(new FreePlayTableState.HandTile(tile, -1));
    }

    private void drawTailToHand(int seat) {
        int slot = tailSlot();
        int tile = takeWallSlot(slot);
        hands.get(seat).add(new FreePlayTableState.HandTile(tile, -1));
    }

    /** Validates and applies a table action (everything except PROPOSE and ANSWER). */
    boolean apply(int actor, FreePlayAction action, List<Integer> stock, Random random) {
        var args = action.arguments();
        boolean applied = switch (action.type()) {
            case SHUFFLE -> {
                if (!args.isEmpty() || !allLoose()) yield false;
                permuteIdentities(stock, random);
                shuffled = true;
                yield true;
            }
            case BUILD_WALL -> {
                if (args.size() != 1 || !shuffled) yield false;
                int side = args.get(0);
                if (side < 0 || side >= seatCount || (builtSides & (1 << side)) != 0) yield false;
                int start = FreePlayWallLayout.sideOffset(seatCount, tileCount, side);
                int count = FreePlayWallLayout.stacks(seatCount, tileCount, side) * 2;
                for (int offset = 0; offset < count; offset++) {
                    int tile = loose.remove(loose.size() - 1);
                    wallTile[start + offset] = tile;
                    wallFaceUp[start + offset] = false;
                }
                builtSides |= 1 << side;
                yield true;
            }
            case PICK_UP_DICE -> {
                if (!args.isEmpty() || builtSides != allSides || diceHeld) yield false;
                diceHeld = true;
                yield true;
            }
            case ROLL_DICE -> {
                if (!args.isEmpty() || !diceHeld) yield false;
                for (int i = 0; i < dice.length; i++) dice[i] = random.nextInt(6) + 1;
                diceHeld = false;
                yield true;
            }
            case OPEN_WALL -> {
                if (args.size() != 2 || !diceRolled() || opened()) yield false;
                int side = args.get(0);
                int stack = args.get(1);
                if (side < 0 || side >= seatCount || stack < 0
                    || stack >= FreePlayWallLayout.stacks(seatCount, tileCount, side)) yield false;
                openSide = side;
                openStack = stack;
                yield true;
            }
            case DEAL -> {
                if (!args.isEmpty() || !opened() || !allSeatAreasEmpty()
                    || wallRemaining() < seatCount * profile.handSize()) yield false;
                int handSize = profile.handSize();
                int fullRounds = handSize / 4;
                for (int round = 0; round < fullRounds; round++) {
                    for (int offset = 0; offset < seatCount; offset++) {
                        int target = (dealer + offset) % seatCount;
                        for (int k = 0; k < 4; k++) drawHeadToHand(target);
                    }
                }
                int remainder = handSize % 4;
                for (int round = 0; round < remainder; round++) {
                    for (int offset = 0; offset < seatCount; offset++) {
                        int target = (dealer + offset) % seatCount;
                        drawHeadToHand(target);
                    }
                }
                yield true;
            }
            case TAKE_BLOCK -> {
                if (!args.isEmpty() || !opened() || wallRemaining() < 4) yield false;
                for (int k = 0; k < 4; k++) drawHeadToHand(actor);
                yield true;
            }
            case DRAW -> {
                if (!args.isEmpty() || !opened() || headSlot() < 0) yield false;
                drawHeadToHand(actor);
                yield true;
            }
            case DRAW_TAIL -> {
                if (!args.isEmpty() || !opened() || tailSlot() < 0) yield false;
                drawTailToHand(actor);
                yield true;
            }
            case FLIP -> {
                if (args.size() != 1) yield false;
                int slot = args.get(0);
                if (slot < 0 || slot >= tileCount || wallTile[slot] < 0) yield false;
                wallFaceUp[slot] = !wallFaceUp[slot];
                yield true;
            }
            case DISCARD -> {
                if (args.size() != 2) yield false;
                int tile = args.get(0);
                int sideways = args.get(1);
                if (sideways != 0 && sideways != 1) yield false;
                int pos = findInHand(actor, tile);
                if (pos < 0) yield false;
                hands.get(actor).remove(pos);
                rivers.get(actor).add(new FreePlayTableState.RiverTile(tile, sideways == 1));
                lastDiscard = tile;
                yield true;
            }
            case TAKE_DISCARD -> {
                if (args.size() != 1) yield false;
                int tile = args.get(0);
                if (lastDiscard < 0 || tile != lastDiscard) yield false;
                int discarder = findLastDiscardSeat(tile);
                if (discarder < 0 || discarder == actor) yield false;
                var river = rivers.get(discarder);
                river.remove(river.size() - 1);
                hands.get(actor).add(new FreePlayTableState.HandTile(tile, discarder));
                lastDiscard = -1;
                yield true;
            }
            case MELD -> {
                if (args.size() < 2 || args.size() > 4) yield false;
                var picked = pickDistinctHandTiles(actor, args);
                if (picked == null) yield false;
                removeFromHand(actor, args);
                var meldTiles = new ArrayList<FreePlayTableState.MeldTile>(picked.size());
                for (var entry : picked) {
                    meldTiles.add(new FreePlayTableState.MeldTile(entry.index(), true, entry.sourceSeat(), false));
                }
                melds.get(actor).add(meldTiles);
                yield true;
            }
            case CONCEALED_KAN -> {
                if (args.size() != 4) yield false;
                var picked = pickDistinctHandTiles(actor, args);
                if (picked == null) yield false;
                removeFromHand(actor, args);
                var meldTiles = new ArrayList<FreePlayTableState.MeldTile>(4);
                boolean endsDown = profile.closedKanEndsDown();
                for (int i = 0; i < 4; i++) {
                    boolean faceUp = endsDown && (i == 1 || i == 2);
                    meldTiles.add(new FreePlayTableState.MeldTile(picked.get(i).index(), faceUp, -1, false));
                }
                melds.get(actor).add(meldTiles);
                yield true;
            }
            case ADD_TO_MELD -> {
                if (args.size() != 2) yield false;
                int tile = args.get(0);
                int meldIndex = args.get(1);
                if (meldIndex < 0 || meldIndex >= melds.get(actor).size()) yield false;
                var targetMeld = melds.get(actor).get(meldIndex);
                if (targetMeld.size() >= 4) yield false;
                int pos = findInHand(actor, tile);
                if (pos < 0) yield false;
                var handTile = hands.get(actor).remove(pos);
                targetMeld.add(new FreePlayTableState.MeldTile(tile, true, handTile.sourceSeat(), true));
                yield true;
            }
            case FLOWER -> {
                if (args.size() != 1) yield false;
                int tile = args.get(0);
                int pos = findInHand(actor, tile);
                if (pos < 0 || !canExposeTile(profile, identities[tile])) yield false;
                hands.get(actor).remove(pos);
                flowers.get(actor).add(tile);
                yield true;
            }
            case REVEAL -> {
                if (args.size() != 1) yield false;
                int flag = args.get(0);
                if (flag != 0 && flag != 1) yield false;
                boolean target = flag == 1;
                if (target && hands.get(actor).isEmpty() || revealed[actor] == target) yield false;
                revealed[actor] = target;
                yield true;
            }
            case SET_DEALER -> {
                if (args.size() != 1) yield false;
                int target = args.get(0);
                if (target < 0 || target >= seatCount || target == dealer) yield false;
                dealer = target;
                yield true;
            }
            case NEXT_ROUND_WIND -> {
                if (!args.isEmpty()) yield false;
                roundWind = (roundWind + 1) % 4;
                yield true;
            }
            case REPEAT_COUNT -> {
                if (args.size() != 1) yield false;
                int delta = args.get(0);
                if (delta != 1 && delta != -1) yield false;
                int next = repeatCount + delta;
                if (next < 0 || next > 99) yield false;
                repeatCount = next;
                yield true;
            }
            case PROPOSE, ANSWER -> false;
        };
        if (applied) sequence++;
        return applied;
    }

    static boolean canExposeTile(FreePlayProfile profile, int tile) {
        return profile.variant() == MahjongVariant.RIICHI && profile.seats() == 3
            ? !Tile.isFlower(tile) && Tile.kind(tile) == Tile.NORTH
            : Tile.isFlower(tile);
    }

    private boolean allSeatAreasEmpty() {
        for (int seat = 0; seat < seatCount; seat++) {
            if (!hands.get(seat).isEmpty() || !rivers.get(seat).isEmpty()
                || !melds.get(seat).isEmpty() || !flowers.get(seat).isEmpty()) return false;
        }
        return true;
    }

    private int findInHand(int seat, int tileIndex) {
        var hand = hands.get(seat);
        for (int i = 0; i < hand.size(); i++) if (hand.get(i).index() == tileIndex) return i;
        return -1;
    }

    private List<FreePlayTableState.HandTile> pickDistinctHandTiles(int seat, List<Integer> indices) {
        var seen = new HashSet<Integer>(indices.size());
        var picked = new ArrayList<FreePlayTableState.HandTile>(indices.size());
        var hand = hands.get(seat);
        for (int tileIndex : indices) {
            if (!seen.add(tileIndex)) return null;
            int pos = findInHand(seat, tileIndex);
            if (pos < 0) return null;
            picked.add(hand.get(pos));
        }
        return picked;
    }

    private void removeFromHand(int seat, List<Integer> indices) {
        var toRemove = new HashSet<>(indices);
        hands.get(seat).removeIf(entry -> toRemove.contains(entry.index()));
    }

    private int findLastDiscardSeat(int tileIndex) {
        for (int seat = 0; seat < seatCount; seat++) {
            var river = rivers.get(seat);
            if (!river.isEmpty() && river.get(river.size() - 1).index() == tileIndex) return seat;
        }
        return -1;
    }
}
