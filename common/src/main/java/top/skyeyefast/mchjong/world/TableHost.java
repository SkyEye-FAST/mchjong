package top.skyeyefast.mchjong.world;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.McrSession;
import top.skyeyefast.mchjong.engine.RedFives;
import top.skyeyefast.mchjong.engine.RiichiGame;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiRuleOption;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.SichuanSession;
import top.skyeyefast.mchjong.engine.SichuanPreset;
import top.skyeyefast.mchjong.engine.TaiwanSession;
import top.skyeyefast.mchjong.engine.TaiwanPreset;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TableSessionCodec;
import top.skyeyefast.mchjong.engine.WorldPolicy;

/** Minecraft equipment and bot adapters around a single authoritative table session. */
final class TableHost {
    private TableSession session;
    private final BotServiceClient bots = new BotServiceClient();

    TableHost(UUID tableId, long seed) {
        this(new RiichiSession(tableId, RiichiPreset.MAHJONG_SOUL_4.config()
            .with(RiichiRuleOption.RED_FIVES, RedFives.NONE.ordinal()), seed));
    }

    private TableHost(TableSession session) { this.session = Objects.requireNonNull(session); }

    static TableHost debugRoom(UUID tableId, long seed, MahjongVariant variant, String preset) {
        return new TableHost(switch (variant) {
            case RIICHI -> new RiichiSession(tableId,
                preset == null ? RiichiPreset.MAHJONG_SOUL_4 : RiichiPreset.valueOf(preset), seed);
            case MCR -> new McrSession(tableId, seed);
            case SICHUAN -> new SichuanSession(tableId, seed,
                (preset == null ? SichuanPreset.SBR_2025 : SichuanPreset.valueOf(preset)).config());
            case TAIWAN -> new TaiwanSession(tableId, seed,
                (preset == null ? TaiwanPreset.POCKET_COMMON : TaiwanPreset.valueOf(preset)).rules());
        });
    }

    static TableHost restore(String encoded) { return new TableHost(TableSessionCodec.restore(encoded)); }
    String save() { return TableSessionCodec.save(session); }
    TableSession session() { return session; }
    RiichiSession riichi() { return session instanceof RiichiSession riichi ? riichi : null; }
    RiichiGame riichiGame() { return riichi() == null ? null : riichi().game(); }
    McrSession mcr() { return session instanceof McrSession mcr ? mcr : null; }
    SichuanSession sichuan() { return session instanceof SichuanSession sichuan ? sichuan : null; }
    TaiwanSession taiwan() { return session instanceof TaiwanSession taiwan ? taiwan : null; }
    BotServiceState botState() { return riichi() == null ? null : bots.state(riichi()); }

    /** Returns whether equipment selection changed its public appearance. */
    boolean prepare(TableEquipment equipment, boolean automatic, WorldPolicy policy) {
        session.configureWorld(policy);
        equipment.selectVariant(session.variant());
        return switch (session.variant()) {
        case RIICHI -> {
            var riichi = (RiichiSession) session;
            riichi.configureExternalBots(BotServiceClient.availableBots());
            if (riichi.lobby() && !equipment.canSupplyReds(riichi.rules().sanma(), riichi.rules().redFives()))
                for (var reds : new RedFives[]{RedFives.THREE, RedFives.FOUR, RedFives.NONE})
                    if (riichi.rules().preset().allows(reds) && equipment.canSupplyReds(riichi.rules().sanma(), reds)) {
                        riichi.configureStockRedFives(reds);
                        break;
                    }
            boolean changed = equipment.selectRules(riichi.rules());
            if (riichi.lobby()) riichi.configureEquipment(!automatic,
                !equipment.preparationProblems(session, automatic).isEmpty()
                    ? List.of() : equipment.deck().tiles());
            yield changed;
        }
        case MCR -> {
            var mcr = (McrSession) session;
            var stock = equipment.mcrStock();
            if (mcr.lobby()) mcr.configureEquipment(!automatic,
                equipment.preparationProblems(session, automatic).isEmpty() ? stock.deck().tiles() : List.of());
            yield false;
        }
        case TAIWAN -> {
            var taiwan = (TaiwanSession) session;
            var stock = equipment.taiwanStock(taiwan.rules());
            if (taiwan.lobby()) taiwan.configureEquipment(!automatic,
                equipment.preparationProblems(session, automatic).isEmpty() ? stock.tiles() : List.of());
            yield false;
        }
        case SICHUAN -> {
            var sichuan = (SichuanSession) session;
            var stock = equipment.sichuanStock();
            if (sichuan.lobby()) sichuan.configureEquipment(!automatic,
                equipment.preparationProblems(session, automatic).isEmpty() ? stock.tiles() : List.of());
            yield false;
        }
        };
    }

    boolean available(TableEquipment equipment) {
        if (session.lobby()) return true;
        return equipment.hasCloth() && switch (session.variant()) {
            case RIICHI -> equipment.deck() != null;
            case MCR -> equipment.mcrStock() != null;
            case SICHUAN -> equipment.sichuanStock() != null;
            case TAIWAN -> equipment.taiwanStock(taiwan().rules()) != null;
        };
    }

    void tick() {
        session.tick();
        if (session instanceof RiichiSession riichi) bots.tick(riichi);
    }

    boolean selectVariant(UUID actor, UUID incarnation, long decision, MahjongVariant variant) {
        // Completed side effects must be acknowledged before releasing their owning runtime.
        if (session.hasPendingSideEffects()) return false;
        TableSession replacement = session.selectVariant(actor, incarnation, decision, variant);
        if (replacement == null) return false;
        session = replacement;
        return true;
    }
}
