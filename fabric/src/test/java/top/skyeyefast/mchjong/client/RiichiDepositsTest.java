package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.TimeControl;
import static org.junit.jupiter.api.Assertions.*;

class RiichiDepositsTest {
    private RiichiView view(RiichiPreset rules, int deposits, int declared, RiichiView.Phase phase, boolean manual) {
        var seats = new ArrayList<RiichiView.Seat>();
        for (int seat = 0; seat < rules.players(); seat++)
            seats.add(new RiichiView.Seat(false, "Player", true, false, false, 25000, List.of(), Tile.ABSENT,
                List.of(), List.of(), List.of(), (declared & 1 << seat) != 0, false, false));
        return new RiichiView(new UUID(0, 1), 1, 1, 1, rules.config(), phase, -1, 0, 0, 0, deposits,
            0, 50, 0, List.of(), null, seats, List.of(), List.of(), "playing", List.of(), List.of(), List.of(),
            TimeControl.DEFAULT, List.of(), List.of(), top.skyeyefast.mchjong.engine.PlayerHandVisibility.SELF, false, null, manual ? new top.skyeyefast.mchjong.engine.ManualHandlingView(15, -1, 0, 1, 1, 0, false) : null, null, false, 1, java.util.Map.of(), List.of(), null, List.of(), null);
    }

    @Test void onlyCurrentDepositsAppearThroughConsecutiveHandsButTheHudKeepsThePot() {
        for (var rules : List.of(RiichiPreset.MAHJONG_SOUL_3, RiichiPreset.MAHJONG_SOUL_4)) {
            for (boolean manual : new boolean[]{false, true}) {
                int last = rules.players() - 1;
                var first = TableBoardState.live(view(rules, 2, 1 | 1 << last, RiichiView.Phase.TURN, manual));
                assertEquals(Set.of(0, last), first.riichiDeposits().keySet());
                assertEquals(2, first.riichiSticks());

                var drawn = TableBoardState.live(view(rules, 2, 1 | 1 << last, RiichiView.Phase.HAND_END, manual));
                var next = TableBoardState.live(view(rules, 2, 0, RiichiView.Phase.TURN, manual));
                for (var cleared : List.of(drawn, next)) {
                    assertTrue(cleared.riichiDeposits().isEmpty());
                    assertEquals(2, cleared.riichiSticks());
                }

                var declared = TableBoardState.live(view(rules, 3, 1 << 1, RiichiView.Phase.REACTION, manual));
                assertEquals(Set.of(1), declared.riichiDeposits().keySet());
                assertEquals(3, declared.riichiSticks());
            }
        }
    }

    @Test void settledOrPaidDepositsNeverAppearOnTheTable() {
        var rules = RiichiPreset.MAHJONG_SOUL_4;
        assertTrue(RiichiDeposits.live(view(rules, 6, 15, RiichiView.Phase.MATCH_END, false)).isEmpty());
        assertTrue(RiichiDeposits.live(view(rules, 0, 15, RiichiView.Phase.TURN, false)).isEmpty());
    }

}
