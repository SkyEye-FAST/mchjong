package top.skyeyefast.mchjong.client;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.RiichiAction;
import top.skyeyefast.mchjong.engine.RiichiGame;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RoomAction;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.world.TableGeometry;
import static org.junit.jupiter.api.Assertions.*;

class TableHandlingTest {
    private static UUID player(int seat) { return new UUID(391, seat); }
    private static RiichiGame start(RiichiPreset rules) {
        RiichiSession session = new RiichiSession(UUID.randomUUID(), rules, 12);
        session.configureEquipment(true, Tile.set(rules.sanma(), rules.defaultRedFives()));
        for (int seat = 0; seat < rules.players(); seat++) {
            session.join(player(seat), "Player " + seat, seat);
        }
        top.skyeyefast.mchjong.engine.PositionedFixture.assign(session);
        for (int seat = 0; seat < rules.players(); seat++) {
            var room = session.roomView(player(seat));
            int ready = room.actions().indexOf(new RoomAction(RoomAction.Type.READY));
            assertTrue(session.actRoom(player(seat), room.tableId(), room.incarnation(), room.decision(), ready));
        }
        return session.game();
    }
    private static void act(RiichiGame game, int seat, RiichiAction.Type type) {
        RiichiView view = game.view(player(seat));
        int index = -1;
        for (int i = 0; i < view.actions().size(); i++) if (view.actions().get(i).type() == type) index = i;
        assertTrue(index >= 0 && game.act(player(seat), view.decision(), index));
        if (type == RiichiAction.Type.BUILD_WALL && game.view(null).handling().builtWalls() == (1 << game.rules().players()) - 1) {
            act(game, game.view(null).dealer(), RiichiAction.Type.PICK_UP_DICE);
            act(game, game.view(null).dealer(), RiichiAction.Type.ROLL_DICE);
        }
        game.validate();
    }

    @Test void everyPhysicalTileIsPresentAndHiddenThroughoutShuffleAndWallBuilding() {
        for (RiichiPreset rules : RiichiPreset.values()) {
            if (rules.holeWall()) continue; // Washizu mahjong has no manual wall handling.
            RiichiGame game = start(rules);
            int size = rules.sanma() ? 108 : 136;
            for (int step = -1; step < rules.players(); step++) {
                var view = game.view(player(game.view(null).dealer()));
                var pieces = RiichiTableScene.build(view);
                assertEquals(size, pieces.size());
                assertEquals(size, pieces.stream().map(RiichiTableScene.Piece::index).distinct().count());
                assertTrue(pieces.stream().allMatch(piece -> piece.tile() == Tile.HIDDEN && piece.back()));
                assertTrue(pieces.stream().allMatch(piece -> Math.abs(piece.position().x) < TableGeometry.FELT_HALF_WIDTH
                    && Math.abs(piece.position().z) < TableGeometry.FELT_HALF_WIDTH));
                if (step < 0) act(game, view.dealer(), RiichiAction.Type.SHUFFLE);
                else act(game, step, RiichiAction.Type.BUILD_WALL);
            }
            assertEquals(size, RiichiTableScene.build(game.view(null)).stream().filter(piece -> piece.area() == RiichiTableScene.Area.WALL).count());
        }
    }

    @Test void gesturesRequireTheCorrectObjectAndDestinationForEverySeat() {
        for (RiichiPreset rules : RiichiPreset.values()) {
            if (rules.holeWall()) continue; // Washizu mahjong has no manual wall handling.
            RiichiGame game = start(rules);
            int dealer = game.view(null).dealer();
            var shuffle = game.view(player(dealer));
            assertEquals(-1, TableHandling.action(game.view(null)));
            assertFalse(TableHandling.completes(shuffle, Vec3.ZERO, new Vec3(.1, 0, .1)));
            assertTrue(TableHandling.completes(shuffle, Vec3.ZERO, new Vec3(.6, 0, .1)));
            assertFalse(TableHandling.completes(shuffle, Vec3.ZERO, new Vec3(2, 0, 0)));
            act(game, dealer, RiichiAction.Type.SHUFFLE);
            for (int seat = 0; seat < rules.players(); seat++) {
                var view = game.view(player(seat));
                var pieces = RiichiTableScene.build(view);
                assertNotNull(TableHandling.source(view, pieces));
                for (var piece : pieces) assertEquals(piece.area() == RiichiTableScene.Area.LOOSE && piece.seat() == seat,
                    TableHandling.source(view, piece));
                assertTrue(TableHandling.completes(view, Vec3.ZERO, TableHandling.destination(view)));
                assertTrue(TableHandling.completes(view, Vec3.ZERO,
                    TableGeometry.orient(1.0, TableGeometry.FELT_Y, RiichiTableScene.WALL_Z + .27, seat)),
                    "Expanded wall target should tolerate an imprecise drop");
                assertFalse(TableHandling.completes(view, Vec3.ZERO,
                    TableGeometry.orient(1.16, TableGeometry.FELT_Y, RiichiTableScene.WALL_Z + .34, seat)),
                    "Expanded wall target must remain bounded");
                assertFalse(TableHandling.completes(view, Vec3.ZERO, TableHandling.destination(view).scale(-1)));
                assertFalse(TableHandling.completes(view, Vec3.ZERO, new Vec3(Double.NaN, 0, 0)));
                act(game, seat, RiichiAction.Type.BUILD_WALL);
            }
            for (int packet = 0; packet < 4 * rules.players(); packet++) {
                var view = game.view(player(game.view(null).turn()));
                assertEquals(packet < 3 * rules.players() ? 4 : 1, view.handling().packetSize());
                var pieces = RiichiTableScene.build(view);
                assertEquals(view.handling().packetSize(), pieces.stream().filter(piece -> TableHandling.source(view, piece)).count());
                for (var piece : pieces) if (piece.area() == RiichiTableScene.Area.WALL)
                    assertEquals(piece.index() >= view.handling().sourceSlot()
                        && piece.index() < view.handling().sourceSlot() + view.handling().packetSize(), TableHandling.source(view, piece));
                assertTrue(TableHandling.completes(view, Vec3.ZERO, TableHandling.destination(view)));
                assertFalse(TableHandling.completes(view, Vec3.ZERO, Vec3.ZERO));
                act(game, view.viewerSeat(), RiichiAction.Type.TAKE_PACKET);
            }
            var draw = game.view(player(dealer));
            assertEquals(RiichiView.Phase.DRAW, draw.phase());
            assertNotNull(TableHandling.source(draw, RiichiTableScene.build(draw)));
            assertEquals(1, RiichiTableScene.build(draw).stream().filter(piece -> TableHandling.source(draw, piece)).count());
            assertTrue(TableHandling.completes(draw, Vec3.ZERO, TableHandling.destination(draw)));
            act(game, dealer, RiichiAction.Type.DRAW);
            assertEquals(-1, TableHandling.action(game.view(player(dealer))));
            assertEquals(-1, game.view(null).handling().sourceSlot());
        }
    }
}
