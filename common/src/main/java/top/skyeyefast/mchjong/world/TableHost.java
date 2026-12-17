package top.skyeyefast.mchjong.world;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.ExternalBot;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RedFives;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TableSessionCodec;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.WorldPolicy;

/** Minecraft equipment and bot adapters around a single authoritative table session. */
final class TableHost {
    private TableSession session;
    private final BotServiceClient bots = new BotServiceClient();

    TableHost(UUID tableId, long seed) {
        this(VariantDefinitions.createDefaultSession(tableId, seed));
    }

    private TableHost(TableSession session) { this.session = Objects.requireNonNull(session); }

    static TableHost debugRoom(UUID tableId, long seed, MahjongVariant variant, String preset) {
        return new TableHost(VariantDefinitions.createDebugSession(tableId, seed, variant, preset));
    }

    static TableHost restore(String encoded) { return new TableHost(TableSessionCodec.restore(encoded)); }
    String save() { return TableSessionCodec.save(session); }
    TableSession session() { return session; }
    RiichiSession riichi() { return session instanceof RiichiSession riichi ? riichi : null; }
    List<ExternalBot> availableExternalBots() { return riichi() == null ? List.of() : BotServiceClient.availableBots(); }
    BotServiceState botState() {
        var riichi = riichi();
        return riichi == null ? null : bots.state(riichi);
    }

    record Prepared(boolean appearanceChanged, List<top.skyeyefast.mchjong.engine.PreparationProblem> problems,
                    TableEquipment.Stock stock) {}

    /** Returns equipment selection status, preparation problems and selected stock. */
    Prepared prepare(TableEquipment equipment, boolean automatic, WorldPolicy policy) {
        session.configureWorld(policy);
        var riichi = riichi();
        if (riichi != null) {
            riichi.configureExternalBots(BotServiceClient.availableBots());
            if (riichi.lobby() && !riichi.requiresGlassSet()
                && !equipment.canSupplyReds(riichi.rules().sanma(), riichi.rules().redFives()))
                for (var reds : new RedFives[]{RedFives.THREE, RedFives.FOUR, RedFives.NONE})
                    if (riichi.rules().preset().allows(reds) && equipment.canSupplyReds(riichi.rules().sanma(), reds)) {
                        riichi.configureStockRedFives(reds);
                        break;
                    }
        } else if (session instanceof FreePlaySession freePlay && freePlay.lobby()
            && !equipment.canSupply(freePlay.requiredTiles())) {
            var sets = freePlay.profile().tileSets();
            for (int index = 0; index < sets.size(); index++) {
                if (index != freePlay.tileSet() && equipment.canSupply(sets.get(index).tiles())) {
                    freePlay.configureTileSet(index);
                    break;
                }
            }
        }
        boolean appearanceChanged = equipment.selectSession(session);
        session.configureDeal(automatic && equipment.quickDeal());
        if (!session.lobby()) return new Prepared(appearanceChanged, List.of(), equipment.stock(session));
        var summary = equipment.prepareSummary(session, automatic);
        session.configureEquipment(!automatic,
            summary.problems().isEmpty() ? session.requiredTiles() : List.of());
        return new Prepared(appearanceChanged, summary.problems(), summary.stock());
    }

    boolean available(TableEquipment equipment, TableEquipment.Stock stock) {
        return session.lobby() || equipment.hasCloth() && stock != null;
    }

    void tick() {
        session.tick();
        var riichi = riichi();
        if (riichi != null) bots.tick(riichi);
    }

    boolean selectVariant(UUID actor, UUID incarnation, long decision, MahjongVariant variant) {
        // Completed replays must be acknowledged before releasing their owning runtime.
        if (!session.pendingReplays().isEmpty()) return false;
        TableSession replacement = session.selectVariant(actor, incarnation, decision, variant);
        if (replacement == null) return false;
        // Experience still owed to offline players stays with the released runtime and is not awarded.
        session = replacement;
        return true;
    }
}
