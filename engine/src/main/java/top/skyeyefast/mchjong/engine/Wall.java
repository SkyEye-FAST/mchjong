package top.skyeyefast.mchjong.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.IntSupplier;

/** The dead wall grows into the live wall after each replacement draw. */
final class Wall {
    List<Integer> tiles;
    List<Integer> initialTiles = List.of();
    List<Integer> replacements = new ArrayList<>();
    List<Integer> dora = new ArrayList<>();
    List<Integer> ura = new ArrayList<>();
    int cursor;
    int liveEnd;
    int replacementIndex;
    int revealed = 1;
    int pendingIndicators;
    int breakOffset;
    long openingSeed;
    int diceOne, diceTwo;
    private boolean hole;
    private IntSupplier holeRemaining;

    record Saved(List<Integer> tiles, List<Integer> initialTiles, List<Integer> replacements, List<Integer> dora, List<Integer> ura,
                 int cursor, int liveEnd, int replacementIndex, int revealed, int pendingIndicators,
                 int breakOffset, long openingSeed, int diceOne, int diceTwo) {
        Saved {
            tiles = List.copyOf(tiles);
            initialTiles = initialTiles == null ? List.of() : List.copyOf(initialTiles);
            replacements = List.copyOf(replacements);
            dora = List.copyOf(dora);
            ura = List.copyOf(ura);
        }
    }

    private Wall() {}

    Saved save() {
        return new Saved(tiles, initialTiles, replacements, dora, ura, cursor, liveEnd, replacementIndex,
            revealed, pendingIndicators, breakOffset, openingSeed, diceOne, diceTwo);
    }

    static Wall restore(Saved saved) {
        var wall = new Wall();
        wall.tiles = new ArrayList<>(saved.tiles());
        wall.initialTiles = new ArrayList<>(saved.initialTiles());
        wall.replacements = new ArrayList<>(saved.replacements());
        wall.dora = new ArrayList<>(saved.dora());
        wall.ura = new ArrayList<>(saved.ura());
        wall.cursor = saved.cursor();
        wall.liveEnd = saved.liveEnd();
        wall.replacementIndex = saved.replacementIndex();
        wall.revealed = saved.revealed();
        wall.pendingIndicators = saved.pendingIndicators();
        wall.breakOffset = saved.breakOffset();
        wall.openingSeed = saved.openingSeed();
        wall.diceOne = saved.diceOne();
        wall.diceTwo = saved.diceTwo();
        if (wall.cursor < 0 || wall.liveEnd < wall.cursor || wall.liveEnd > wall.tiles.size() - 14
            || wall.replacementIndex < 0 || wall.replacementIndex > wall.replacements.size()
            || wall.revealed < 1 || wall.revealed > 5 || wall.pendingIndicators < 0
            || wall.pendingIndicators + wall.revealed > 5 || wall.dora.size() != 5 || wall.ura.size() != 5
            || !wall.initialTiles.isEmpty() && (!Tile.validSet(wall.initialTiles) || wall.initialTiles.size() != wall.tiles.size())
            || wall.diceOne < 0 || wall.diceOne > 6 || wall.diceTwo < 0 || wall.diceTwo > 6)
            throw new IllegalArgumentException("Invalid Riichi wall state");
        return wall;
    }

    Wall(RiichiRules rules, long seed, int dealer) {
        this(rules, seed, dealer, Tile.set(rules.sanma(), rules.redFives()));
    }

    Wall(RiichiRules rules, long seed, int dealer, List<Integer> supplied) {
        this(rules, seed, dealer, supplied, true);
    }

    Wall(RiichiRules rules, long seed, int dealer, List<Integer> supplied, boolean open) {
        if (!Tile.validSet(supplied) || supplied.size() != (rules.sanma() ? 108 : 136) || !rules.allows(RedFives.of(supplied)))
            throw new IllegalArgumentException("A wall requires one complete supplied set");
        tiles = new ArrayList<>(supplied);
        hole = rules.holeWall();
        var random = new Random(seed);
        Collections.shuffle(tiles, random);
        captureInitial();
        liveEnd = tiles.size() - 14;
        openingSeed = random.nextLong();
        if (open) open(rules, dealer);
        int end = tiles.size();
        // Four replacement tiles sit at the far end. Extra three-player draws use
        // tiles that have since joined the dead wall from the live-wall edge.
        for (int i = 0; i < rules.replacementCapacity(); i++)
            replacements.add(i < 4 ? end - 1 - i : end - 11 - i);
        for (int i = 0; i < 5; i++) {
            dora.add(end - 5 - i * 2);
            ura.add(end - 6 - i * 2);
        }
        // Replacement slots never overlap the indicator stacks.
    }

    void attach(RiichiGame game) {
        hole = game.rules.holeWall();
        holeRemaining = hole ? game::holeRemaining : null;
    }

    int remaining() {
        int live = Math.max(0, liveEnd - cursor);
        return holeRemaining == null ? live : Math.min(live, holeRemaining.getAsInt());
    }
    void open(RiichiRules rules, int dealer) {
        if (diceOne != 0 || cursor != 0) throw new IllegalStateException("Wall already opened");
        var random = new Random(openingSeed);
        diceOne = random.nextInt(6) + 1;
        diceTwo = random.nextInt(6) + 1;
        breakOffset = WallLayout.breakOffset(dealer, diceOne + diceTwo, tiles.size(), rules.players());
    }
    int draw() {
        if (remaining() == 0) throw new IllegalStateException("The live wall is empty");
        return take(cursor++);
    }

    boolean canReplace() {
        return remaining() > 0 && replacementIndex < replacements.size()
            && replacements.subList(replacementIndex, replacements.size()).stream().anyMatch(this::usableReplacement);
    }

    private boolean usableReplacement(int slot) {
        return tiles.get(slot) >= 0 && !dora.subList(0, revealed).contains(slot)
            && !ura.subList(0, revealed).contains(slot);
    }

    int nextReplacementSlot() {
        return replacements.subList(replacementIndex, replacements.size()).stream()
            .filter(this::usableReplacement).findFirst().orElseThrow(() -> new IllegalStateException("No replacement draw available"));
    }

    int replace() {
        if (!canReplace()) throw new IllegalStateException("No replacement draw available");
        while (!usableReplacement(replacements.get(replacementIndex))) replacementIndex++;
        int slot = replacements.get(replacementIndex++);
        int tile = take(slot);
        // The last live tile becomes dead in place; the drawn replacement slot stays empty.
        // Moving it into that slot would make the physical wall and the next draw disagree.
        if (!hole) liveEnd--;
        return tile;
    }

    private int take(int index) {
        int tile = tiles.set(index, Tile.ABSENT);
        if (tile < 0) throw new IllegalStateException("A wall tile was drawn twice");
        return tile;
    }

    void reveal() {
        if (revealed >= 5) throw new IllegalStateException("Too many kan indicators");
        revealed++;
    }

    void revealPending() {
        while (pendingIndicators > 0) { reveal(); pendingIndicators--; }
    }

    List<Integer> indicators(boolean includeUra) {
        var result = new ArrayList<Integer>();
        for (int i = 0; i < revealed; i++) {
            result.add(tiles.get(dora.get(i)));
            if (includeUra) result.add(tiles.get(ura.get(i)));
        }
        return result;
    }

    List<Integer> publicTiles(boolean includeUra) {
        var result = new ArrayList<>(Collections.nCopies(tiles.size(), Tile.HIDDEN));
        for (int i = 0; i < tiles.size(); i++) if (tiles.get(i) < 0) result.set(i, Tile.ABSENT);
        for (int i = 0; i < revealed; i++) {
            result.set(dora.get(i), tiles.get(dora.get(i)));
            if (includeUra) result.set(ura.get(i), tiles.get(ura.get(i)));
        }
        return result;
    }

    void captureInitial() { initialTiles = List.copyOf(tiles); }

    ReplayWall replay() {
        if (initialTiles == null || initialTiles.isEmpty()) return null;
        return new ReplayWall(initialTiles, breakOffset, List.copyOf(replacements), List.copyOf(dora), List.copyOf(ura));
    }

    static ReplayWall replay(RiichiRules rules, long seed, int dealer, List<Integer> supplied) {
        Wall wall = new Wall(rules, seed, dealer, supplied, true);
        return new ReplayWall(List.copyOf(wall.tiles), wall.breakOffset, List.copyOf(wall.replacements),
            List.copyOf(wall.dora), List.copyOf(wall.ura));
    }
}
