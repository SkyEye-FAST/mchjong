package top.skyeyefast.mchjong.engine;

import java.util.List;

final class HongKongClaimRules {
    private HongKongClaimRules() {}

    static boolean legalDiscard(HongKongAction call, int tile) {
        int kind = Tile.kind(tile);
        int first = Tile.kind(call.tiles().get(0));
        if (call.type() == HongKongAction.Type.PUNG) return kind != first;
        int second = Tile.kind(call.tiles().get(1));
        return kind == first || kind == second || kind / 9 != first / 9
            || Math.max(kind, Math.max(first, second)) - Math.min(kind, Math.min(first, second)) != 2;
    }

    static boolean createsLiability(List<Meld> melds, HongKongAction.Type claim, int kind) {
        return melds.size() == 3 || claim != HongKongAction.Type.CHOW && kind >= Tile.WHITE
            && melds.stream().filter(meld -> meld.type() != Meld.Type.SEQUENCE && meld.kind() >= Tile.WHITE).count() == 2;
    }
}
