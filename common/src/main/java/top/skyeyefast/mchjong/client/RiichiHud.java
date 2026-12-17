package top.skyeyefast.mchjong.client;

import top.skyeyefast.mchjong.text.CountedText;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.engine.PlayerPresence;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.item.TileFacePreset;
import top.skyeyefast.mchjong.item.TileMaterial;
import top.skyeyefast.mchjong.world.BotServiceState;

/** Edge-aligned, compact information. Detailed counts and status belong in hover text, not over the hand. */
final class RiichiHud {
    private static final String[] WINDS = {"east", "south", "west", "north"};
    private static final int INDICATOR_DEPTH = 2;
    private static final int CORNER_TILE = 11, CORNER_SLOTS = 5, CORNER_STICK = 16;
    private static final int CORNER_TILE_HEIGHT = Math.round(CORNER_TILE * TileDimensions.LARGE.ratio()) + INDICATOR_DEPTH;
    private record Region(int x, int y, int width, int height, Component text) {
        boolean contains(double px, double py) { return px >= x && px < x + width && py >= y && py < y + height; }
    }
    private record Corner(int margin, int width, int height, float scale, boolean dora, boolean deposits, Component label) {
        int right() { return margin + Math.round(width * scale); }
        int bottom() { return margin + Math.round(height * scale); }
    }
    private record SeatText(Component name, Component ready, Component role, Component line, Component hover,
                            PlayerPresence presence, boolean disconnected) {
        boolean fitsInline(Font font, int width) {
            int nameWidth = font.width(name), readyWidth = font.width(ready), lineWidth = font.width(line);
            return (nameWidth == 0 ? 0 : nameWidth + 14)
                + (readyWidth == 0 ? 0 : readyWidth + 4) + (lineWidth == 0 ? 0 : lineWidth + 4) <= width;
        }
    }
    private final List<Region> regions = new ArrayList<>();
    private boolean cardsVisible;
    private RiichiView furitenView;
    private boolean furiten;
    void clear() { regions.clear(); cardsVisible = false; }
    boolean cardsVisible() { return cardsVisible; }
    int bottom() { return regions.stream().mapToInt(region -> region.y() + region.height()).max().orElse(34); }

    static int seatedContentTop() {
        var settings = TableSettings.get();
        if (settings.show(TableSettings.Information.SEAT_CARDS)) return SEATED_CONTENT_TOP;
        if (settings.show(TableSettings.Information.ROUND_STATUS)
            && (settings.show(TableSettings.Information.ROUND) || settings.show(TableSettings.Information.REMAINING)))
            return 6 + HEADER_HEIGHT + 4;
        if (settings.showRemainingWithoutHeader()) return TableHud.SEATED_REMAINING_BOTTOM + 4;
        return 4;
    }

    static int immersiveCornerBottom(Font font, RiichiView view) {
        var corner = immersiveCorner(font, view, TableSettings.get());
        return corner == null ? 0 : corner.bottom();
    }

    private static Corner immersiveCorner(Font font, RiichiView view, TableSettings settings) {
        if (TableResults.available(view) || !settings.show(TableSettings.Information.ROUND_STATUS)) return null;
        boolean deposits = settings.show(TableSettings.Information.DEPOSITS), dora = settings.show(TableSettings.Information.DORA);
        Component label = Component.empty();
        int width, height;
        if (dora || deposits) {
            width = cornerWidth(font, view.honba(), view.riichiSticks(), dora, deposits);
            height = cornerHeight(dora, deposits);
        } else if (showWashizuLedger(view, settings)) {
            label = settings.show(TableSettings.Information.ROUND) ? washizuSeries(view.washizu())
                : Component.translatable("washizu.mchjong.ledger_title");
            width = Math.max(TableCanvas.PORTRAIT, font.width(label) + 12);
            height = font.lineHeight + 12;
        } else return null;
        float unit = TableCanvas.interfaceScale(true);
        int margin = Math.round(4 * unit);
        if (view.washizu() != null) {
            // The left rail carries readable glass tiles right up to its far end.
            int available = TableCanvas.sideSeatWidth(margin, Math.round(height * unit), width, margin);
            unit = Math.min(unit, available / (float) width);
        }
        return new Corner(margin, width, height, unit, dora, deposits, label);
    }

    static boolean compactToolbar() {
        // Keep the full captions, but trim padding before the controls reach the opposite glass tiles.
        return TableCanvas.units(24, true) > 68;
    }
    List<ScreenRectangle> bounds() {
        return regions.stream().map(region -> new ScreenRectangle(region.x(), region.y(), region.width(), region.height())).toList();
    }
    boolean contains(double x, double y) { return regions.stream().anyMatch(region -> region.contains(x, y)); }
    int hintHalfWidth(int center, int bottom, int halfWidth, int height) {
        for (var region : regions) if (region.y() < bottom && region.y() + region.height() > bottom - height) {
            if (region.x() > center) halfWidth = Math.min(halfWidth, region.x() - center - 4);
            else if (region.x() + region.width() < center)
                halfWidth = Math.min(halfWidth, center - region.x() - region.width() - 4);
        }
        return halfWidth;
    }
    /**
     * Immersive, the indicators and the table deposits share one framed box in the top-left corner, drawn in
     * interface units so it keeps the seated size.
     */
    private void immersiveHeader(Font font, GuiGraphicsExtractor graphics, RiichiView view, Corner corner, List<Integer> indicators,
                                 Component details, Component ledger, TileFacePreset preset, TileAppearance appearance) {
        boolean showTiles = corner.dora() || corner.deposits();
        graphics.pose().pushMatrix();
        graphics.pose().translate(corner.margin(), corner.margin());
        graphics.pose().scale(corner.scale(), corner.scale());
        if (showTiles) cornerHeader(font, graphics, indicators, view.honba(), view.riichiSticks(),
            corner.dora(), corner.deposits(), preset, appearance);
        else {
            MahjongUi.panel(graphics, 0, 0, corner.width(), corner.height());
            graphics.text(font, corner.label(), 6, 6, MahjongUi.TEXT, true);
        }
        graphics.pose().popMatrix();
        regions.add(new Region(corner.margin(), corner.margin(), corner.right() - corner.margin(),
            corner.bottom() - corner.margin(), showTiles ? details : ledger));
    }

    private static int cornerSticksWidth(Font font, String honba, String riichiSticks) {
        return 2 * (CORNER_STICK + 2) + font.width(honba) + 6 + font.width(riichiSticks);
    }

    static int cornerWidth(Font font, int honba, int riichi, boolean dora, boolean deposits) {
        int sticks = deposits ? cornerSticksWidth(font, "×" + honba, "×" + riichi) : 0;
        return Math.max(dora ? CORNER_SLOTS * CORNER_TILE : 0, sticks) + 12;
    }

    static int cornerHeight(boolean dora, boolean deposits) {
        return 12 + (dora ? CORNER_TILE_HEIGHT : 0) + (dora && deposits ? 4 : 0) + (deposits ? 8 : 0);
    }

    /** Draws the compact indicator and deposit panel in interface units. */
    static int[] cornerHeader(Font font, GuiGraphicsExtractor graphics, List<Integer> indicators, int honbaCount, int riichiCount,
                              boolean dora, boolean deposits, TileFacePreset preset, TileMaterial material, DyeColor dye, Identifier backPreset) {
        return cornerHeader(font, graphics, indicators, honbaCount, riichiCount, dora, deposits, preset,
            TileAppearance.uniform(material, dye, backPreset));
    }

    static int[] cornerHeader(Font font, GuiGraphicsExtractor graphics, List<Integer> indicators, int honbaCount, int riichiCount,
                              boolean dora, boolean deposits, TileFacePreset preset, TileAppearance appearance) {
        String honba = "×" + honbaCount, riichiSticks = "×" + riichiCount;
        int tiles = dora ? CORNER_SLOTS * CORNER_TILE : 0;
        int sticks = deposits ? cornerSticksWidth(font, honba, riichiSticks) : 0;
        int width = cornerWidth(font, honbaCount, riichiCount, dora, deposits);
        int height = cornerHeight(dora, deposits);
        MahjongUi.panel(graphics, 0, 0, width, height);
        int y = 6;
        if (dora) {
            for (int slot = 0; slot < CORNER_SLOTS; slot++) {
                boolean shown = slot < indicators.size();
                TileGui.tile3d(graphics, shown ? indicators.get(slot) : -1, (width - tiles) / 2 + slot * CORNER_TILE, y, CORNER_TILE,
                    !shown, false, false, false, INDICATOR_DEPTH, preset, appearance);
            }
            y += CORNER_TILE_HEIGHT + 4;
        }
        if (deposits) {
            int x = (width - sticks) / 2;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath("mchjong", "hud/honba_stick"), x, y + 3, CORNER_STICK, 2);
            graphics.text(font, honba, x + CORNER_STICK + 2, y, MahjongUi.TEXT, true);
            x += CORNER_STICK + 2 + font.width(honba) + 6;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath("mchjong", "hud/riichi_stick"), x, y + 3, CORNER_STICK, 2);
            graphics.text(font, riichiSticks, x + CORNER_STICK + 2, y, MahjongUi.TEXT, true);
        }
        return new int[]{width, height};
    }

    Component tooltip(int x, int y) {
        return regions.stream().filter(region -> region.contains(x, y)).map(Region::text).findFirst().orElse(null);
    }

    private void seatedHeader(Font font, GuiGraphicsExtractor graphics, RiichiView view, int available, TileFacePreset preset,
                              TileAppearance appearance, List<Integer> indicators, Component details, Component ledger) {
        var settings = TableSettings.get();
        Component roundShort = Component.translatable("ui.mchjong.round.short",
            Component.translatable("wind.mchjong." + WINDS[Math.min(3, view.round() / view.rules().players())]),
            view.round() % view.rules().players() + 1);
        Component title = settings.show(TableSettings.Information.ROUND)
            ? (view.washizu() != null && view.washizu().totalHanchan() > 1
                ? Component.translatable("washizu.mchjong.round_in_series", view.washizu().hanchan(), roundShort)
                : roundShort)
            : settings.show(TableSettings.Information.RULES) ? Component.translatable(view.rules().custom()
                ? "rules.mchjong.custom" : view.rules().preset().presetKey()) : Component.empty();
        boolean showRemaining = settings.show(TableSettings.Information.REMAINING);
        Component remaining = showRemaining ? CountedText.of("ui.mchjong.remaining", 0, view.remaining()) : Component.empty();
        boolean deposits = settings.show(TableSettings.Information.DEPOSITS);
        if (title.getString().isEmpty() && !showRemaining && !deposits && indicators.isEmpty()) {
            if (!showWashizuLedger(view, settings)) return;
            title = Component.translatable("washizu.mchjong.ledger_title");
            details = ledger;
        }

        String honba = "×" + view.honba(), riichiSticks = "×" + view.riichiSticks();
        int countSpan = font.width(honba) + font.width(riichiSticks) + 6;
        int depositGap = 8, stickWidth = STICK_WIDTH;
        int depositSpan = deposits ? 2 * stickWidth + countSpan + depositGap : 0;
        int indicatorWidth = 14, indicatorSpan = indicatorSpan(indicators.size(), indicatorWidth);
        int inset = 14, gap = 4;
        int labelWidth = Math.max(font.width(title), font.width(remaining) + (deposits ? depositSpan + gap : 0));
        int preferredWidth = Math.max(160, inset + labelWidth + (indicators.isEmpty() ? 0 : gap + indicatorSpan));
        boolean compactHeader = preferredWidth > available;
        int headerWidth = Math.min(preferredWidth, available);
        if (compactHeader) {
            if (showRemaining) remaining = Component.translatable("ui.mchjong.remaining.short", view.remaining());
            depositGap = 4;
            stickWidth = headerWidth - inset - countSpan - depositGap >= 40 ? 20 : 10;
            depositSpan = deposits ? 2 * stickWidth + countSpan + depositGap : 0;
            if (!indicators.isEmpty()) {
                int labels = Math.max(font.width(title), font.width(remaining));
                indicatorWidth = Math.clamp((headerWidth - inset - labels - gap) / indicators.size(), 6, 8);
            }
            indicatorSpan = indicatorSpan(indicators.size(), indicatorWidth);
        }

        int headerHeight = compactHeader && deposits ? HEADER_HEIGHT + 2 : HEADER_HEIGHT;
        MahjongUi.panel(graphics, 8, 6, headerWidth, headerHeight);
        int indicatorX = headerWidth - indicatorSpan;
        int labelRight = indicatorX - (indicators.isEmpty() ? 0 : gap);
        headerText(font, graphics, title, compactHeader ? 10 : 12, labelRight - 14, MahjongUi.TEXT);
        headerText(font, graphics, remaining, compactHeader ? 18 : 22,
            labelRight - 14 - (!compactHeader && deposits ? depositSpan + gap : 0), MahjongUi.MUTED);
        if (deposits) {
            float scale = Math.min(1f, (headerWidth - inset) / (float) depositSpan);
            int depositRight = compactHeader ? headerWidth : labelRight;
            graphics.pose().pushMatrix();
            graphics.pose().translate(depositRight - depositSpan * scale, compactHeader ? 26 : 22);
            graphics.pose().scale(scale, scale);
            stick(graphics, 0, 3, false, stickWidth);
            graphics.text(font, honba, stickWidth + 3, 0, MahjongUi.TEXT, true);
            int riichiX = stickWidth + 3 + font.width(honba) + depositGap;
            stick(graphics, riichiX, 3, true, stickWidth);
            graphics.text(font, riichiSticks, riichiX + stickWidth + 3, 0, MahjongUi.TEXT, true);
            graphics.pose().popMatrix();
        }
        regions.add(new Region(8, 6, headerWidth, headerHeight, details));
        if (!indicators.isEmpty()) {
            int tileY = 12, x = indicatorX;
            for (int tile : indicators) {
                TileGui.tile3d(graphics, tile, x, tileY, indicatorWidth, false, false, false, false,
                    INDICATOR_DEPTH, preset, appearance);
                x += indicatorWidth;
            }
            regions.addFirst(new Region(indicatorX, tileY, indicatorSpan, Math.round(indicatorWidth * TileDimensions.LARGE.ratio()) + INDICATOR_DEPTH,
                Component.translatable("ui.mchjong.result_indicators")));
        }
    }

    private static int indicatorSpan(int count, int tileWidth) {
        return count * tileWidth;
    }

    private static void headerText(Font font, GuiGraphicsExtractor graphics, Component label, int y, int width, int color) {
        int textWidth = font.width(label);
        if (textWidth == 0) return;
        float scale = Math.min(1f, width / (float) textWidth);
        graphics.pose().pushMatrix();
        graphics.pose().translate(14, y);
        graphics.pose().scale(scale, scale);
        graphics.text(font, label, 0, 0, color, false);
        graphics.pose().popMatrix();
    }

    void render(Font font, GuiGraphicsExtractor graphics, RiichiView view, TableRoomView room, int width, TileFacePreset preset, TableBoard board) {
        render(font, graphics, view, room, null, width, preset, TileMaterial.BONE, null,
            TileBackPresets.DEFAULT, board, false);
    }

    void render(Font font, GuiGraphicsExtractor graphics, RiichiView view, TableRoomView room, BotServiceState botService,
                int width, TileFacePreset preset,
                TileMaterial material, DyeColor dye, Identifier backPreset, TableBoard board, boolean differences) {
        render(font, graphics, view, room, botService, width, preset,
            TileAppearance.uniform(material, dye, backPreset), board, differences);
    }

    void render(Font font, GuiGraphicsExtractor graphics, RiichiView view, TableRoomView room, BotServiceState botService,
                int width, TileFacePreset preset, TileAppearance appearance, TableBoard board, boolean differences) {
        render(font, graphics, view, room, botService, width, board != null && board.perspective() ? TableCanvas.HEIGHT : 0,
            preset, appearance, board, differences);
    }

    void render(Font font, GuiGraphicsExtractor graphics, RiichiView view, TableRoomView room, BotServiceState botService,
                int width, int height, TileFacePreset preset, TileAppearance appearance, TableBoard board, boolean differences) {
        clear();
        TableSettings settings = TableSettings.get();
        boolean washizu = view.washizu() != null;
        boolean seated = board == null;
        var corner = seated ? null : immersiveCorner(font, view, settings);
        if (!TableResults.available(view)) {
            if (settings.show(TableSettings.Information.ROUND_STATUS) && (seated || corner != null)) {
                Component ledger = washizu ? washizuLedgerTooltip(view.washizu(), settings) : Component.empty();
                Component details = Component.translatable(view.rules().translationKey()).append("\n").append(RiichiTableScreen.roundName(view))
                    .append("\n").append(CountedText.of("ui.mchjong.table_deposits", 1, view.honba(), view.riichiSticks()));
                if (showWashizuLedger(view, settings)) details = details.copy().append("\n").append(ledger);
                var indicators = new ArrayList<Integer>();
                if (settings.show(TableSettings.Information.DORA)) for (int i = 0; i < 5; i++) {
                    int index = view.wall().size() - 5 - 2 * i;
                    if (index >= 0 && view.wall().get(index) >= 0) indicators.add(view.wall().get(index));
                }
                if (seated) seatedHeader(font, graphics, view, TableHud.seatedHeaderWidth(width),
                    preset, appearance, indicators, details, ledger);
                else immersiveHeader(font, graphics, view, corner, indicators, details, ledger, preset, appearance);
            } else if (seated && settings.showRemainingWithoutHeader()) {
                var remaining = TableHud.seatedRemaining(font, graphics, width, view.remaining());
                regions.add(new Region(remaining.left(), remaining.top(), remaining.width(), remaining.height(),
                    CountedText.of("ui.mchjong.remaining", 0, view.remaining())));
            }
        }
        int seatedCardWidth = (width - 16 - (view.seats().size() - 1) * 4) / view.seats().size();
        boolean reveal = view.exhaustiveDraw();
        boolean seatsVisible = settings.show(TableSettings.Information.SEAT_CARDS) && (reveal
            || settings.show(TableSettings.Information.NAMES) || settings.show(TableSettings.Information.WINDS)
            || washizu && settings.show(TableSettings.Information.ROLES)
            || settings.show(TableSettings.Information.POINTS) || settings.show(TableSettings.Information.RANKS)
            || settings.show(TableSettings.Information.STATUS) || settings.show(TableSettings.Information.MELDS));
        cardsVisible = seatsVisible;
        boolean labelsOnCards = board != null && board.perspective() && settings.panelText == TableSettings.PanelText.VIEWER;
        boolean immersive = board != null && board.perspective();
        var labels = new ArrayList<SeatText>(view.seats().size());
        for (int seat = 0; seatsVisible && seat < view.seats().size(); seat++) {
            var player = view.seats().get(seat);
            PlayerPresence presence = room != null && seat < room.seats().size() ? room.seats().get(seat).presence() : null;
            boolean disconnected = player.occupied() && !player.bot() && presence == PlayerPresence.DISCONNECTED;
            Component wind = Component.translatable("wind.mchjong." + WINDS[Math.floorMod(seat - view.dealer(), view.rules().players())]);
            Component role = washizu ? RiichiClientDefinition.washizuRole(seat) : null;
            Component seatRole = role != null && settings.show(TableSettings.Information.ROLES) ? role : Component.empty();
            Component name = cardName(view, seat);
            Component ready = reveal ? RiichiDrawReveal.status(player.exposed()).withColor(RiichiDrawReveal.color(player.exposed()))
                : Component.empty();
            Component shortLine = Component.empty();
            Component hover = RiichiTableScreen.playerName(view, seat).copy();
            if (room != null && seat < room.seats().size() && room.seats().get(seat).participant().externalBotId() != null)
                hover = RoomMembers.botName(room, view.externalBots(), seat);
            String botError = botService == null || seat >= botService.seatErrors().size()
                ? null : botService.seatErrors().get(seat);
            if (botError != null) {
                name = name.copy().append(" !");
                hover = hover.copy().append("\n").append(Component.translatable("bot.mchjong.service." + botError));
            }
            if (settings.show(TableSettings.Information.WINDS)) {
                if (seatRole.getString().isEmpty()) shortLine = Component.translatable("wind.mchjong." + WINDS[Math.floorMod(seat - view.dealer(), view.rules().players())] + ".short");
                hover = hover.copy().append("  ").append(wind);
            }
            if (!seatRole.getString().isEmpty()) hover = hover.copy().append("\n").append(seatRole);
            if (settings.show(TableSettings.Information.POINTS)) {
                shortLine = shortLine.copy().append(shortLine.getString().isEmpty() ? "" : " ")
                    .append(TablePointDisplay.component(view, seat, differences));
                hover = hover.copy().append("\n").append(CountedText.of("ui.mchjong.points", 0, player.points()));
            }
            if (settings.show(TableSettings.Information.RANKS)) {
                long rank = 1 + view.seats().stream().filter(other -> other.points() > player.points()).count();
                hover = hover.copy().append("  ").append(Component.translatable("ui.mchjong.rank", rank));
            }
            if (reveal) hover = hover.copy().append("\n").append(ready);
            if (player.occupied() && (!player.bot() || player.entityBot()) && presence == PlayerPresence.AWAY) {
                if (!immersive) shortLine = appendStatus(shortLine, Component.translatable("room.mchjong.away.short"));
                hover = hover.copy().append("\n").append(Component.translatable("room.mchjong.away"));
            } else if (disconnected) {
                if (!immersive) shortLine = appendStatus(shortLine, Component.translatable("room.mchjong.disconnected.short"));
                hover = hover.copy().append("\n").append(RoomMembers.presence(presence));
            }
            labels.add(new SeatText(name, ready, seatRole, shortLine, hover, presence, disconnected));
        }
        boolean namesBesidePoints = seated && washizu && settings.show(TableSettings.Information.ROLES)
            && labels.stream().allMatch(label -> label.fitsInline(font, seatedCardWidth - 10));
        for (int seat = 0; seat < labels.size(); seat++) {
            var player = view.seats().get(seat);
            var participant = room != null && seat < room.seats().size() ? room.seats().get(seat).participant() : null;
            var seatText = labels.get(seat);
            Component name = seatText.name(), ready = seatText.ready(), seatRole = seatText.role(), shortLine = seatText.line();
            boolean disconnected = seatText.disconnected();
            int cardWidth = seatedCardWidth;
            int x = 8 + seat * (cardWidth + 4);
            boolean meldSummary = seated && !reveal && settings.show(TableSettings.Information.MELDS) && !player.melds().isEmpty();
            int summaryWidth = meldSummary ? summaryTileWidth(player.melds(), seat, cardWidth - 10) : 0;
            int roleOffset = seated && !seatRole.getString().isEmpty() ? ROLE_LINE_HEIGHT : 0;
            // With a role line, points share the name row when every name still fits, so the cards stay two lines
            // tall; a meld summary always keeps them there to stay above the far glass rail.
            boolean inlinePoints = roleOffset > 0 && (namesBesidePoints || meldSummary);
            int cardHeight = seatedCardHeight(meldSummary, summaryWidth) + (inlinePoints ? 0 : roleOffset);
            if (inlinePoints && !meldSummary) cardHeight += 2; // The riichi marker sits just beneath the role line.
            int top = reveal ? 32 : CARD_TOP;
            if (board != null) {
                var card = board.card(seat);
                x = card.x(); top = card.y(); cardWidth = card.width(); cardHeight = card.height();
            }
            boolean turn = seat == view.turn() && settings.show(TableSettings.Information.TURN);
            if (!immersive) TableHud.surface(graphics, x, top, cardWidth, cardHeight, false, seat == view.viewerSeat(), turn);
            boolean riichi = !reveal && player.riichi() && settings.show(TableSettings.Information.STATUS);
            if (riichi && !immersive) graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath("mchjong", "hud/riichi_stick"),
                x + cardWidth - 28, top + (inlinePoints ? 21 : 3), 24, 2);
            if (board != null) {
                if (board.perspective()) {
                    float unit = TableCanvas.interfaceScale(true);
                    int side = TableBoard.side(seat, view.viewerSeat(), view.seats().size());
                    if (washizu && side == 2) {
                        int left = corner == null ? Math.round(4 * unit) : corner.right() + Math.round(4 * unit);
                        if (riichi) left = Math.max(left, corner == null ? Math.round((CORNER_STICK + 7) * unit)
                            : corner.right() + Math.round((CORNER_STICK + 6) * unit));
                        int right = TableToolbar.left(width, true, false, compactToolbar()) - Math.round(3 * unit);
                        cardWidth = Math.max(1, Math.min(Math.round(122 * unit), right - left));
                        x = Math.max(left, Math.min((width - cardWidth) / 2, right - cardWidth));
                        top = compactToolbar() ? 0 : Math.round(2 * unit);
                        // The role needs a second line; a canvas too small for it above the hand shrinks the text.
                        if (!seatRole.getString().isEmpty()) cardHeight = Math.max(1, Math.min(
                            Math.round(2 * TableCanvas.NAME_STRIP * unit),
                            (int) Math.floor(TableImmersiveTable.oppositeHandTop() - unit) - top));
                    }
                    if (!seatRole.getString().isEmpty() && side == 0) {
                        top -= Math.round(5 * unit);
                        cardHeight += Math.round(4 * unit);
                    }
                    if (!seatRole.getString().isEmpty() && (side == 1 || side == 3)) {
                        cardHeight += Math.round(TableHud.SIDE_ROLE_HEIGHT * unit);
                        if (side == 3 && corner != null) top = Math.max(top, corner.bottom() + Math.round(unit));
                        int margin = Math.round((labelsOnCards ? 2 : 4) * unit);
                        cardWidth = TableCanvas.sideSeatWidth(top, cardHeight, 104, margin);
                        if (side == 1) x = width - margin - cardWidth;
                    }
                    if (reveal && (side == 0 || side == 2 && !washizu)) {
                        cardWidth += Math.round((font.width(ready) + 4) * unit);
                        if (side == 2) {
                            int switchWidth = font.width(Component.translatable("ui.mchjong.view_seated")) + 28;
                            int right = width - Math.round(switchWidth * unit);
                            x = Math.max(width / 2 + Math.round(18 * unit), right - cardWidth);
                            cardWidth = right - x;
                        }
                    }
                    var box = new ScreenRectangle(x, top, cardWidth, cardHeight);
                    TableHud.immersiveSeat(graphics, font, box, !reveal && !labelsOnCards && name.getString().isEmpty() ? shortLine : name,
                        ready, labelsOnCards ? shortLine : Component.empty(), seatRole,
                        disconnected ? MahjongUi.NEGATIVE : MahjongUi.TEXT, seat == view.viewerSeat(), turn,
                        side == 2,
                        (px, py, size) -> PlayerPortrait.draw(graphics, participant == null ? null : participant.id(), player.entityBot(), player.bot(), player.name(), px, py, size));
                    if (reveal && side != 0 && side != 2) cardHeight += Math.round(12 * unit);
                    if (riichi) {
                        // Below the opposite plate the glass hand starts immediately.
                        boolean beside = washizu && side == 2;
                        int stickWidth = Math.round((beside ? CORNER_STICK : 24) * unit);
                        int stickX = beside ? x - stickWidth - Math.round(3 * unit) : x + (cardWidth - stickWidth) / 2;
                        int stickY = beside ? top + cardHeight / 2 - Math.round(unit) : top + cardHeight + Math.round(3 * unit);
                        graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath("mchjong", "hud/riichi_stick"),
                            stickX, stickY, stickWidth, Math.round(2 * unit));
                    }
                    int marker = Math.round(6 * unit), markerX = x + cardWidth - marker, markerY = top;
                    if (disconnected) graphics.fill(markerX, markerY, markerX + marker, markerY + marker, MahjongUi.NEGATIVE);
                    else if (seatText.presence() == PlayerPresence.AWAY) graphics.outline(markerX, markerY, marker, marker, MahjongUi.MUTED);
                } else {
                    int inset = name.getString().isEmpty() ? 0 : PlayerPortrait.draw(graphics, participant == null ? null : participant.id(), player.entityBot(), player.bot(), player.name(), x + 4, top + 3, 14);
                    Component caption = name.getString().isEmpty() ? shortLine : name;
                    text(font, graphics, caption, x + 4 + inset, top + 6, cardWidth - 8 - inset,
                        disconnected ? MahjongUi.NEGATIVE : MahjongUi.TEXT);
                    if (board.scoresOnCards() && !name.getString().isEmpty()) text(font, graphics, shortLine, x + 4, top + 17,
                        cardWidth - 8, disconnected ? MahjongUi.NEGATIVE : turn ? MahjongUi.ACCENT : MahjongUi.MUTED);
                }
            } else {
                int pointWidth = inlinePoints ? Math.min(cardWidth - 10, font.width(shortLine)) : 0;
                int readyWidth = font.width(ready);
                int textWidth = cardWidth - 10 - (reveal ? readyWidth + 4 : 0) - (pointWidth > 0 ? pointWidth + 4 : 0);
                int inset = name.getString().isEmpty() || inlinePoints && textWidth - font.width(name) < 14 ? 0
                    : PlayerPortrait.draw(graphics, participant == null ? null : participant.id(), player.entityBot(), player.bot(), player.name(), x + 5, top + 2, 10);
                int nameWidth = Math.max(0, textWidth - inset);
                text(font, graphics, name, x + 5 + inset, top + 3, nameWidth,
                    disconnected ? MahjongUi.NEGATIVE : MahjongUi.TEXT);
                if (reveal) graphics.text(font, ready, x + 5 + inset
                    + (name.getString().isEmpty() ? 0 : Math.max(0, Math.min(font.width(name), nameWidth)) + 4), top + 3, MahjongUi.TEXT, true);
                if (roleOffset > 0) scaledLine(font, graphics, seatRole, x + 5, top + 12, cardWidth - 10,
                    disconnected ? MahjongUi.NEGATIVE : MahjongUi.MUTED);
                int pointColor = disconnected ? MahjongUi.NEGATIVE : turn ? MahjongUi.ACCENT : MahjongUi.MUTED;
                if (inlinePoints) scaledLine(font, graphics, shortLine, x + cardWidth - 5 - pointWidth, top + 3, pointWidth, pointColor);
                else text(font, graphics, shortLine, x + 5, top + 12 + roleOffset, cardWidth - 10, pointColor);
                if (meldSummary) {
                    int tileWidth = summaryWidth;
                    if (tileWidth == 0) text(font, graphics, CountedText.of("ui.mchjong.meld_groups", 0, player.melds().size()),
                        x + 5, top + 23, cardWidth - 10, MahjongUi.MUTED);
                    else {
                        int meldX = x + 5;
                        for (var meld : player.melds()) {
                            TileGui.meld(graphics, meld, seat, meldX, top + 26, tileWidth, preset, appearance);
                            meldX += TileGui.meldWidth(meld, seat, tileWidth) + 2;
                        }
                    }
                }
            }
            regions.add(new Region(x, top, cardWidth, cardHeight, seatText.hover()));
            if (seat == view.viewerSeat() && settings.show(TableSettings.Information.STATUS) && furiten(view)) {
                Component label = Component.translatable("ui.mchjong.furiten");
                float scale = TableCanvas.interfaceScale(board != null && board.perspective());
                int badgeWidth = Math.min(cardWidth, Math.round((font.width(label) + 8) * scale));
                int badgeHeight = Math.round(12 * scale);
                int badgeY = washizu && immersive ? top - badgeHeight - 2 : top + cardHeight + 2;
                textScaled(font, graphics, label, x, badgeY + Math.round(2 * scale), badgeWidth, MahjongUi.SEAL, scale);
                regions.add(new Region(x, badgeY, badgeWidth, badgeHeight, Component.translatable("ui.mchjong.furiten_hint")));
            }
        }
    }

    private static Component cardName(RiichiView view, int seat) {
        if (!TableSettings.get().show(TableSettings.Information.NAMES)) return Component.empty();
        var player = view.seats().get(seat);
        return player.bot() && !player.entityBot() ? Component.translatable("ui.mchjong.bot.short", seat + 1)
            : RiichiTableScreen.playerName(view, seat);
    }

    static Component washizuSeries(RiichiView.Washizu washizu) {
        return Component.translatable("washizu.mchjong.series_hanchan", washizu.hanchan(), washizu.totalHanchan());
    }

    static Component washizuStake(RiichiView.Washizu washizu, RiichiView.Washizu.Team team) {
        return team == RiichiView.Washizu.Team.CHALLENGER
            ? Component.translatable("washizu.mchjong.stake.challenger", washizu.challengerRemaining(), washizu.challengerInitial())
            : Component.translatable("washizu.mchjong.stake.defender", washizu.defenderRemaining(), washizu.defenderInitial());
    }

    private static boolean showWashizuLedger(RiichiView view, TableSettings settings) {
        return view.washizu() != null && (settings.show(TableSettings.Information.ROUND) || settings.show(TableSettings.Information.POINTS));
    }

    private static Component washizuLedgerTooltip(RiichiView.Washizu washizu, TableSettings settings) {
        boolean round = settings.show(TableSettings.Information.ROUND);
        boolean points = settings.show(TableSettings.Information.POINTS);
        if (!round && !points) return Component.empty();
        var tooltip = Component.translatable("washizu.mchjong.ledger_title");
        if (round) tooltip.append("\n").append(washizuSeries(washizu));
        if (points) tooltip.append("\n").append(washizuStake(washizu, RiichiView.Washizu.Team.CHALLENGER))
            .append("\n").append(washizuStake(washizu, RiichiView.Washizu.Team.DEFENDER));
        return tooltip;
    }

    private static void scaledLine(Font font, GuiGraphicsExtractor graphics, Component label, int x, int y, int width, int color) {
        int textWidth = font.width(label);
        if (textWidth == 0 || width <= 0) return;
        float scale = Math.min(1f, width / (float) textWidth);
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y + (8 - 8 * scale) / 2f);
        graphics.pose().scale(scale, scale);
        graphics.text(font, label, 0, 0, color, true);
        graphics.pose().popMatrix();
    }

    void renderFocus(Font font, GuiGraphicsExtractor graphics, RiichiView view, int width, int canvasHeight, boolean immersive,
                     List<net.minecraft.client.gui.navigation.ScreenRectangle> occupied, TileFacePreset preset) {
        renderFocus(font, graphics, view, width, canvasHeight, immersive, occupied, preset, TileAppearance.DEFAULT);
    }

    void renderFocus(Font font, GuiGraphicsExtractor graphics, RiichiView view, int width, int canvasHeight, boolean immersive,
                     List<net.minecraft.client.gui.navigation.ScreenRectangle> occupied, TileFacePreset preset, TileAppearance appearance) {
        var settings = TableSettings.get();
        // A robbable declaration is in the hand, not in the outlined river.
        if (view.focus() != null && ((!immersive || view.focus().declaration()) && settings.show(TableSettings.Information.FOCUS) || !settings.showRiver)) {
            Component focus = Component.translatable("ui.mchjong.focus");
            float scale = TableCanvas.interfaceScale(immersive);
            int height = Math.round(17 * scale);
            occupied.addAll(bounds());
            int preferred = immersive ? (cardsVisible ? TableCanvas.card(1).bottom() : 0) + Math.round(4 * scale) : bottom() + 4;
            int spanLimit = Math.round((font.width(focus) + 27) * scale);
            if (view.washizu() != null && !immersive) spanLimit = Math.min(spanLimit, width / 4);
            var bounds = TableStatusLayout.focus(width, canvasHeight, spanLimit,
                height, Math.round(4 * scale), preferred, occupied);
            if (bounds == null || bounds.width() < 22 * scale) return;
            int x = bounds.left(), y = bounds.top(), span = bounds.width();
            MahjongUi.groove(graphics, x, y, span, height);
            if (view.washizu() != null && !immersive) scaledLine(font, graphics, focus, x + 4, y + 5, span - 22, MahjongUi.ACCENT);
            else if (span > 28 * scale) textScaled(font, graphics, focus, Math.round(x + 4 * scale), Math.round(y + 5 * scale),
                Math.round(span - 22 * scale), MahjongUi.ACCENT, scale);
            TileGui.tile(graphics, view.focus().tile(), Math.round(x + span - 15 * scale), Math.round(y + scale),
                Math.round(9 * scale), false, false, false, false, preset, appearance);
            regions.add(new Region(x, y, span, height, RiichiTableScreen.playerName(view, view.focus().seat()).copy().append("  ").append(focus)));
        }
    }

    private static Component appendStatus(Component line, Component status) {
        return line.getString().isEmpty() ? status : line.copy().append("  ").append(status);
    }

    /** Seated, the round panel's height and the top of the seat cards beneath it. */
    static final int HEADER_HEIGHT = 30, CARD_TOP = 40;
    private static final int CARD_HEIGHT = 22, MELD_SUMMARY_HEIGHT = 16, ROLE_LINE_HEIGHT = 9;
    static final int SEATED_CARD_BOTTOM = CARD_TOP + CARD_HEIGHT + MELD_SUMMARY_HEIGHT;
    static final int SEATED_CONTENT_TOP = SEATED_CARD_BOTTOM + 4;

    static int seatedCardHeight(boolean summary, int tileWidth) {
        return CARD_HEIGHT + (summary ? tileWidth == 0 ? 12 : MELD_SUMMARY_HEIGHT : 0);
    }

    private boolean furiten(RiichiView view) {
        if (furitenView == view) return furiten;
        furitenView = view;
        furiten = false;
        if (view.viewerSeat() < 0 || view.viewerSeat() >= view.seats().size()
            || view.phase() != RiichiView.Phase.TURN && view.phase() != RiichiView.Phase.REACTION && view.phase() != RiichiView.Phase.DRAW) return false;
        if (view.ronBlocked()) return furiten = true;
        var self = view.seats().get(view.viewerSeat());
        var concealed = new ArrayList<>(self.hand());
        if (concealed.size() % 3 == 2 && self.drawn() >= 0) concealed.remove(Integer.valueOf(self.drawn()));
        if (concealed.size() + self.melds().size() * 3 != 13 || concealed.stream().anyMatch(tile -> tile < 0)) return false;
        var waits = top.skyeyefast.mchjong.engine.RiichiHandAnalyzer.waits(concealed, self.melds());
        return furiten = self.river().stream().anyMatch(discard -> waits.contains(top.skyeyefast.mchjong.engine.Tile.kind(discard.tile())));
    }

    static int summaryTileWidth(List<top.skyeyefast.mchjong.engine.Meld> melds, int owner, int available) {
        return summaryMeldWidth(melds.stream().map(meld -> MeldLayout.of(meld, owner)).toList(), available);
    }

    static int summaryMeldWidth(List<MeldLayout> melds, int available) {
        for (int size = 7; size >= 5; size--) {
            int width = 0;
            for (var meld : melds) width += TileGui.meldWidth(meld, size) + 2;
            if (width - 2 <= available) return size;
        }
        return 0;
    }

    private static final int STICK_WIDTH = 30;

    private static void stick(GuiGraphicsExtractor graphics, int x, int y, boolean riichi, int width) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED,
            Identifier.fromNamespaceAndPath("mchjong", "hud/" + (riichi ? "riichi_stick" : "honba_stick")),
            x, y, width, width / 10);
    }

    private static void text(Font font, GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int color) {
        MahjongUi.text(graphics, font, text, x, y, width, color, false);
    }

    private static void textScaled(Font font, GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int color, float scale) {
        graphics.pose().pushMatrix();
        graphics.pose().scale(scale, scale);
        MahjongUi.text(graphics, font, text, Math.round(x / scale), Math.round(y / scale),
            Math.round(width / scale), color, false, true);
        graphics.pose().popMatrix();
    }
}
