package top.skyeyefast.mchjong.world;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import top.skyeyefast.mchjong.advancement.MahjongAdvancements;
import top.skyeyefast.mchjong.engine.CalculatorImports;
import top.skyeyefast.mchjong.engine.CalculatorStandings;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.HandCalculator.FixedRules;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.HongKongSession;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.McrSession;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.SichuanSession;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TaiwanSession;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.ZungJungSession;
import top.skyeyefast.mchjong.network.CalculatorContext;
import top.skyeyefast.mchjong.network.CalculatorOpenPayload;
import top.skyeyefast.mchjong.network.FreePlayTablePayloads;
import top.skyeyefast.mchjong.network.PayloadPackets;

final class MahjongCalculatorItem extends Item {
    MahjongCalculatorItem(Properties properties) { super(properties); }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer server) {
            var id = server.getUUID();
            var table = server.isSpectator() ? null : MahjongTableBlockEntity.memberTable(server.serverLevel().getServer(), id);
            var room = table == null ? null : table.memberRoom(id);
            if (room != null && !(room instanceof FreePlaySession) && room.handInPlay() && !room.convenienceHints()) {
                server.displayClientMessage(Component.translatable("calculator.mchjong.unavailable_in_match"), true);
                MahjongAdvancements.supply(server, "basics/closed_book");
                return InteractionResultHolder.fail(stack);
            }
            if (table != null && room instanceof FreePlaySession) table.updateFreePlayHoldings();
            server.connection.send(PayloadPackets.clientbound(new CalculatorOpenPayload(new CalculatorContext(context(room, id)))));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static CalculatorContext.Table context(TableSession room, UUID player) {
        if (room == null) return null;
        int seat = room instanceof FreePlaySession || room.lobby() ? room.seatOf(player) : room.viewerSeat(player);
        if (seat < 0) return null;
        MahjongVariant variant = room.variant();
        int dealer = 0, round = 0, honba = 0, deposits = 0, seats = 4;
        Object rules;
        List<Long> points = null;
        switch (room) {
            case RiichiSession session -> {
                var view = session.view(player);
                rules = session.rules();
                seats = session.rules().players();
                if (view != null) {
                    dealer = view.dealer();
                    round = (view.round() / seats) % 4;
                    honba = view.honba();
                    deposits = view.riichiSticks();
                    points = CalculatorImports.points(view);
                }
            }
            case McrSession session -> {
                var view = session.view(player);
                rules = FixedRules.MCR;
                if (view != null) {
                    dealer = view.game().dealer();
                    round = view.game().roundWind() - Tile.EAST;
                    points = CalculatorImports.points(view.game());
                }
            }
            case SichuanSession session -> {
                var view = session.view(player);
                rules = session.rules();
                if (view != null) {
                    dealer = view.game().dealer();
                    points = CalculatorImports.points(view.game());
                }
            }
            case TaiwanSession session -> {
                var view = session.matchView(player);
                rules = session.rules();
                if (view != null && view.game() != null) {
                    dealer = view.game().dealer();
                    round = view.game().roundWind() - Tile.EAST;
                    honba = view.game().continuation();
                    points = CalculatorImports.points(view);
                }
            }
            case HongKongSession session -> {
                var view = session.view(player);
                rules = session.rules();
                if (view != null) {
                    dealer = view.game().dealer();
                    round = (view.game().handNumber() - 1) / 4;
                    points = CalculatorImports.points(view.game());
                }
            }
            case ZungJungSession session -> {
                var view = session.view(player);
                rules = FixedRules.ZUNG_JUNG;
                if (view != null) {
                    dealer = view.game().dealer();
                    round = (view.game().handNumber() - 1) / 4;
                    points = CalculatorImports.points(view.game());
                }
            }
            case FreePlaySession session -> {
                var profile = session.profile();
                variant = profile.variant();
                rules = FreePlayTablePayloads.calculatorRules(profile, session.tileSet());
                if (rules == null || HandCalculators.get(variant).isEmpty()) return null;
                seats = profile.seats();
                var view = session.view(null);
                if (view != null) {
                    var table = view.table();
                    dealer = table.markers().dealer();
                    round = table.markers().roundWind();
                    if (variant == MahjongVariant.RIICHI || variant == MahjongVariant.TAIWAN) {
                        honba = table.markers().repeatCount();
                    }
                    if (variant == MahjongVariant.RIICHI) {
                        deposits = table.centreSticks();
                    }
                    var holdings = table.holdings();
                    var scores = new ArrayList<Long>(seats);
                    for (int wind = 0; wind < seats; wind++) {
                        int s = (dealer + wind) % seats;
                        long raw = holdings.isEmpty() ? profile.startingBalance() : holdings.get(s);
                        scores.add(profile.medium().displayScore(raw));
                    }
                    points = scores;
                }
            }
            default -> { return null; }
        }
        if (points == null) points = Collections.nCopies(seats, CalculatorStandings.startingPoints(variant, rules));
        return new CalculatorContext.Table(variant, rules, Math.floorMod(seat - dealer, seats), round, honba, deposits, points);
    }
}
