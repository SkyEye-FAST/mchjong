package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.McrDiscard;
import top.skyeyefast.mchjong.engine.McrGame;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.Tile;
import static org.junit.jupiter.api.Assertions.*;

class McrLayoutTest {
    @Test void centerUsesNativeWindKindsAndKeepsOwnerLabelsWhenViewerChanges() {
        var indicator = McrTableAdapter.board(new McrGame(711).view(-1)).indicator();
        var title = (net.minecraft.network.chat.contents.TranslatableContents) indicator.title().getContents();
        assertEquals("mcr.mchjong.indicator_round", title.getKey());
        var prevailing = (net.minecraft.network.chat.Component) title.getArgs()[0];
        assertEquals("wind.mchjong.east.short", ((net.minecraft.network.chat.contents.TranslatableContents) prevailing.getContents()).getKey());
        assertEquals(List.of("east", "south", "west", "north"), indicator.seats().stream()
            .map(label -> ((net.minecraft.network.chat.contents.TranslatableContents) label.getContents()).getKey().replace("wind.mchjong.", "").replace(".short", "")).toList());
        assertEquals(indicator, McrTableAdapter.board(new McrGame(711).view(0)).replay(2).indicator());
    }

    @Test void riversCompactCalledHistoryIntoCenteredSixColumns() {
        var history = new ArrayList<McrDiscard>();
        for (int i = 0; i < 26; i++) history.add(new McrDiscard(i, i == 2 || i == 7, false));
        var parts = ChineseRiverLayout.of(history.stream().map(McrTableAdapter::discard).toList());
        assertEquals(24, parts.size());
        for (int index = 0; index < parts.size(); index++) {
            var part = parts.get(index);
            assertFalse(history.get(part.historyIndex()).called());
            assertEquals(index % 6, part.column());
            assertEquals(index / 6, part.row());
        }
        assertEquals(3, parts.get(2).historyIndex());
        assertEquals(14, parts.get(12).historyIndex());
        assertEquals(25, parts.get(23).historyIndex());
    }

    @Test void riversKeepTheirGridWhileLateWallStacksMoveAside() {
        var view = top.skyeyefast.mchjong.fixture.ChineseGameplayFixtures.mcr(3, 12, 0, ignored -> {});
        var scene = ChineseTableScene.build(McrTableAdapter.model(view));
        var river = scene.stream().filter(piece -> piece.area() == ChineseTableScene.Area.RIVER).toList();
        assertTrue(river.stream().anyMatch(piece -> view.seats().get(piece.seat()).river().size() > 18));
        for (var piece : river) {
            var local = top.skyeyefast.mchjong.world.TableGeometry.orient(piece.position().x, 0, piece.position().z, (4 - piece.seat()) % 4);
            double column = (local.x + TableIndicator.HALF_WIDTH) / TileDimensions.LARGE.width() - .5;
            assertEquals(Math.round(column), column, 1e-6);
            assertTrue(column >= 0 && column < ChineseRiverLayout.COLUMNS);
        }
        WallGeometryAssertions.noIntersections(scene.stream().map(WallGeometryAssertions::solid).toList());
    }

    @Test void sourcesChooseLeftMiddleRightAndEveryKongIsOneFlatRow() {
        for (int from : new int[]{3, 2, 1}) {
            var triplet = ChineseMeldLayout.of(new Meld(Meld.Type.TRIPLET, List.of(0, 1, 2), from, 0), 0, false, TileDimensions.LARGE);
            int called = from == 3 ? 0 : from == 2 ? 1 : 2;
            assertTrue(triplet.parts().get(called).sideways());
            for (var type : List.of(Meld.Type.OPEN_QUAD, Meld.Type.ADDED_QUAD)) {
                var layout = ChineseMeldLayout.of(new Meld(type, List.of(0, 1, 2, 3), from, 0), 0, false, TileDimensions.LARGE);
                assertEquals(4, layout.parts().size());
                assertEquals(3 * (double) TileDimensions.LARGE.width() + TileDimensions.LARGE.height(), layout.width(), 1e-8);
                assertTrue(layout.parts().get(from == 1 ? 3 : called).sideways());
                assertEquals(1, layout.parts().stream().filter(ChineseMeldLayout.Part::sideways).count());
                for (int i = 1; i < 4; i++) assertTrue(layout.parts().get(i).x() > layout.parts().get(i - 1).x());
            }
        }
        var chow = new Meld(Meld.Type.SEQUENCE, List.of(0, 4, 8), 3, 4);
        assertTrue(ChineseMeldLayout.of(chow, 0, false, TileDimensions.LARGE).parts().get(0).sideways());
        assertThrows(IllegalArgumentException.class, () -> ChineseMeldLayout.of(new Meld(chow.type(), chow.tiles(), 1, 4), 0, false, TileDimensions.LARGE));
        var concealed = new Meld(Meld.Type.CONCEALED_QUAD, List.of(0, 1, 2, 3), 0, Tile.ABSENT);
        assertTrue(ChineseMeldLayout.of(concealed, 0, false, TileDimensions.LARGE).parts().stream().allMatch(part -> part.back() && !part.sideways()));
        assertTrue(ChineseMeldLayout.of(concealed, 0, true, TileDimensions.LARGE).parts().stream().noneMatch(ChineseMeldLayout.Part::back));
    }

    @Test void flowersShareTheLeftPublicAreaAndHandIndicesKeepTheirSourceIdentity() {
        var publicArea = ChineseTableLayout.publicArea(List.of(), 8, 13, false, false, 0,
            new ArrayList<>(), TileDimensions.LARGE, MahjongVariant.MCR);
        assertEquals(8, publicArea.flowers().size());
        assertTrue(publicArea.flowers().getFirst().x < 0);
        var game = new McrGame(711);
        var scene = ChineseTableScene.build(McrTableAdapter.model(game.view(0)));
        for (var piece : scene) {
            if (piece.area() == ChineseTableScene.Area.HAND && piece.seat() == 0)
                assertEquals(game.hand(0).get(piece.index()), piece.tile());
            if (piece.area() == ChineseTableScene.Area.FLOWER) {
                assertTrue(Tile.isFlower(piece.tile()));
                assertTrue(piece.flat());
                assertFalse(piece.back());
            }
        }
    }

    @Test void eightFlowersAndFourKongsUseARealConservedStockWithoutScaling() {
        var view = top.skyeyefast.mchjong.fixture.ChineseGameplayFixtures.fourKongsAndEightFlowers();
        assertEquals(8, view.seats().get(0).flowers().size());
        assertEquals(4, view.seats().get(0).melds().size());
        assertEquals(2, view.seats().get(0).hand().size());
        var scene = ChineseTableScene.build(McrTableAdapter.model(view));
        assertEquals(view.wall().size(), scene.size());
        assertTrue(scene.stream().allMatch(piece -> piece.dimensions().equals(TileDimensions.LARGE)));
        for (var piece : scene) WallGeometryAssertions.onFelt(WallGeometryAssertions.solid(piece));
        WallGeometryAssertions.noIntersections(scene.stream().map(WallGeometryAssertions::solid).toList());
    }

}
