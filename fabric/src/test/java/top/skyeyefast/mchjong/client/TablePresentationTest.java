package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.CalculatorResult;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.HandScore;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.ScoreAnnouncements;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.world.TableGeometry;
import static org.junit.jupiter.api.Assertions.*;

class TablePresentationTest {
    @Test void naturalYakumanOnlyShowsTheGradeAndCountedYakumanStillShowsHanAndFu() {
        var orphans = List.of(0, 8, 9, 17, 18, 26, 27, 28, 29, 30, 31, 32, 33).stream()
            .map(kind -> Tile.id(kind, 0, false)).toList();
        var input = new CalculatorInput(MahjongVariant.RIICHI, RiichiPreset.MAHJONG_SOUL_4.config(),
            orphans, List.of(), Tile.id(0, 1, false), List.of(), List.of(), List.of(), List.of(),
            Map.of("method", "discard", "seat_wind", "south", "discarder", "west"), List.of());
        var result = assertInstanceOf(CalculatorResult.Complete.class,
            HandCalculators.get(MahjongVariant.RIICHI).orElseThrow().evaluate(input));
        var doubleYakuman = assertInstanceOf(HandScore.class, result.score().nativeScore());
        assertEquals(64000, result.score().winnerGain());
        assertTrue(TableResultState.riichiSubtotal(doubleYakuman).getString().isEmpty());
        assertEquals(Component.translatable("score.mchjong.yakuman_2"), TableResultState.riichiGrade(doubleYakuman, false));

        var counted = new HandScore(13, 30, 0, 32000, 16000, 8000, List.of(), 0);
        assertEquals(Component.translatable("ui.mchjong.han_fu", 13, 30), TableResultState.riichiSubtotal(counted));
        assertEquals(Component.translatable("score.mchjong.kazoe_yakuman"), TableResultState.riichiGrade(counted, false));

        var stacked = new HandScore(91, 0, 7, 224000, 112000, 56000, List.of(), 0);
        assertEquals(Component.translatable("ui.mchjong.yakuman", 7), TableResultState.riichiGrade(stacked, false));
        assertEquals("score.yakuman", ScoreAnnouncements.limit(stacked, false));
    }

    @Test void rotatedGradeSealFitsItsColumnAtPeakAnimationSize() {
        for (int width : new int[]{111, 150, 240}) {
            for (int labelWidth : new int[]{36, 78, 110}) {
                var seal = TableResults.GradeSeal.of(labelWidth, width, width - 4);
                var extent = MahjongUi.sealExtent(labelWidth);
                double halfWidth = extent.width() * seal.maxScale() / 2;
                double halfHeight = extent.height() * seal.maxScale() / 2;
                assertTrue(seal.x() - halfWidth >= 0 && seal.x() + halfWidth <= width);
                assertTrue(seal.y() - halfHeight >= 5 && seal.y() + halfHeight <= seal.height());
            }
        }
    }

    @Test void thirteenWaitPopupClearsCardsAutomationAndDecisionsAtMinimumSizes() {
        for (int[] bounds : new int[][]{{320, 116, 108, 165}, {640, 148, 108, 310}, {480, 8, 38, 176}}) {
            var box = WaitHints.layout(bounds[0] - 10, bounds[1], bounds[2], bounds[3], 13, 1);
            assertNotNull(box);
            assertTrue(box.x() >= bounds[1]);
            assertTrue(box.y() >= bounds[2]);
            assertTrue(box.x() + box.width() <= bounds[0] - 10);
            assertEquals(bounds[3], box.y() + box.height());
            assertTrue(Math.abs((bounds[0] - 10 + bounds[1]) / 2.0 - (box.x() + box.width() / 2.0)) <= .5);
            assertTrue(box.tileWidth() >= 5);
            assertTrue(12 * box.step() + box.tileWidth() + 12 <= box.width());
        }
        assertNull(WaitHints.layout(320, 116, 108, 165, 0, 1));
        assertNull(WaitHints.layout(320, 116, 108, 130, 13, 1));
        var wrapped = WaitHints.layout(208, 112, 80, 165, 13, 1);
        assertNotNull(wrapped);
        assertTrue(wrapped.columns() < 13);
        assertEquals(160, wrapped.x() + wrapped.width() / 2);
        assertEquals(165, wrapped.y() + wrapped.height());
        var immersive = WaitHints.layout(1050, 230, 38, 620, 13, 2);
        assertNotNull(immersive);
        assertEquals(16, immersive.tileWidth());
        assertEquals(13, immersive.columns());
        assertEquals(640, immersive.x() + immersive.width() / 2);
        assertEquals(620, immersive.y() + immersive.height());
    }

    @Test void seatedMeldSummaryPreservesTextAndFallsBackAtNarrowWidths() {
        var melds = java.util.stream.IntStream.range(0, 4).mapToObj(i ->
            new top.skyeyefast.mchjong.engine.Meld(top.skyeyefast.mchjong.engine.Meld.Type.OPEN_QUAD,
                List.of(i * 4, i * 4 + 1, i * 4 + 2, i * 4 + 3), 1, i * 4)).toList();
        assertEquals(0, RiichiHud.summaryTileWidth(melds, 0, 63));
        int size = RiichiHud.summaryTileWidth(melds, 0, 143);
        assertTrue(size >= 5);
        assertTrue(melds.stream().mapToInt(meld -> TileGui.meldWidth(meld, 0, size) + 2).sum() - 2 <= 143);
        assertTrue(RiichiHud.summaryTileWidth(melds.subList(0, 1), 0, 63) >= 5);
        var added = new top.skyeyefast.mchjong.engine.Meld(top.skyeyefast.mchjong.engine.Meld.Type.ADDED_QUAD,
            List.of(4, 5, 6, 7), 1, 4);
        for (var part : MeldLayout.of(added, 0).parts()) {
            double depth = part.sideways() ? TileDimensions.SMALL.width() : TileDimensions.SMALL.height();
            int y = 26 + (int) Math.round((part.z() + TileDimensions.SMALL.height() / 2.0 - depth / 2) * 7 / TileDimensions.SMALL.width());
            assertTrue(y >= 22, "Added kan must clear the wind/score row");
            assertTrue(y + Math.round(depth * 7 / TileDimensions.SMALL.width()) < RiichiHud.seatedCardHeight(true, 7));
        }
    }

    @Test void defaultViewLooksOverTheHandFromTheStoolAndAimsAtTheFelt() {
        var settings = new TableSettings();
        assertEquals(TableGeometry.STOOL_DISTANCE, settings.cameraDistance);
        double pitch = Math.toRadians(settings.cameraPitch());
        assertEquals(TableGeometry.FELT_Y, settings.cameraHeight
            - Math.tan(pitch) * (settings.cameraDistance - TableSettings.CAMERA_TARGET_Z), 1e-6);
        for (int side = 0; side < 4; side++) {
            var position = TableGeometry.world(net.minecraft.core.BlockPos.ZERO,
                TableGeometry.orient(0, settings.cameraHeight, settings.cameraDistance, side));
            var stool = TableGeometry.stool(net.minecraft.core.BlockPos.ZERO, side);
            assertEquals(stool.getX() + .5, position.x);
            assertEquals(stool.getZ() + .5, position.z);
        }
    }

    @Test void seatedFovAdaptsToAspectRatioAndPreservesWiderPlayerSettings() {
        var settings = new TableSettings();
        assertTrue(settings.cameraFov(70, 4.0 / 3) > settings.cameraFov(70, 16.0 / 10));
        assertEquals(110, settings.cameraFov(110, 4.0 / 3));
    }

    @Test void immersiveSeatsFollowTheViewerAndSanmaLeavesNoEmptyOpponent() {
        for (int players : new int[]{3, 4}) for (int viewer = 0; viewer < players; viewer++) {
            assertEquals(0, TableBoard.side(viewer, viewer, players));
            assertEquals(1, TableBoard.side((viewer + 1) % players, viewer, players));
            assertEquals(3, TableBoard.side((viewer + players - 1) % players, viewer, players));
            if (players == 4) assertEquals(2, TableBoard.side((viewer + 2) % players, viewer, players));
        }
    }

    @Test void livePresentationUsesPerspectiveWithoutReplayDiscardColors() {
        var id = java.util.UUID.randomUUID();
        var game = TableLayoutTest.startSession(top.skyeyefast.mchjong.engine.RiichiPreset.TENHOU_4, id);
        var state = TableBoardState.live(game.view(id));
        assertFalse(state.dimTsumogiri());
        assertFalse(state.markTedashi());
        var board = new TableBoard(state, 20, 1260, 68, 620, 800, true);
        assertTrue(board.perspective());
    }

    @Test void foregroundPickingIncludesTileBodyAndKeepsTheDrawGapEmpty() {
        var player = new top.skyeyefast.mchjong.engine.RiichiView.Seat(false, "Viewer", true, false, false,
            25000, List.of(0, 4, 8), 8, List.of(), List.of(), List.of(), false, false, false);
        var hand = new TableHand(player, 0, 4, 1280, 752, 58, true, TableCanvas.toggleColumnRight());
        var drawn = hand.point(8);
        int halfHeight = Math.round(hand.tileWidth() * TileDimensions.SMALL.height() / TileDimensions.SMALL.width()) / 2;
        assertEquals(8, hand.pick(drawn.x(), drawn.y() + halfHeight + 5, -1),
            "The visible lower body belongs to the drawn tile");
        assertTrue(hand.contains(drawn.x(), drawn.y() + halfHeight + 5));
        var previous = hand.point(4);
        assertEquals(top.skyeyefast.mchjong.engine.Tile.ABSENT, hand.pick(previous.x() + hand.tileWidth() / 2 + 15, previous.y(), -1),
            "The deliberate draw gap must not submit a discard");
        assertEquals(8, hand.pick(drawn.x(), drawn.y() - halfHeight - 8, 8),
            "The raised selection remains clickable");
        assertEquals(hand.point(0).y(), previous.y(), "Resting hand tiles share one baseline");
        assertEquals(previous.y(), drawn.y(), "The drawn slot uses the same tile height");
        assertEquals(drawn.y() - 11, hand.point(8, 8, -1).y(), "Discard starts at the selected tile's raised pose");
        assertEquals(top.skyeyefast.mchjong.engine.Tile.ABSENT,
            hand.pick(drawn.x() + hand.tileWidth() / 2 + 1, drawn.y(), -1), "No invisible side extrusion is clickable");
    }

    @Test void chineseForegroundHandsClearLeftMeldsAndKeepPickingAligned() {
        for (var variant : List.of(top.skyeyefast.mchjong.engine.MahjongVariant.MCR,
                top.skyeyefast.mchjong.engine.MahjongVariant.SICHUAN, top.skyeyefast.mchjong.engine.MahjongVariant.TAIWAN)) {
            int capacity = variant == top.skyeyefast.mchjong.engine.MahjongVariant.TAIWAN ? 17 : 14;
            int flowerLimit = variant == top.skyeyefast.mchjong.engine.MahjongVariant.SICHUAN ? 0 : 8;
            for (int count = 0; count <= capacity / 3; count++) for (int flowers = 0; flowers <= flowerLimit; flowers++) {
                var melds = java.util.stream.IntStream.range(0, count).mapToObj(i ->
                    new top.skyeyefast.mchjong.engine.Meld(top.skyeyefast.mchjong.engine.Meld.Type.OPEN_QUAD,
                        List.of(i * 4, i * 4 + 1, i * 4 + 2, i * 4 + 3), 3, i * 4)).toList();
                var tiles = java.util.stream.IntStream.range(32, 32 + capacity - 3 * count).boxed().toList();
                var bonusTiles = java.util.Collections.nCopies(flowers, 136);
                var hand = new TableHand(tiles, tiles.getLast(), melds, bonusTiles, 0, 4, 1280, 740, 58, true, variant, false,
                    TableCanvas.toggleColumnRight());
                var first = hand.point(tiles.getFirst());
                if (count == 0 && flowers == 0) assertEquals(640, hand.centerX(), 1, "An empty public area leaves the hand centered");
                assertTrue(hand.centerX() >= 639);
                assertTrue(hand.point(tiles.getLast()).x() + hand.tileWidth() / 2 <= 1256);
                for (int tile : tiles) {
                    var point = hand.point(tile);
                    assertEquals(tile, hand.pick(point.x(), point.y(), -1));
                    assertEquals(first.y(), point.y());
                }
            }
        }
    }

    @Test void immersiveActionLayoutFillsBottomRowFirstAndLeftAlignsRemainderAbove() {
        var wrapped = TableActionLayout.of(5, 1280, 800, 632, true, 0, TableCanvas.units(65, true));
        assertEquals(4, wrapped.columns());
        assertEquals(wrapped.left(), wrapped.x(0));
        assertEquals(wrapped.top(), wrapped.y(0));
        for (int i = 1; i < 5; i++) {
            assertEquals(wrapped.left() + (i - 1) * (wrapped.width() + wrapped.gap()), wrapped.x(i));
            assertEquals(wrapped.top() + wrapped.height() + wrapped.gap(), wrapped.y(i));
        }
        var single = TableActionLayout.of(3, 1280, 800, 632, true, 0);
        assertEquals(3, single.columns());
        for (int i = 0; i < 3; i++) {
            assertEquals(single.left() + i * (single.width() + single.gap()), single.x(i));
            assertEquals(single.top(), single.y(i));
        }
        var seated = TableActionLayout.of(4, 480, 270, 220, false, 0);
        assertEquals(3, seated.columns());
        assertEquals(seated.top(), seated.y(0));
        assertEquals(seated.top(), seated.y(2));
        assertEquals(seated.left(), seated.x(3));
        assertEquals(seated.top() + seated.height() + seated.gap(), seated.y(3));
    }

    @Test void immersiveWashizuCallPagesFitBetweenTheTogglesAndGlassRailWithSeatCardsHidden() {
        int scale = TableCanvas.WIDTH / 320;
        int collapsedEdge = 26 * scale, expandedEdge = (4 + (320 - 28) / 3) * scale;
        double insideRail = TableImmersiveTable.outerRail(1)
            - TableImmersiveTable.dimensions(MahjongVariant.RIICHI).height() * TableImmersiveTable.WORLD_SCALE / 2;
        int railX = (int) TableProjection.project(insideRail, 0, 0).x();
        for (int toggleRight : new int[]{collapsedEdge, expandedEdge}) {
            // Twelve material-distinct chi choices and Pass fill more than one page.
            var layout = TableActionLayout.immersiveCalls(13, 632, collapsedEdge, toggleRight, scale).callRows(2);
            int columns = layout.columns();
            assertEquals(toggleRight == collapsedEdge ? 4 : 3, columns);
            assertTrue(layout.callX(0) >= Math.max(toggleRight, TableCanvas.WIDTH - railX) + layout.gap());
            assertTrue(layout.callX(columns - 1) + layout.width() + layout.gap() <= railX, "The upper row clears the glass rail");
            assertTrue(layout.callX(columns) >= toggleRight + layout.gap());
            assertEquals(TableCanvas.WIDTH - 8 * scale, layout.callX(2 * columns - 1) + layout.width());
        }
        // The narrowest grid still has places for Ron, one call, the page button and Pass.
        var narrow = new TableActionLayout(1, 200, 90, 20, 1040, 400, 90, 1);
        int rows = narrow.callRowCount(true, 2);
        var paged = narrow.callRows(rows);
        assertEquals(4, rows);
        for (int slot = 0; slot < rows; slot++) {
            assertEquals(490 - (rows - slot) * 110 + 20, paged.y(slot));
            if (slot < rows - 1) assertTrue(paged.callX(slot) + paged.width() <= railX, "Every upper row clears the glass rail");
        }
    }

    @Test void immersiveDiscardsLandExactlyAndKeepDistinctUncoloredTrajectories() {
        var start = new TableProjection.Point(600, 680);
        var end = TableProjection.seat(0, -80, 165, new ImmersiveTable(TileDimensions.SMALL).thickness(32));
        for (boolean tsumogiri : new boolean[]{false, true}) {
            assertEquals(start, ImmersiveMotion.interpolate(start, end, ImmersiveMotion.smooth(0), 0, tsumogiri));
            assertEquals(end, ImmersiveMotion.interpolate(start, end, ImmersiveMotion.smooth(1), 1, tsumogiri));
        }
        var tedashi = ImmersiveMotion.interpolate(start, end, .5, .5, false);
        var tsumogiri = ImmersiveMotion.interpolate(start, end, .5, .5, true);
        assertTrue(tedashi.y() < tsumogiri.y(), "Tedashi has a higher arc");
        assertTrue(ImmersiveMotion.duration(true) < ImmersiveMotion.duration(false));
        assertEquals(TileDimensions.SMALL.depth() / TileDimensions.SMALL.width(), new ImmersiveTable(TileDimensions.SMALL).thickness(32) / 32, 1e-6);
        var hidden = new top.skyeyefast.mchjong.engine.RiichiView.Seat(false, "Opponent", true, false, false,
            25000, java.util.Collections.nCopies(14, top.skyeyefast.mchjong.engine.Tile.HIDDEN),
            top.skyeyefast.mchjong.engine.Tile.HIDDEN, List.of(), List.of(), List.of(), false, false, false);
        assertEquals(6.5 * TableImmersiveTable.dimensions(top.skyeyefast.mchjong.engine.MahjongVariant.RIICHI).width() * 320 + RiichiTableScene.DRAW_GAP * 160, TableImmersiveTable.discardSourceX(TableBoardState.seat(hidden), 1, 0, 4, 60, true), 1e-6);
        assertEquals(-RiichiTableScene.DRAW_GAP * 160, TableImmersiveTable.discardSourceX(TableBoardState.seat(hidden), 1, 0, 4, 60, false), 1e-6);
    }

    @Test void immersiveCardsStayOnTheFixedCanvasPerimeterAndClearEveryRiver() {
        for (var rules : List.of(top.skyeyefast.mchjong.engine.RiichiPreset.TENHOU_4, top.skyeyefast.mchjong.engine.RiichiPreset.TENHOU_3)) {
            var id = java.util.UUID.randomUUID();
            var game = TableLayoutTest.startSession(rules, id);
            var view = game.view(id);
            int left = 20, right = 1260, top = 68, bottom = 620;
            var board = new TableBoard(TableBoardState.live(view), left, right, top, bottom, 800, true);
            assertTrue(board.perspective());
            double tileWidth = TableImmersiveTable.dimensions(MahjongVariant.RIICHI).width()
                * TableImmersiveTable.WORLD_SCALE;
            assertTrue(TableImmersiveTable.riverStart(tileWidth) > 3 * tileWidth,
                "Adjacent six-tile immersive rivers must clear each other at the corners");
            var local = board.card(view.viewerSeat());
            assertTrue(local.x() < TableCanvas.WIDTH / 4, "Local plaque belongs on the lower-left perimeter");
            assertTrue(local.y() > bottom - 80);
            for (int seat = 0; seat < rules.players(); seat++) {
                var area = board.riverArea(seat);
                assertTrue(area.x() >= left && area.right() <= right, area.toString());
                assertTrue(area.y() >= top && area.bottom() <= bottom, area.toString());
                for (int other = 0; other < rules.players(); other++) {
                    var seatCard = board.card(other);
                    assertTrue(seatCard.right() <= area.x() || seatCard.x() >= area.right()
                        || seatCard.bottom() <= area.y() || seatCard.y() >= area.bottom(),
                        "Seat cards must clear all rivers: " + other + " " + seatCard + " / " + seat + " " + area);
                }
            }
        }
    }

    @Test void riichiSettlementSplitsHandHonbaAndDepositPointsPerWinner() {
        var base = TableLayoutTest.startSession(RiichiPreset.TENHOU_4, java.util.UUID.randomUUID()).view(null);
        var richScore = new HandScore(3, 30, 0, 3900, 0, 0, List.of(new HandScore.Yaku("Richi", 1, false)), 0);
        var secondScore = new HandScore(4, 30, 0, 8000, 0, 0, List.of(new HandScore.Yaku("Richi", 1, false)), 0);
        var ron = new RiichiView(base.tableId(), base.revision() + 1, base.decision(), base.handNumber(), base.rules(),
            RiichiView.Phase.HAND_END, 0, 0, 0, 2, 0, 0, 0, 0, base.wall(), null, base.seats(), List.of(),
            List.of(new RiichiView.Win(2, 1, 0, richScore), new RiichiView.Win(3, 1, 0, secondScore)),
            "ron", List.of(0, -13500, 5500, 8000), List.of(), List.of(), base.timeControl(), base.clocks(),
            List.of(), base.playerHandVisibility(), false, null, null, null, false, 0, java.util.Map.of(),
            base.externalBots(), null, List.of(), null);
        var ronResult = TableResultState.riichi(ron);
        var first = ronResult.wins().get(0);
        assertEquals(3900L, first.points());
        assertEquals(2, first.notes().size());
        assertEquals(600L, noteAmount(first.notes().get(0), "ui.mchjong.result_honba"));
        assertEquals(1000L, noteAmount(first.notes().get(1), "ui.mchjong.result_deposits"));
        assertEquals(ron.deltas().get(2).longValue(), first.points()
            + noteAmount(first.notes().get(0), "ui.mchjong.result_honba")
            + noteAmount(first.notes().get(1), "ui.mchjong.result_deposits"));
        var second = ronResult.wins().get(1);
        assertEquals(8000L, second.points());
        assertTrue(second.notes().isEmpty());

        var tsumoScore = new HandScore(3, 30, 0, 0, 2000, 1000, List.of(new HandScore.Yaku("Richi", 1, false)), 0);
        var tsumo = new RiichiView(base.tableId(), base.revision() + 2, base.decision(), base.handNumber(), base.rules(),
            RiichiView.Phase.HAND_END, 0, 0, 0, 1, 0, 0, 0, 0, base.wall(), null, base.seats(), List.of(),
            List.of(new RiichiView.Win(1, -1, 0, tsumoScore)),
            "tsumo", List.of(-2100, 6300, -1100, -1100), List.of(), List.of(), base.timeControl(), base.clocks(),
            List.of(), base.playerHandVisibility(), false, null, null, null, false, 0, java.util.Map.of(),
            base.externalBots(), null, List.of(), null);
        var tsumoResult = TableResultState.riichi(tsumo);
        var tsumoWin = tsumoResult.wins().getFirst();
        assertEquals(4000L, tsumoWin.points());
        assertEquals(2, tsumoWin.notes().size());
        assertEquals(tsumo.deltas().get(1).longValue(), tsumoWin.points()
            + noteAmount(tsumoWin.notes().get(0), "ui.mchjong.result_honba")
            + noteAmount(tsumoWin.notes().get(1), "ui.mchjong.result_deposits"));
    }

    @Test void chineseAutomaticWallTilesRiseAtTheDealWhileOrdinaryWallsStayInPlace() {
        var model = McrTableAdapter.model(new top.skyeyefast.mchjong.engine.McrGame(711).view(0));
        var tableId = java.util.UUID.randomUUID();
        var incarnation = java.util.UUID.randomUUID();
        var wall = ChineseTableScene.build(model).stream()
            .filter(piece -> piece.area() == ChineseTableScene.Area.WALL).findFirst().orElseThrow();

        var automatic = new TableAnimation();
        automatic.accept(model.board(), automatic.world(model), tableId, incarnation, 1, 1, true, true,
            top.skyeyefast.mchjong.engine.TableSession.DEAL_TICKS, 100, false);
        assertTrue(automatic.lifting(100));
        assertEquals(wall.position().y - WallLift.DEPTH, automatic.worldPose(wall, 100).position().y, 1e-6);
        long finished = WallLift.finish(100);
        assertFalse(automatic.lifting(finished));
        assertEquals(wall.position().y, automatic.worldPose(wall, finished).position().y, 1e-6);

        var ordinary = new TableAnimation();
        ordinary.accept(model.board(), ordinary.world(model), tableId, incarnation, 1, 1, true, false, 0, 100, false);
        assertFalse(ordinary.lifting(100));
        assertEquals(wall.position().y, ordinary.worldPose(wall, 100).position().y, 1e-6);

        var quick = new TableAnimation();
        quick.accept(model.board(), quick.world(model), tableId, incarnation, 1, 1, true, true,
            top.skyeyefast.mchjong.engine.TableSession.QUICK_DEAL_TICKS, 100, false);
        assertTrue(quick.dealing(100));
        assertEquals(0, quick.dealProgress(0, 0, 460), 1e-9);
        assertTrue(quick.dealProgress(0, 0, 610) > 0);
        assertEquals(1, quick.dealProgress(0, 13, 1299), 1e-9);
        assertTrue(quick.dealing(1299));
        assertFalse(quick.dealing(1300));
        assertEquals(1, quick.dealProgress(0, 0, 1300), 1e-9);
    }

    private static long noteAmount(Component component, String expectedKey) {
        var translated = assertInstanceOf(TranslatableContents.class, component.getContents());
        assertEquals(expectedKey, translated.getKey());
        return ((Number) translated.getArgs()[0]).longValue();
    }
}
