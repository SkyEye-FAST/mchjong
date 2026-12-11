package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import top.skyeyefast.mchjong.engine.CalculatorImports;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.CalculatorResult;
import top.skyeyefast.mchjong.engine.FreePlayView;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.HongKongDefinition;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.network.CalculatorContext;
import top.skyeyefast.mchjong.network.FreePlayTablePayloads;

/** Builds calculator inputs and table contexts from live free play views. */
final class FreePlayCalculator {
    private static final List<String> WINDS = List.of("east", "south", "west", "north");

    private FreePlayCalculator() {}

    static CalculatorContext context(FreePlayView view) {
        if (view == null || view.viewerSeat() < 0) return new CalculatorContext(null);
        var profile = VariantDefinitions.freePlayProfile(view.profileId()).orElse(null);
        if (profile == null) return new CalculatorContext(null);
        var variant = profile.variant();
        var rules = FreePlayTablePayloads.calculatorRules(profile, view.tileSet());
        if (rules == null || HandCalculators.get(variant).isEmpty()) return new CalculatorContext(null);
        var markers = view.markers();
        int seats = profile.seats();
        int seatWind = Math.floorMod(view.viewerSeat() - markers.dealer(), seats);
        int honba = variant == MahjongVariant.RIICHI || variant == MahjongVariant.TAIWAN ? markers.repeatCount() : 0;
        int deposits = variant == MahjongVariant.RIICHI ? view.centreSticks() : 0;
        var points = CalculatorImports.points(view);
        if (points == null) return new CalculatorContext(null);
        return new CalculatorContext(new CalculatorContext.Table(variant, rules, seatWind, markers.roundWind(),
            honba, deposits, points));
    }

    /**
     * Imports the viewer's hand and melds when they form a valid calculator hand for the profile's variant and rules;
     * returns null otherwise so the caller opens an empty calculator with table context.
     */
    static CalculatorInput importHand(FreePlayView view) {
        if (view == null || view.viewerSeat() < 0) return null;
        var profile = VariantDefinitions.freePlayProfile(view.profileId()).orElse(null);
        if (profile == null) return null;
        var variant = profile.variant();
        var rules = FreePlayTablePayloads.calculatorRules(profile, view.tileSet());
        var calculator = HandCalculators.get(variant).orElse(null);
        if (rules == null || calculator == null) return null;
        var setup = calculator.setup(rules);

        int viewer = view.viewerSeat();
        int seatCount = view.seatCount();
        int dealer = view.markers().dealer();
        var seat = view.seats().get(viewer);
        var rawHand = seat.hand();

        Integer winningFlower = null;
        int ordinaryCount = rawHand.size();
        if (variant == HongKongDefinition.HONG_KONG && ordinaryCount > 0) {
            var last = rawHand.get(ordinaryCount - 1);
            if (Tile.isFlower(last.tile())) {
                if (last.sourceSeat() >= 0 && last.sourceSeat() != viewer) return null;
                winningFlower = last.tile();
                ordinaryCount--;
            }
        }
        var hand = new ArrayList<Integer>(ordinaryCount);
        for (int i = 0; i < ordinaryCount; i++) {
            int tile = rawHand.get(i).tile();
            if (tile < 0 || Tile.isFlower(tile) || !allowedTile(variant, rules, tile)) return null;
            hand.add(tile);
        }

        var melds = new ArrayList<Meld>(seat.melds().size());
        for (var rawMeld : seat.melds()) {
            var converted = convertMeld(rawMeld, viewer, dealer, seatCount, variant, rules);
            if (converted == null) return null;
            melds.add(converted);
        }

        int totalSlots = hand.size() + 3 * melds.size();
        int handSize = profile.handSize();
        int maxMelds = handSize / 3;
        if (totalSlots == 0 && seat.flowers().isEmpty() && winningFlower == null || melds.size() > maxMelds) return null;
        if (totalSlots > (winningFlower != null ? handSize : handSize + 1)) return null;

        Integer winning;
        int winningSource;
        List<Integer> concealed;
        if (winningFlower != null) {
            winning = winningFlower;
            winningSource = -1;
            concealed = List.copyOf(hand);
        } else if (totalSlots == handSize + 1) {
            winning = hand.get(hand.size() - 1);
            winningSource = rawHand.get(rawHand.size() - 1).sourceSeat();
            concealed = List.copyOf(hand.subList(0, hand.size() - 1));
        } else {
            winning = null;
            winningSource = -1;
            concealed = List.copyOf(hand);
        }

        boolean nuki = variant == MahjongVariant.RIICHI && profile.seats() == 3;
        var flowers = new ArrayList<Integer>();
        var norths = new ArrayList<Integer>();
        if (variant == MahjongVariant.SICHUAN && !seat.flowers().isEmpty()) return null;
        for (var flower : seat.flowers()) {
            if (nuki) norths.add(flower.tile());
            else flowers.add(flower.tile());
        }
        if (winningFlower != null) flowers.add(winningFlower);

        var dora = new ArrayList<Integer>();
        if (variant == MahjongVariant.RIICHI) {
            var wallIndicators = new ArrayList<Integer>();
            for (int tile : view.wall()) {
                if (tile >= 0 && !Tile.isFlower(tile)) wallIndicators.add(tile);
            }
            if (wallIndicators.size() <= setup.maxDoraIndicators()) dora.addAll(wallIndicators);
        }

        var owned = new HashSet<Integer>(hand);
        for (var meld : melds) owned.addAll(meld.tiles());
        owned.addAll(dora);
        owned.addAll(flowers);
        owned.addAll(norths);
        var visible = new HashSet<Integer>();
        for (int tile : view.wall()) if (tile >= 0 && !Tile.isFlower(tile)) visible.add(tile);
        for (int s = 0; s < seatCount; s++) {
            var other = view.seats().get(s);
            for (var discard : other.river()) if (!Tile.isFlower(discard.tile())) visible.add(discard.tile());
            for (var meld : other.melds()) {
                for (var tile : meld.tiles()) {
                    if (tile.tile() >= 0 && !Tile.isFlower(tile.tile())) visible.add(tile.tile());
                }
            }
            for (var bonus : other.flowers()) {
                if (!Tile.isFlower(bonus.tile())) visible.add(bonus.tile());
            }
            if (s != viewer && other.revealed()) {
                for (var tile : other.hand()) {
                    if (tile.tile() >= 0 && !Tile.isFlower(tile.tile())) visible.add(tile.tile());
                }
            }
        }
        visible.removeAll(owned);
        var seen = visible.stream().sorted().toList();

        var situation = new HashMap<String, String>();
        situation.put("seat_wind", WINDS.get(Math.floorMod(viewer - dealer, seatCount)));
        situation.put("round_wind", WINDS.get(view.markers().roundWind()));
        if (winning != null && winningSource >= 0 && winningSource != viewer) {
            situation.put("method", "discard");
            situation.put("discarder", WINDS.get(Math.floorMod(winningSource - dealer, seatCount)));
        } else {
            situation.put("discarder", "none");
            if (winning != null) situation.put("method", "self_draw");
        }
        if (variant == MahjongVariant.RIICHI) {
            situation.put("riichi", "none");
            situation.put("honba", Integer.toString(view.markers().repeatCount()));
            situation.put("deposits", Integer.toString(view.centreSticks()));
        } else if (variant == MahjongVariant.TAIWAN) {
            situation.put("continuation", Integer.toString(view.markers().repeatCount()));
        }

        try {
            var input = new CalculatorInput(variant, rules, concealed, melds, winning, dora, List.of(), flowers, norths,
                situation, seen);
            if (calculator.evaluate(input) instanceof CalculatorResult.Invalid invalid
                && (!"void_suit".equals(invalid.reason()) || allThreeSuitsMelded(melds))) {
                return null;
            }
            return input;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static boolean allThreeSuitsMelded(List<Meld> melds) {
        int suitsMask = 0;
        for (var meld : melds) {
            for (int tile : meld.tiles()) {
                int suit = Tile.kind(tile) / 9;
                if (suit < 3) suitsMask |= 1 << suit;
            }
        }
        return suitsMask == 0b111;
    }

    private static boolean allowedTile(MahjongVariant variant, Object rules, int tile) {
        int kind = Tile.kind(tile);
        if (variant == MahjongVariant.SICHUAN && kind >= 27) return false;
        if (variant == MahjongVariant.RIICHI && rules instanceof RiichiRules riichi && riichi.sanma()
            && kind >= 1 && kind <= 7) return false;
        return true;
    }

    private static Meld convertMeld(FreePlayView.Meld meld, int viewer, int dealer, int seatCount,
                                    MahjongVariant variant, Object rules) {
        var raw = meld.tiles();
        if (raw.size() != 3 && raw.size() != 4) return null;
        var base = new ArrayList<Integer>(raw.size());
        var added = new ArrayList<Integer>();
        int baseSourceSeat = -1;
        int baseCalledTile = Tile.ABSENT;
        int addedSupplierIndex = -1;
        int addedSourceSeat = -1;
        int addedCalledTile = Tile.ABSENT;
        boolean hasFaceDown = false;
        for (var tile : raw) {
            if (tile.tile() < 0 || Tile.isFlower(tile.tile()) || !allowedTile(variant, rules, tile.tile())) return null;
            if (!tile.faceUp()) hasFaceDown = true;
            if (tile.added()) {
                if (addedSourceSeat < 0 && tile.sourceSeat() >= 0 && tile.sourceSeat() != viewer) {
                    addedSupplierIndex = added.size();
                    addedSourceSeat = tile.sourceSeat();
                    addedCalledTile = tile.tile();
                }
                added.add(tile.tile());
            } else {
                base.add(tile.tile());
                if (baseSourceSeat < 0 && tile.sourceSeat() >= 0 && tile.sourceSeat() != viewer) {
                    baseSourceSeat = tile.sourceSeat();
                    baseCalledTile = tile.tile();
                }
            }
        }
        int sourceSeat = baseSourceSeat >= 0 ? baseSourceSeat : addedSourceSeat;
        int calledTile = baseSourceSeat >= 0 ? baseCalledTile : addedCalledTile;
        if (baseSourceSeat < 0 && addedSupplierIndex >= 0) {
            base.add(added.remove(addedSupplierIndex));
        }
        boolean hasAdded = !added.isEmpty();
        var sorted = new ArrayList<Integer>(raw.size());
        sorted.addAll(base);
        sorted.addAll(added);
        sorted.sort(Tile.ORDER);
        if (raw.size() == 3) {
            int k0 = Tile.kind(sorted.get(0)), k1 = Tile.kind(sorted.get(1)), k2 = Tile.kind(sorted.get(2));
            Meld.Type type;
            if (k0 == k1 && k1 == k2) {
                type = Meld.Type.TRIPLET;
            } else if (k0 < 27 && k0 / 9 == k2 / 9 && k1 == k0 + 1 && k2 == k0 + 2
                && variant != MahjongVariant.SICHUAN) {
                type = Meld.Type.SEQUENCE;
            } else {
                return null;
            }
            int from = sourceSeat >= 0 ? sourceSeat : Math.floorMod(viewer - 1, seatCount);
            int called = calledTile >= 0 ? calledTile : sorted.get(0);
            return new Meld(type, sorted, Math.floorMod(from - dealer, seatCount), called);
        }
        int k0 = Tile.kind(sorted.get(0));
        for (int tile : sorted) if (Tile.kind(tile) != k0) return null;
        if (hasFaceDown) {
            return new Meld(Meld.Type.CONCEALED_QUAD, sorted, Math.floorMod(viewer - dealer, seatCount), Tile.ABSENT);
        }
        var ordered = sorted;
        if (hasAdded) {
            base.sort(Tile.ORDER);
            ordered = new ArrayList<>(4);
            ordered.addAll(base);
            ordered.addAll(added);
        }
        int from = sourceSeat >= 0 ? sourceSeat : Math.floorMod(viewer - 1, seatCount);
        int called = calledTile >= 0 && (!hasAdded || calledTile != ordered.get(ordered.size() - 1))
            ? calledTile : ordered.get(0);
        return new Meld(hasAdded ? Meld.Type.ADDED_QUAD : Meld.Type.OPEN_QUAD,
            ordered, Math.floorMod(from - dealer, seatCount), called);
    }
}
