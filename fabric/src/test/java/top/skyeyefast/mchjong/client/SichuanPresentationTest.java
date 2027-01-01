package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.*;
import static org.junit.jupiter.api.Assertions.*;

class SichuanPresentationTest {

    @Test void scenesConsumeOnlyRecipientSafeViewsAndKeepPublicClaimIdentity() {
        var game = new SichuanGame(711);
        var declaration = game.view(0);
        assertNull(declaration.result());
        assertEquals("—", SichuanTableAdapter.board(declaration).indicator().seats().get(1).getString());
        assertTrue(SichuanTableAdapter.board(declaration).seats().get(1).hand().stream().allMatch(tile -> tile == Tile.HIDDEN));
        var pieces = ChineseTableScene.build(SichuanTableAdapter.model(declaration));
        assertTrue(pieces.stream().filter(piece -> piece.area() == ChineseTableScene.Area.HAND && piece.seat() != 0)
            .allMatch(piece -> piece.tile() == Tile.HIDDEN));
        assertEquals("sichuan.mchjong.void_pending", key(SichuanTableAdapter.status(declaration.seats().get(1))));
        var seats = new ArrayList<>(declaration.seats());
        var kong = new Meld(Meld.Type.CONCEALED_QUAD, List.of(Tile.HIDDEN, 1, 2, Tile.HIDDEN), 1, Tile.ABSENT);
        seats.set(1, new SichuanView.Seat(Collections.nCopies(10, Tile.HIDDEN), List.of(kong), List.of(), 2, true, Tile.HIDDEN, Tile.ABSENT));
        seats.set(0, new SichuanView.Seat(List.of(8, 4), List.of(), List.of(
            new SichuanPlayerState.Discard(16, true), new SichuanPlayerState.Discard(20, false)), 2, false, 4, Tile.ABSENT));
        var score = new SichuanSettlement.Score(0, 1, List.of());
        var winners = List.of(new SichuanView.Winner(1, 0, 16, false, false, score), new SichuanView.Winner(2, 0, 16, false, false, score));
        var live = view(SichuanGame.Phase.TURN, seats, winners, List.of(), null);
        var shared = SichuanTableAdapter.board(live);
        assertEquals("sichuan.mchjong.suit.2.short", key(shared.indicator().seats().get(0)));
        assertEquals("sichuan.mchjong.suit.2", key(SichuanTableAdapter.status(live.seats().get(0))));
        assertEquals("sichuan.mchjong.won", key(shared.indicator().seats().get(1)));
        assertFalse(shared.seats().get(1).exposed(), "A live winner must retain recipient visibility");
        assertEquals(List.of(Tile.HIDDEN, 1, 2, Tile.HIDDEN), shared.seats().get(1).layout(kong, 1).parts().stream().map(MeldLayout.Part::tile).toList());
        assertEquals(List.of(true, false, false, true), shared.seats().get(1).layout(kong, 1).parts().stream().map(MeldLayout.Part::back).toList());
        pieces = ChineseTableScene.build(SichuanTableAdapter.model(live));
        var meld = pieces.stream().filter(piece -> piece.area() == ChineseTableScene.Area.MELD).toList();
        assertEquals(List.of(true, false, false, true), meld.stream().map(ChineseTableScene.Piece::back).toList());
        assertTrue(pieces.stream().filter(piece -> piece.area() == ChineseTableScene.Area.HAND && piece.seat() == 1)
            .allMatch(piece -> piece.tile() == Tile.HIDDEN && !piece.flat()));
        assertEquals(List.of(0, 1), pieces.stream().filter(piece -> piece.area() == ChineseTableScene.Area.HAND && piece.seat() == 0)
            .map(ChineseTableScene.Piece::index).toList());
        var river = pieces.stream().filter(piece -> piece.area() == ChineseTableScene.Area.RIVER).toList();
        assertEquals(1, river.size());
        assertEquals(1, river.getFirst().index());
        assertEquals(List.of(new SichuanTableAdapter.Claim(16, 0, List.of(1, 2))), SichuanTableAdapter.claims(live));
        assertTrue(ChineseTableScene.immersive(SichuanTableAdapter.model(live)).stream().noneMatch(piece -> piece.area() == ChineseTableScene.Area.WALL));
    }

    @Test void immersiveViewOffersTheDrawOfAnOrdinaryTable() {
        var game = new SichuanGame(41, SichuanPreset.SBR_2025.config(), Tile.sichuanSet(), true);
        var draw = List.of(new SichuanAction(SichuanAction.Type.DRAW));
        for (int steps = 0; !game.actions(game.turn()).equals(draw); steps++) {
            assertTrue(steps < 200);
            for (int seat = 0; seat < 4; seat++) if (!game.actions(seat).isEmpty()) {
                int last = game.actions(seat).size() - 1;
                assertTrue(game.act(seat, game.decision(), last));
                break;
            }
        }
        var view = new SichuanSession.View(new UUID(41, 1), new UUID(41, 2), 1, false,
            Collections.nCopies(4, new TimeControl.Clock(0, 0, false)), game.view(game.turn()));
        var controls = new SichuanTableControls(view);
        assertEquals(List.of(0), controls.buttons(true, -1).stream().map(ChineseTableControls.Button::index).toList());
        assertTrue(controls.buttons(false, -1).isEmpty(), "The seated player takes the tile from the wall");
        assertEquals("handling.mchjong.take", TableHandling.context(SichuanTableAdapter.model(view.game())).help());
    }

    @Test void resultsPresentEveryLedgerTypeAndLinkWithoutRecomputingPayments() {
        var ledger = new ArrayList<SichuanSettlement.Entry>();
        for (var type : SichuanSettlement.Type.values()) {
            int related = type == SichuanSettlement.Type.KONG_REFUND || type == SichuanSettlement.Type.KONG_TRANSFER
                || type == SichuanSettlement.Type.KONG_TRANSFER_TOP_UP ? 2 : -1;
            ledger.add(new SichuanSettlement.Entry(ledger.size(), type, 0, type == SichuanSettlement.Type.FLOWER_PIG ? -1 : 1, 4, related));
        }
        var score = new SichuanSettlement.Score(4, 8, List.of(SichuanSettlement.Fan.FULL_FLUSH, SichuanSettlement.Fan.ROOT, SichuanSettlement.Fan.KONG));
        var win = new SichuanSettlement.Win(1, 0, 16, false, false, score);
        var result = new SichuanSettlement.Result(List.of(win), ledger, List.of(SichuanSettlement.DrawStatus.NOT_READY,
            SichuanSettlement.DrawStatus.WON, SichuanSettlement.DrawStatus.READY, SichuanSettlement.DrawStatus.ACTIVE_FLOWER_PIG), true);
        var seats = Collections.nCopies(4, new SichuanView.Seat(List.of(16), List.of(), List.of(), 2, false, Tile.ABSENT, Tile.ABSENT));
        var ended = view(SichuanGame.Phase.HAND_END, seats, List.of(), ledger, result);
        var receipt = receipt(ended);
        assertEquals(result.deltas(), receipt.deltas());
        assertEquals(100, receipt.seats().get(0).points());
        var paymentRows = receipt.payments();
        assertEquals(ledger.size(), paymentRows.size());
        for (int index = 0; index < ledger.size(); index++) {
            var entry = ledger.get(index);
            var text = paymentRows.get(index);
            if (entry.relatedEntry() >= 0) {
                var annotation = (TranslatableContents) text.getContents();
                var related = (net.minecraft.network.chat.Component) annotation.getArgs()[1];
                assertEquals("sichuan.mchjong.related", key(related));
                assertEquals(entry.relatedEntry() + 1, ((TranslatableContents) related.getContents()).getArgs()[0]);
                text = (net.minecraft.network.chat.Component) annotation.getArgs()[0];
            }
            var args = ((TranslatableContents) text.getContents()).getArgs();
            assertEquals(entry.id() + 1, args[0]);
            assertEquals("sichuan.mchjong.payment." + entry.type().name().toLowerCase(java.util.Locale.ROOT),
                key((net.minecraft.network.chat.Component) args[1]));
            assertEquals("player" + entry.payer(), args[2]);
            var recipient = (net.minecraft.network.chat.Component) args[3];
            if (entry.recipient() < 0) assertEquals("sichuan.mchjong.competition", key(recipient));
            else assertEquals("player" + entry.recipient(), recipient.getString());
            assertEquals(entry.amount(), args[4]);
        }
        var rows = receipt.wins().getFirst().rows();
        assertTrue(rows.stream().anyMatch(row -> key(row.label()).equals("sichuan.mchjong.fan.full_flush")));
        assertTrue(rows.stream().anyMatch(row -> key(row.label()).equals("sichuan.mchjong.fan.root")));
        assertTrue(rows.stream().anyMatch(row -> key(row.label()).equals("sichuan.mchjong.fan.kong")));
        var tfmj = SichuanTableAdapter.result(SichuanPreset.TFMJ_2024.config(), result, seats, ended.scores(), 0, ended.dealer(),
            room(false).seats().stream().map(TableRoomView.Seat::participant).toList());
        assertTrue(tfmj.wins().getFirst().rows().stream().anyMatch(row -> key(row.label()).equals("sichuan.mchjong.fan.root_with_kong")));
        assertFalse(tfmj.wins().getFirst().rows().stream().anyMatch(row -> key(row.label()).equals("sichuan.mchjong.fan.root")));
        assertEquals(List.of(16), receipt.seats().get(1).hand());
        var finalView = view(SichuanGame.Phase.MATCH_END, seats, List.of(), ledger, result);
        assertEquals(8, finalView.handNumber());
        assertEquals(receipt, receipt(finalView));
    }

    private static TableResultState receipt(SichuanView view) {
        return SichuanTableAdapter.result(view.rules(), view.result(), view.seats(), view.scores(), view.viewerSeat(), view.dealer(),
            room(false).seats().stream().map(TableRoomView.Seat::participant).toList());
    }
    private static String key(net.minecraft.network.chat.Component text) {
        return text.getContents() instanceof TranslatableContents contents ? contents.getKey() : "";
    }
    private static SichuanView view(SichuanGame.Phase phase, List<SichuanView.Seat> seats, List<SichuanView.Winner> winners,
                                   List<SichuanSettlement.Entry> ledger, SichuanSettlement.Result result) {
        return new SichuanView(1, 1, new SichuanGame(711).rules(), phase, phase == SichuanGame.Phase.MATCH_END ? 8 : 1, 0,
            List.of(100, 200, 300, 400), 0, 0, new SichuanView.Wall(Collections.nCopies(108, Tile.ABSENT), 0, 1, 1, true),
            seats, Tile.ABSENT, -1, false, false, List.of(), winners, ledger, result, null);
    }
    private static TableRoomView room(boolean finished) {
        var seats = java.util.stream.IntStream.range(0, 4).mapToObj(seat -> new TableRoomView.Seat(
            new TableParticipant(new UUID(42, seat + 1), "player" + seat), PlayerPresence.SEATED, seat)).toList();
        return new TableRoomView(new UUID(41, 1), new UUID(41, 2), 1, 1, MahjongVariant.SICHUAN,
            finished ? TableSession.Lifecycle.FINISHED : TableSession.Lifecycle.PLAYING, 0, 0, false, true, false,
            RoomSeating.Stage.POSITIONING, List.of(), seats, List.of(), null, false, false, false, top.skyeyefast.mchjong.engine.MatchAutomation.DEFAULT, List.of(), false, null, top.skyeyefast.mchjong.engine.TableSession.DEAL_TICKS, top.skyeyefast.mchjong.engine.PaymentMedium.SCORING_CARDS);
    }
}
