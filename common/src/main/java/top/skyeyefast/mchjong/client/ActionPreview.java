package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import top.skyeyefast.mchjong.engine.RiichiAction;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.Tile;

/** Public tile presentation only; this never creates or changes an actionable server choice. */
public record ActionPreview(List<Integer> tiles, Meld meld) {
    public ActionPreview { tiles = List.copyOf(tiles); }

    public static ActionPreview of(RiichiView view, RiichiAction action) {
        var tiles = new ArrayList<Integer>();
        Meld meld = null;
        switch (action.type()) {
            case CHI, PON, OPEN_KAN -> {
                tiles.addAll(action.tiles());
                if (view.focus() != null) {
                    tiles.add(view.focus().tile());
                    meld = new Meld(action.type().meldType(), tiles, view.focus().seat(), view.focus().tile());
                }
            }
            case CLOSED_KAN -> {
                tiles.addAll(action.tiles());
                meld = new Meld(Meld.Type.CONCEALED_QUAD, tiles, view.viewerSeat(), Tile.ABSENT);
            }
            case ADDED_KAN -> {
                if (view.viewerSeat() >= 0) {
                    for (Meld pon : view.seats().get(view.viewerSeat()).melds()) {
                        if (pon.type() == Meld.Type.TRIPLET && pon.kind() == Tile.kind(action.tiles().get(0))) {
                            tiles.addAll(pon.tiles());
                            tiles.addAll(action.tiles());
                            meld = new Meld(Meld.Type.ADDED_QUAD, tiles, pon.fromSeat(), pon.calledTile());
                            break;
                        }
                    }
                }
            }
            case DISCARD, RIICHI, NUKI, RON, TSUMO -> tiles.addAll(action.tiles());
            default -> { }
        }
        return new ActionPreview(tiles, meld);
    }

    record CallPage(List<Integer> choices, int index, int pages) {}

    /** Page only the alternative calls. Preserve server indices and reserve one slot for the page button. */
    static CallPage calls(List<RiichiAction> actions, List<Integer> choices, int slots, int requested) {
        var calls = new ArrayList<Integer>();
        var shown = new ArrayList<Integer>();
        int pass = -1;
        for (int index : choices) {
            switch (actions.get(index).type()) {
                case RON -> shown.add(index);
                case PASS -> pass = index;
                default -> calls.add(index);
            }
        }
        int capacity = Math.max(1, slots - 1 - shown.size() - (pass >= 0 ? 1 : 0));
        int pages = Math.max(1, ((calls.size() + capacity - 1) / capacity));
        int page = net.minecraft.util.Mth.clamp(requested, 0, pages - 1);
        int first = page * capacity;
        shown.addAll(calls.subList(first, Math.min(first + capacity, calls.size())));
        if (pass >= 0) shown.add(pass);
        return new CallPage(shown, page, pages);
    }

    public static boolean consumesHand(RiichiAction action) {
        return switch (action.type()) {
            case CHI, PON, OPEN_KAN, CLOSED_KAN, ADDED_KAN, RIICHI, NUKI -> true;
            default -> false;
        };
    }

    public static boolean hasGuide(RiichiAction action) {
        return switch (action.type()) {
            case CHI, PON, OPEN_KAN, CLOSED_KAN, ADDED_KAN, RIICHI, NUKI, RON, TSUMO -> true;
            default -> false;
        };
    }
}
