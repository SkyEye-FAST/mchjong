package top.skyeyefast.mchjong.world;

import java.security.SecureRandom;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.advancement.MahjongAdvancements;
import top.skyeyefast.mchjong.client.ClientTableState;
import top.skyeyefast.mchjong.engine.FreePlayDefinition;
import top.skyeyefast.mchjong.engine.FreePlayProfile;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.PaymentMedium;
import top.skyeyefast.mchjong.engine.RiichiGame;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TableRules;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TableSignals;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.network.FreePlayActionPayload;
import top.skyeyefast.mchjong.network.NextHandPayload;
import top.skyeyefast.mchjong.network.TableActionPayload;
import top.skyeyefast.mchjong.network.TablePayloadVariants;
import top.skyeyefast.mchjong.network.TableRoomActionPayload;
import top.skyeyefast.mchjong.network.RiichiControlPayload;
import top.skyeyefast.mchjong.network.TableSessionControlPayload;
import top.skyeyefast.mchjong.network.TableVariantPayload;
import top.skyeyefast.mchjong.network.TableSeatPayload;

public final class MahjongTableBlockEntity extends FurnitureBlockEntity {
    private static final Logger LOGGER = LoggerFactory.getLogger("mchjong");
    private static final SecureRandom SEEDS = new SecureRandom();
    private static final String[] SEAT_WINDS = {"east", "south", "west", "north"};
    private static final java.util.Set<MahjongTableBlockEntity> TABLES = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private record SentView(Object connection, long revision, WorldSettings.Policy policy, BotServiceState botState) {}
    private static java.lang.ref.WeakReference<net.minecraft.server.MinecraftServer> cachedPlayersServer = new java.lang.ref.WeakReference<>(null);
    private static int cachedPlayersTick = -1;
    private static int cachedPlayersCount = -1;
    private static java.util.Set<UUID> cachedPlayers = java.util.Set.of();

    private TableHost host;
    private byte[] unreadableSave;
    private int ticks;
    private long sentRevision = -1;
    private long savedRevision = -1;
    private int savedDealTicks = -1;
    private WorldSettings.Policy sentWorldPolicy;
    private BotServiceState sentBotState;
    private final java.util.Map<UUID, SentView> nearbyViews = new java.util.HashMap<>();
    private TableSession preparedSession;
    private boolean preparedLobby;
    private long preparedRevision = -1;
    private long preparedEquipmentVersion = -1;
    private boolean preparedAutomatic;
    private top.skyeyefast.mchjong.engine.WorldPolicy preparedPolicy;
    private java.util.List<top.skyeyefast.mchjong.engine.ExternalBot> preparedBots;
    private boolean preparedAvailable;
    private java.util.List<top.skyeyefast.mchjong.engine.PreparationProblem> cachedProblems = java.util.List.of();
    private TableEquipment.Stock cachedStock;
    private int cachedRedOptions;
    private boolean seatsSyncedOnce;
    private ClientTableState clientState;
    private BotServiceState clientBotService;
    private WorldSettings.Policy clientWorldPolicy;
    private int clientRedOptions;
    private long nextArchiveRetry;
    private final TableEquipment equipment = new TableEquipment(this::equipmentChanged, this::automatic);
    private TableSession observedAdvancements;
    private TableSession lastObservedSession;
    private UUID lastObservedIncarnation;
    private long lastObservedRevision = -1;
    private boolean lastPlaying;
    private boolean lastHandInPlay;
    private boolean lastDealing;
    private TableSignals lastObservedSignals;
    private boolean syncingEquipment;
    private java.util.List<Long> debugPaymentChanges;
    private int debugPaymentDeposits;
    private long debugPaymentRevision = -1;
    private final java.util.Map<UUID, Integer> hintedSeats = new java.util.HashMap<>();
    private final java.util.Map<UUID, Integer> seatHintEnds = new java.util.HashMap<>();
    private int handStartingWall;
    private int loadedStartingWall;
    private List<Long> handStartPoints;
    private List<Long> lastHandChanges = List.of();
    private MonitorReading cachedMonitorReading;

    /**
     * Public table state for match monitors. {@code names} follows seat order and {@code roundCaption} is null
     * outside a match or for a variant without one. {@code lastHandChanges} holds each seat's point change in the
     * last hand the table saw from its start, and is empty before such a hand has ended.
     */
    public record MonitorReading(TableSignals signals, int startingWall, List<String> names,
                                 Component roundCaption, List<Long> lastHandChanges) {
        private static final MonitorReading EMPTY = new MonitorReading(TableSignals.EMPTY, 0, List.of(), null, List.of());
    }

    private final AABB seatSearchBounds;

    public TableEquipment equipment() { return equipment; }
    public boolean automatic() { return getBlockState().is(MahjongContent.AUTO_TABLE); }
    public boolean manualPayments() {
        return !automatic() || equipment.effectiveManualPayments() || isFreePlay();
    }
    public boolean isFreePlay() {
        return host != null ? host.session() instanceof FreePlaySession
            : clientRoom() != null && clientRoom().variant() == FreePlayDefinition.FREE_PLAY;
    }
    public boolean hasFreePlayCentre() {
        return !equipmentEditable() && equipment.matchActive() && !equipment.cards() && isFreePlay();
    }
    public int seatCapacity() {
        return host != null ? host.session().capacity() : clientRoom() != null ? clientRoom().seats().size() : 4;
    }
    public boolean hasElectronicScorer() { return automatic() || equipment.hasScorer(); }

    /** Server-only public state snapshot for match monitors; never creates a session. */
    public MonitorReading monitorReading() {
        if (level == null || level.isClientSide()) throw new IllegalStateException("Monitor signals accessed outside server");
        if (unreadableSave != null) return null;
        if (host == null) {
            observeHandTransition(null);
            return MonitorReading.EMPTY;
        }
        var session = host.session();
        observeAdvancements(session);
        observeHandTransition(session);
        if (cachedMonitorReading == null) {
            var current = lastObservedSignals;
            // A settling hand's changes follow the payments; the observer keeps the final ones once the next hand starts.
            var changes = current.handEnded() || current.finished()
                ? pointChanges(current.points(), handStartPoints) : lastHandChanges;
            var names = session.roomView(null).seats().stream().map(seat -> seat.participant().name()).toList();
            var caption = current.playing() || current.finished() ? TablePayloadVariants.roundCaption(session) : null;
            cachedMonitorReading = new MonitorReading(current, handStartingWall, names, caption, changes);
        }
        return cachedMonitorReading;
    }

    private static List<Long> pointChanges(List<Long> points, List<Long> start) {
        if (start == null || points.size() != start.size()) return List.of();
        return java.util.stream.IntStream.range(0, points.size()).mapToObj(seat -> points.get(seat) - start.get(seat)).toList();
    }

    public MahjongTableBlockEntity(BlockPos pos, BlockState state) {
        super(MahjongContent.TABLE_ENTITY, pos, state);
        this.seatSearchBounds = new AABB(pos).inflate(4);
    }

    @Override public void setLevel(Level level) {
        super.setLevel(level);
        if (!level.isClientSide()) {
            TABLES.add(this);
            if (host != null) observeAdvancements(host.session());
        }
    }

    static MahjongTableBlockEntity memberTable(net.minecraft.server.MinecraftServer server, UUID player) {
        for (var table : java.util.List.copyOf(TABLES)) {
            if (!(table.level instanceof ServerLevel loaded) || loaded.getServer() != server || table.isRemoved()
                || !loaded.getChunkSource().hasChunk(table.worldPosition.getX() >> 4, table.worldPosition.getZ() >> 4)
                || loaded.getBlockEntity(table.worldPosition) != table) continue;
            if (table.memberRoom(player) != null) return table;
        }
        return null;
    }

    public static List<MahjongTableBlockEntity> nearbyTables(ServerLevel level, Vec3 pos) {
        return java.util.List.copyOf(TABLES).stream().filter(table -> table.level == level && !table.isRemoved()
            && pos.distanceToSqr(Vec3.atCenterOf(table.worldPosition)) <= 24 * 24
            && level.getChunkSource().hasChunk(table.worldPosition.getX() >> 4, table.worldPosition.getZ() >> 4)
            && level.getBlockEntity(table.worldPosition) == table).toList();
    }

    Component debugStools() {
        Component[] names = new Component[4];
        java.util.Arrays.fill(names, Component.translatable("message.mchjong.debug_empty_stool"));
        for (var mount : level.getEntitiesOfClass(SeatEntity.class, seatSearchBounds)) {
            if (mount.tablePos().equals(worldPosition) && mount.getFirstPassenger() instanceof net.minecraft.world.entity.LivingEntity rider
                && rider.isAlive()) names[mount.seat()] = rider.getDisplayName();
        }
        var stools = Component.empty();
        for (int seat = 0; seat < names.length; seat++) {
            // One stool per line avoids a locale-specific list separator.
            stools.append("\n");
            stools.append(Component.translatable("message.mchjong.debug_stool",
                Component.translatable("wind.mchjong." + TableGeometry.SIDES[seat].getName()), seat, names[seat]));
        }
        return Component.translatable("message.mchjong.debug_stools",
            worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stools);
    }

    TableSession memberRoom(UUID player) {
        return host != null && host.session().seatOf(player) >= 0 ? host.session() : null;
    }

    boolean closeRoomMatch() {
        if (host == null || host.session().lobby()) return false;
        observeAdvancements(host.session());
        host.session().closeMatch();
        observeHandTransition(host.session());
        synchronizeEquipment();
        refreshParticipants(false);
        flushReplays();
        setChanged();
        invalidateViews();
        return true;
    }

    boolean removeLobbyPlayer(UUID player) {
        var session = memberRoom(player);
        if (session == null) return false;
        observeAdvancements(session);
        if (!session.removeLobbyPlayer(player)) return false;
        refreshParticipants(false);
        setChanged();
        invalidateViews();
        return true;
    }

    boolean queueDebugRig(String scenario) {
        var session = serverSession();
        return session != null && session.queueDebugRig(scenario);
    }

    void startDebugBotMatch(MahjongVariant variant, String preset) throws CommandSyntaxException {
        serverHost();
        if (host == null || unreadableSave != null) throw TableCommands.error("message.mchjong.table_unavailable");
        var previous = host;
        var policy = WorldSettings.of(level.getServer()).policy().gamePolicy();
        var replacement = TableHost.debugRoom(previous.session().tableId(), SEEDS.nextLong(), variant, preset);
        if (!replacement.session().permitsDebugPreset(policy))
            throw TableCommands.error("message.mchjong.debug_botmatch_unavailable");
        replacement.session().configureDebug(TableDebugCommands.settings(level.getServer()));
        replacement.session().inheritDebugRig(previous.session());
        replacement.prepare(equipment, automatic(), policy);
        previous.prepare(equipment, automatic(), policy);
        if (!replacement.session().canStartBotMatch())
            throw TableCommands.error("message.mchjong.debug_botmatch_unavailable");
        flushExperience();
        flushReplays();
        if (previous.session().hasPendingSideEffects()) throw TableCommands.error("message.mchjong.debug_pending");
        previous.session().closeMatch();
        synchronizeEquipment();
        refreshParticipants(false);
        flushReplays();
        if (previous.session().hasPendingSideEffects()) throw TableCommands.error("message.mchjong.debug_pending");
        replacement.prepare(equipment, automatic(), policy);
        replacement.session().followRoom(previous.session());
        if (!replacement.session().startBotMatch()) throw TableCommands.error("message.mchjong.debug_botmatch_unavailable");
        installDebugMatch(replacement);
    }

    void startDebugSeatedMatch(MahjongVariant variant, String preset) throws CommandSyntaxException {
        var previous = serverHost();
        if (previous == null) throw TableCommands.error("message.mchjong.table_unavailable");
        if (!previous.session().lobby()) throw TableCommands.error("message.mchjong.debug_start_lobby");
        flushExperience();
        flushReplays();
        if (previous.session().hasPendingSideEffects()) throw TableCommands.error("message.mchjong.debug_pending");
        var policy = WorldSettings.of(level.getServer()).policy().gamePolicy();
        var replacement = TableHost.debugRoom(previous.session().tableId(), SEEDS.nextLong(), variant, preset);
        if (!replacement.session().permitsDebugPreset(policy))
            throw TableCommands.error("message.mchjong.debug_start_unavailable");
        replacement.session().configureDebug(TableDebugCommands.settings(level.getServer()));
        replacement.session().inheritDebugRig(previous.session());
        boolean started = false;
        try {
            replacement.prepare(equipment, automatic(), policy);
            started = replacement.session().startSeatedMatch(previous.session());
        } finally {
            if (!started) previous.prepare(equipment, automatic(), policy);
        }
        if (!started) throw TableCommands.error("message.mchjong.debug_start_unavailable");
        installDebugMatch(replacement);
    }

    private void installDebugMatch(TableHost replacement) {
        host = replacement;
        observeAdvancements(replacement.session());
        observeHandTransition(replacement.session());
        // The debug match deals its first hand here, so the table saw that hand begin.
        if (replacement.session().handInPlay()) handStartPoints = replacement.session().signals().points();
        invalidatePreparation();
        invalidateViews();
        synchronizeEquipment();
        appearanceChanged();
        setChanged();
        publishNearbyViews();
    }

    private void invalidatePreparation() {
        preparedSession = null;
        preparedRevision = -1;
        preparedEquipmentVersion = -1;
    }

    private void invalidateViews() {
        sentRevision = -1;
        nearbyViews.clear();
    }

    private void observeAdvancements(TableSession session) {
        if (session == null || !(level instanceof ServerLevel serverLevel) || serverLevel.getServer() == null) return;
        session.configureDebug(TableDebugCommands.settings(serverLevel.getServer()));
        if (observedAdvancements == session) return;
        MahjongAdvancements.observe(serverLevel.getServer(), session);
        observedAdvancements = session;
    }

    private TableHost serverHost() {
        if (level == null || level.isClientSide()) throw new IllegalStateException("Private state accessed outside server");
        if (unreadableSave != null) return null;
        if (host == null) host = new TableHost(UUID.randomUUID(), SEEDS.nextLong());
        var session = host.session();
        session.configureDebug(TableDebugCommands.settings(level.getServer()));
        var policy = WorldSettings.of(level.getServer()).policy().gamePolicy();
        boolean auto = automatic();
        long eqVersion = equipment.version();
        boolean lobby = session.lobby();
        var externalBots = host.availableExternalBots();
        if (preparedSession != session || preparedLobby != lobby
            || (lobby && preparedRevision != session.revision())
            || preparedEquipmentVersion != eqVersion || preparedAutomatic != auto
            || !policy.equals(preparedPolicy)
            || !externalBots.equals(preparedBots)) {
            var prepared = host.prepare(equipment, auto, policy);
            if (prepared.appearanceChanged()) appearanceChanged();
            cachedProblems = prepared.problems();
            cachedStock = prepared.stock();
            cachedRedOptions = equipment.redOptions();
            if (preparedSession != session) observeAdvancements(session);
            preparedSession = session;
            preparedLobby = preparedSession.lobby();
            preparedRevision = preparedSession.revision();
            preparedEquipmentVersion = equipment.version();
            preparedAutomatic = auto;
            preparedPolicy = policy;
            preparedBots = externalBots;
            preparedAvailable = host.available(equipment, cachedStock);
        }
        synchronizeEquipment();
        if (!preparedAvailable) return null;
        synchronizeSeats();
        return host;
    }

    TableEquipment.Stock cachedStock() {
        serverHost();
        return cachedStock;
    }

    int cachedRedOptions() {
        serverHost();
        return cachedRedOptions;
    }

    private RiichiSession serverRiichiSession() {
        var current = serverHost();
        return current == null ? null : current.riichi();
    }

    private TableSession serverSession() {
        var current = serverHost();
        return current == null ? null : current.session();
    }

    private void synchronizeEquipment() {
        // The last hand is still paid from the drawers, so a finished match keeps them until the lobby.
        boolean active = host != null && !host.session().lobby() && manualPayments()
            && (host.session().lifecycle() != TableSession.Lifecycle.FINISHED || equipment.matchActive());
        if (syncingEquipment || equipment.matchActive() == active) return;
        syncingEquipment = true;
        boolean failed = false;
        try {
            for (var player : ((ServerLevel) level).players())
                if (player.containerMenu instanceof top.skyeyefast.mchjong.item.PointStickMenu menu && menu.belongsTo(this)) player.closeContainer();
            if (active) {
                if (equipment.prepareMatch(automatic())) updateFreePlayHoldings();
                else failed = true;
            }
            else {
                equipment.endMatch();
                debugPaymentChanges = null;
            }
            setChanged();
        } finally { syncingEquipment = false; }
        if (failed) {
            LOGGER.warn("Ending mahjong match at {} because its required payment supplies could not be reserved", worldPosition);
            closeRoomMatch();
        }
    }

    private static java.util.Set<UUID> connectedPlayers(net.minecraft.server.MinecraftServer server) {
        int tick = server.getTickCount();
        var list = server.getPlayerList().getPlayers();
        if (cachedPlayersServer.get() == server && cachedPlayersTick == tick && cachedPlayersCount == list.size())
            return cachedPlayers;
        var connected = java.util.HashSet.<UUID>newHashSet(list.size());
        for (ServerPlayer player : list) connected.add(player.getUUID());
        cachedPlayersServer = new java.lang.ref.WeakReference<>(server);
        cachedPlayersTick = tick;
        cachedPlayersCount = list.size();
        cachedPlayers = java.util.Collections.unmodifiableSet(connected);
        return cachedPlayers;
    }

    private static boolean hasOccupant(TableSession session) {
        for (int seat = 0; seat < session.capacity(); seat++) if (session.occupied(seat)) return true;
        return false;
    }

    private void synchronizeSeats() {
        TableSession session = host.session();
        if (seatsSyncedOnce && session.lobby() && !hasOccupant(session)) return;
        seatsSyncedOnce = true;
        var connected = connectedPlayers(((ServerLevel) level).getServer());
        var seatEntities = level.getEntitiesOfClass(SeatEntity.class, seatSearchBounds);
        java.util.Map<UUID, Integer> mounted = null;
        for (SeatEntity seat : seatEntities) {
            if (seat.tablePos().equals(worldPosition) && !seat.isRemoved()
                && seat.getFirstPassenger() instanceof net.minecraft.world.entity.TamableAnimal companion) {
                int assigned = session.entityBot(companion.getUUID()) ? session.seatOf(companion.getUUID()) : -1;
                if (assigned < 0 || !companion.isAlive()
                    || !level.getBlockState(TableGeometry.stool(worldPosition, assigned)).is(MahjongContent.STOOL)) {
                    companion.stopRiding();
                    seat.discard();
                    session.leaveEntityBot(companion.getUUID());
                } else {
                    if (seat.seat() != assigned) {
                        seat.initialize(worldPosition, assigned, companion.getUUID());
                        companion.setYRot(TableGeometry.yaw(assigned));
                    }
                    if (mounted == null) mounted = java.util.HashMap.newHashMap(seatEntities.size());
                    mounted.put(companion.getUUID(), assigned);
                }
                continue;
            }
            if (!seat.tablePos().equals(worldPosition) || seat.isRemoved()
                || !(seat.getFirstPassenger() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) continue;
            int assigned = session.seatOf(player.getUUID());
            if (assigned != seat.seat()) {
                player.stopRiding();
                // Reassignment is not leaving the room; retire the old vehicle before its tick calls stoodUp.
                seat.discard();
                if (assigned >= 0) {
                    BlockPos destination = TableGeometry.stool(worldPosition, assigned);
                    player.sendSystemMessage(Component.translatable("message.mchjong.assigned_seat",
                        Component.translatable("wind.mchjong." + SEAT_WINDS[assigned]),
                        destination.getX(), destination.getY(), destination.getZ()));
                }
            } else if (level.getBlockState(TableGeometry.stool(worldPosition, seat.seat())).is(MahjongContent.STOOL)) {
                if (mounted == null) mounted = java.util.HashMap.newHashMap(seatEntities.size());
                mounted.put(player.getUUID(), seat.seat());
            }
        }
        session.synchronizeSeats(mounted == null ? java.util.Map.of() : mounted, connected);
    }

    /** Recipient-only, short-lived cue at the actual furniture; never moves or mounts a player. */
    private void tickSeatHints() {
        var session = host.session();
        if (!session.lobby() || session.seatingStage() != top.skyeyefast.mchjong.engine.RoomSeating.Stage.POSITIONING) {
            hintedSeats.clear(); seatHintEnds.clear(); return;
        }
        var serverLevel = (ServerLevel) level;
        for (var player : serverLevel.players()) {
            int seat = session.seatOf(player.getUUID());
            if (seat < 0) { hintedSeats.remove(player.getUUID()); seatHintEnds.remove(player.getUUID()); continue; }
            if (!java.util.Objects.equals(hintedSeats.put(player.getUUID(), seat), seat)) seatHintEnds.put(player.getUUID(), ticks + 60);
            if (ticks >= seatHintEnds.getOrDefault(player.getUUID(), 0) || ticks % 5 != 0) continue;
            var stool = TableGeometry.stool(worldPosition, seat);
            if (!level.getBlockState(stool).is(MahjongContent.STOOL) || mountedAt(player, seat)) continue;
            var particle = new net.minecraft.core.particles.DustParticleOptions(0xE3BF82, 0.65f);
            for (int corner = 0; corner < 4; corner++) serverLevel.sendParticles(player, particle, false, false,
                stool.getX() + (corner % 2 == 0 ? 0.18 : 0.82), stool.getY() + 1.05,
                stool.getZ() + (corner / 2 == 0 ? 0.18 : 0.82), 1, 0, 0.04, 0, 0);
        }
    }

    private boolean mountedAt(ServerPlayer player, int seat) {
        return player.getVehicle() instanceof SeatEntity mount && mount.tablePos().equals(worldPosition) && mount.seat() == seat;
    }

    top.skyeyefast.mchjong.engine.TableRoomView projectedRoom(UUID viewer) {
        var room = host.session().roomView(viewer);
        return room.withEquipmentProblems(room.lobby() ? cachedProblems : java.util.List.of());
    }

    public ClientTableState clientState() { return clientState; }
    @VariantApi
    public TableRoomView clientRoom() { return clientState == null ? null : clientState.room(); }
    public boolean acceptClientState(TableRoomView room, ClientTableState.Snapshot snapshot) {
        if (level == null || !level.isClientSide()) throw new IllegalStateException("Client table snapshot on server");
        var next = ClientTableState.update(clientState, room, snapshot);
        if (next == null) return false;
        clientState = next;
        return true;
    }
    public BotServiceState clientBotService() { return clientBotService; }
    public void acceptBotService(BotServiceState state) {
        if (level == null || !level.isClientSide()) throw new IllegalStateException("Client bot service state on server");
        clientBotService = java.util.Objects.requireNonNull(state);
    }
    public WorldSettings.Policy clientWorldPolicy() { return clientWorldPolicy; }
    public void acceptWorldPolicy(WorldSettings.Policy policy) {
        if (level == null || !level.isClientSide()) throw new IllegalStateException("Client world policy on server");
        clientWorldPolicy = java.util.Objects.requireNonNull(policy);
    }
    public int clientRedOptions() { return clientRedOptions; }
    public void acceptRedOptions(int options) {
        if (level == null || !level.isClientSide()) throw new IllegalStateException("Client supply state on server");
        clientRedOptions = options & 63;
    }
    public long clientViewAgeMillis() { return clientState == null ? 0 : clientState.ageMillis(); }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MahjongTableBlockEntity table) {
        TableHost host = table.serverHost();
        if (host == null) {
            if (table.unreadableSave == null && table.host != null && !table.host.session().lobby()) {
                LOGGER.warn("Ending mahjong match at {} because its required table equipment is missing", pos);
                table.closeRoomMatch();
            }
            return;
        }
        table.observeHandTransition(host.session());
        host.tick();
        table.observeHandTransition(host.session());
        table.flushExperience();
        table.synchronizeEquipment();
        table.updateFreePlayHoldings();
        table.updateDebugPayments();
        table.ticks++;
        table.tickSeatHints();
        table.flushReplays();
        var worldPolicy = WorldSettings.of(level.getServer()).policy();
        long revision = host.session().revision();
        int dealTicks = host.session().dealWaitTicks();
        if (revision != table.savedRevision || dealTicks != table.savedDealTicks) {
            table.setChanged();
            table.savedRevision = revision;
            table.savedDealTicks = dealTicks;
        }
        var botState = host.botState();
        if (revision != table.sentRevision || !worldPolicy.equals(table.sentWorldPolicy)
            || !java.util.Objects.equals(botState, table.sentBotState) || table.ticks % 40 == 0) {
            table.publishNearbyViews(worldPolicy, botState);
        }
    }

    private void publishNearbyViews() {
        var worldPolicy = WorldSettings.of(level.getServer()).policy();
        var botState = host.botState();
        publishNearbyViews(worldPolicy, botState);
    }

    private void publishNearbyViews(WorldSettings.Policy worldPolicy, BotServiceState botState) {
        long revision = host.session().revision();
        var nearby = new java.util.HashSet<UUID>();
        for (ServerPlayer player : ((ServerLevel) level).players()) {
            if (player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY(), worldPosition.getZ() + 0.5) > 24 * 24)
                continue;
            if (player.connection == null || !player.connection.isAcceptingMessages()) continue;
            nearby.add(player.getUUID());
            var current = new SentView(player.connection, revision, worldPolicy, botState);
            if (!current.equals(nearbyViews.get(player.getUUID()))) {
                sendView(player, false, false);
                nearbyViews.put(player.getUUID(), current);
            } else {
                // A data-pack reload can change the rule editor's catalog without changing this room.
                top.skyeyefast.mchjong.config.YakuSets.sendIfChanged(player);
            }
        }
        nearbyViews.keySet().retainAll(nearby);
        sentRevision = revision;
        sentWorldPolicy = worldPolicy;
        sentBotState = botState;
    }

    void updateFreePlayHoldings() {
        if (host == null || !(host.session() instanceof FreePlaySession freePlay) || freePlay.lobby()) return;
        var points = new java.util.ArrayList<Long>(freePlay.capacity());
        for (int seat = 0; seat < freePlay.capacity(); seat++) points.add((long) equipment.drawerPoints(seat));
        int centre = freePlay.paymentMedium() == PaymentMedium.POINT_STICKS ? equipment.centreSticks() : 0;
        freePlay.updateHoldings(points, centre);
    }

    private boolean automatedDrawerPayments() {
        return manualPayments() && !(host.session() instanceof FreePlaySession)
            && (host.session().botOnlyMatch() || TableDebugCommands.settings(level.getServer()).autoplay);
    }

    private void updateDebugPayments() {
        var session = host.session();
        if (!equipment.matchActive() || !automatedDrawerPayments() || session.revision() == debugPaymentRevision) return;
        debugPaymentRevision = session.revision();
        long baseline = session.startingPaymentBalance();
        int deposits = session.paymentDeposits();
        var changes = java.util.stream.IntStream.range(0, session.capacity())
            .mapToObj(seat -> (long) session.paymentBalance(seat) - baseline).toList();
        if (changes.equals(debugPaymentChanges) && deposits == debugPaymentDeposits) return;
        if (debugPaymentChanges == null && deposits == 0 && changes.stream().allMatch(value -> value == 0)) return;
        debugPaymentChanges = changes;
        debugPaymentDeposits = deposits;
        // A saturated Taiwanese balance cannot be paid with drawer supplies.
        boolean payable = changes.stream().allMatch(change -> change == change.intValue());
        if (payable && equipment.settleAutomatically(changes.stream().map(Long::intValue).toList(), deposits)) setChanged();
        else LOGGER.debug("Cannot settle automated drawer payments at {} with the available supplies", worldPosition);
    }

    private void flushExperience() {
        if (host == null) return;
        var session = host.session();
        for (UUID recipient : session.pendingExperience().keySet()) {
            ServerPlayer player = ((ServerLevel) level).getServer().getPlayerList().getPlayer(recipient);
            if (player == null) continue;
            player.giveExperiencePoints(session.takeExperience(recipient));
            setChanged();
        }
    }

    UUID authorizedViewer(ServerPlayer player) {
        TableSession current = serverSession();
        if (current == null || player.level() != level || !player.isAlive() || player.isSpectator()) return null;
        if (current.lobby() && current.seatOf(player.getUUID()) >= 0
            && player.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= 64) return player.getUUID();
        return seatedViewer(player);
    }

    private UUID seatedViewer(ServerPlayer player) {
        TableSession session = host == null ? null : host.session();
        if (player.getVehicle() instanceof SeatEntity seat && seat.tablePos().equals(worldPosition)
            && seat.getFirstPassenger() == player && session != null && session.seatOf(player.getUUID()) == seat.seat()) return player.getUUID();
        return null;
    }

    public RiichiGame participantGame(ServerPlayer player) {
        var current = participantSession(player);
        return current == null ? null : current.game();
    }

    public RiichiSession participantSession(ServerPlayer player) {
        return player.level() == level && authorizedViewer(player) != null ? serverRiichiSession() : null;
    }

    public TableSession participantRoom(ServerPlayer player) {
        return player.level() == level && authorizedViewer(player) != null ? serverSession() : null;
    }

    private void sendView(ServerPlayer player, boolean open, boolean controlReply) {
        if (player.connection == null || !player.connection.isAcceptingMessages()) return;
        top.skyeyefast.mchjong.config.YakuSets.sendIfChanged(player);
        TableSession session = serverSession();
        if (session == null) {
            if (open) player.sendSystemMessage(Component.translatable("message.mchjong.corrupt"), false);
            return;
        }
        TableViewSenders.send(this, session, player, open, controlReply);
    }

    BotServiceState botState() { return host.botState(); }

    public void open(ServerPlayer player) {
        if (unreadableSave != null) {
            player.sendSystemMessage(Component.translatable("message.mchjong.corrupt"), false);
            return;
        }
        TableSession session = serverSession();
        if (session != null && !session.lobby() && authorizedViewer(player) == null) {
            player.sendSystemMessage(Component.translatable("message.mchjong.watch_in_world"), true);
            return;
        }
        sendView(player, true, false);
    }

    public boolean equipmentEditable() { return unreadableSave == null && (host == null || host.session().lobby()); }

    public boolean equipmentMember(UUID player) {
        return host == null || host.session().host() < 0 || host.session().seatOf(player) >= 0;
    }

    private boolean checkEquipmentMember(ServerPlayer player) {
        if (equipmentMember(player.getUUID())) return true;
        player.sendSystemMessage(Component.translatable("message.mchjong.equipment_members_only"), true);
        return false;
    }

    private void observeHandTransition(TableSession session) {
        if (session == null) {
            lastObservedSession = null;
            lastObservedIncarnation = null;
            lastObservedRevision = -1;
            lastPlaying = false;
            lastHandInPlay = false;
            lastDealing = false;
            lastObservedSignals = null;
            handStartingWall = 0;
            loadedStartingWall = 0;
            handStartPoints = null;
            lastHandChanges = List.of();
            cachedMonitorReading = null;
            return;
        }
        long revision = session.revision();
        var incarnation = session.incarnation();
        boolean sameSession = lastObservedSession == session;
        boolean sameIncarnation = sameSession && incarnation.equals(lastObservedIncarnation);
        if (sameIncarnation && lastObservedRevision == revision) return;
        boolean playing = session.lifecycle() == TableSession.Lifecycle.PLAYING;
        boolean handInPlay = session.handInPlay();
        var previousSignals = lastObservedSignals;
        var currentSignals = session.signals();
        boolean newMonitorHand = previousSignals == null || !sameIncarnation
            || !previousSignals.playing() || previousSignals.handEnded();
        if (currentSignals.playing() && !currentSignals.handEnded()) {
            int fallback = loadedStartingWall >= currentSignals.remaining()
                ? loadedStartingWall : currentSignals.remaining();
            handStartingWall = newMonitorHand ? fallback
                : Math.max(handStartingWall, currentSignals.remaining());
        } else if (currentSignals.handEnded()) {
            if ((previousSignals == null || !sameIncarnation)
                && loadedStartingWall > 0 && loadedStartingWall >= currentSignals.remaining()) {
                handStartingWall = loadedStartingWall;
            }
        } else if (!currentSignals.playing()) {
            handStartingWall = 0;
        }
        loadedStartingWall = 0;
        lastObservedSignals = currentSignals;
        lastObservedRevision = revision;
        cachedMonitorReading = null;
        if (!sameIncarnation) {
            lastObservedSession = session;
            lastObservedIncarnation = incarnation;
            lastPlaying = playing;
            lastHandInPlay = handInPlay;
            lastDealing = session.dealing();
            // A session renews its incarnation when its match starts, so the table saw that first hand begin.
            handStartPoints = sameSession && handInPlay ? currentSignals.points() : null;
            lastHandChanges = List.of();
            return;
        }
        boolean dealing = session.dealing();
        boolean freePlayCollectDeal = session instanceof FreePlaySession && !lastDealing && dealing;
        lastDealing = dealing;
        boolean newHand = lastPlaying && playing && !lastHandInPlay && handInPlay;
        lastPlaying = playing;
        lastHandInPlay = handInPlay;
        if (freePlayCollectDeal) {
            if (automatic() && equipment.alternateBoxes() && equipment.advanceActiveBox()) {
                ((FreePlaySession) session).clearUndo();
                lastObservedRevision = session.revision();
            }
            return;
        }
        if (!newHand) return;
        // Points rest between a settlement and the next deal, so the new starting points close the previous hand.
        var points = currentSignals.points();
        lastHandChanges = pointChanges(points, handStartPoints);
        handStartPoints = points;
        if (automatic() && equipment.alternateBoxes()) equipment.advanceActiveBox();
    }

    private void equipmentChanged() {
        debugPaymentChanges = null;
        debugPaymentRevision = -1;
        invalidatePreparation();
        appearanceChanged();
        invalidateViews();
    }

    public void openStorage(ServerPlayer player) {
        if (player.level() != level || isRemoved() || player.isSpectator() || !equipmentEditable()
            || !player.isAlive() || player.distanceToSqr(Vec3.atCenterOf(worldPosition)) > 64) {
            player.sendSystemMessage(Component.translatable("message.mchjong.equipment_locked"), true);
            return;
        }
        if (!checkEquipmentMember(player)) return;
        player.openMenu(new net.minecraft.world.SimpleMenuProvider(
            (id, inventory, owner) -> new top.skyeyefast.mchjong.item.MahjongTableMenu(id, inventory, this),
            getBlockState().getBlock().getName()));
    }

    /** Switches Alternate Boxes of an automatic table between matches. */
    public void toggleAlternateBoxes() {
        if (!automatic() || !equipmentEditable()) return;
        equipment.setAlternateBoxes(!equipment.alternateBoxes());
    }

    /** Switches Physical Payments of an automatic table between matches; turning it off gives the drawer contents and Riichi pot to {@code player}. */
    public void toggleManualPayments(net.minecraft.world.entity.player.Player player) {
        if (!automatic() || !equipmentEditable()) return;
        if (!equipment.manualPayments()) {
            equipment.setManualPayments(true);
            return;
        }
        if (isFreePlay()) {
            equipment.setManualPayments(false);
            return;
        }
        if (level instanceof ServerLevel server) {
            for (var viewer : server.players())
                if (viewer.containerMenu instanceof top.skyeyefast.mchjong.item.PointStickMenu menu && menu.belongsTo(this)) viewer.closeContainer();
        }
        var returned = new java.util.ArrayList<net.minecraft.world.item.ItemStack>();
        for (int side = 0; side < 4; side++) {
            for (int slot = 0; slot < TableEquipment.STICK_SLOTS; slot++) {
                var stack = equipment.drawer(side).removeItemNoUpdate(slot);
                if (!stack.isEmpty()) returned.add(stack);
            }
            equipment.drawer(side).setChanged();
        }
        for (var stack : equipment.abandonMatch()) if (!stack.isEmpty()) returned.add(stack);
        equipment.setManualPayments(false);
        for (var stack : returned) if (!stack.isEmpty() && !player.getInventory().add(stack)) player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
    }

    public int drawerAt(net.minecraft.world.phys.BlockHitResult hit) {
        return manualPayments() ? TableGeometry.drawerSide(hit.getLocation().subtract(TableGeometry.world(worldPosition, net.minecraft.world.phys.Vec3.ZERO))) : -1;
    }

    public boolean canUseSticks(net.minecraft.world.entity.player.Player player, int side) {
        return side >= 0 && side < 4 && manualPayments() && unreadableSave == null && player.level() == level
            && !isRemoved() && player.isAlive() && !player.isRemoved() && !player.isSpectator()
            && player.distanceToSqr(Vec3.atCenterOf(worldPosition)) <= 64 && level.getBlockEntity(worldPosition) == this
            && (equipmentEditable() ? equipmentMember(player.getUUID())
                : player instanceof ServerPlayer server && participantRoom(server) != null);
    }

    public boolean canWithdrawSticks(net.minecraft.world.entity.player.Player player, int side) {
        if (!canUseSticks(player, side)) return false;
        if (equipmentEditable()) return true;
        TableSession game = participantRoom((ServerPlayer) player);
        return game != null && (game.seatOf(player.getUUID()) == side || game.isHost(player.getUUID()) && game.trainingSeat(side));
    }

    public boolean canReceiveSticks(int side) {
        TableSession game = serverSession();
        return side >= 0 && side < (game == null ? 4 : game.capacity());
    }

    public int pointScore(int side) {
        TableSession session = serverSession();
        return session == null || session instanceof FreePlaySession ? 0 : session.paymentBalance(side);
    }

    public void openSticks(ServerPlayer player, int side) {
        serverSession();
        if (!canUseSticks(player, side)) return;
        player.openMenu(new net.minecraft.world.SimpleMenuProvider(
            (id, inventory, owner) -> new top.skyeyefast.mchjong.item.PointStickMenu(id, inventory, this, side),
            Component.translatable(equipment.cards() ? "cards.mchjong.title" : "sticks.mchjong.title", side + 1)));
    }

    public void use(ServerPlayer player, net.minecraft.world.phys.BlockHitResult hit) {
        int side = drawerAt(hit);
        if (side >= 0) openSticks(player, side);
        else if (!removeEquipment(player, hit.getDirection())) {
            if (player.isShiftKeyDown() || !equipmentEditable()) open(player);
            else openStorage(player);
        }
    }

    /** Empty-hand sneaking on the top collects the cloth between matches. */
    public boolean removeEquipment(ServerPlayer player, net.minecraft.core.Direction face) {
        if (!player.isShiftKeyDown() || !player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()
            || player.isSpectator()) return false;
        if (!equipmentEditable() || face != net.minecraft.core.Direction.UP) return false;
        if (player.level() != level || isRemoved() || !player.isAlive()
            || player.distanceToSqr(Vec3.atCenterOf(worldPosition)) > 64 || !checkEquipmentMember(player)) return true;
        var removed = equipment.removeCloth();
        if (removed.isEmpty()) return false;
        give(player, removed);
        invalidatePreparation();
        appearanceChanged();
        invalidateViews();
        return true;
    }

    public boolean useEquipment(ServerPlayer player, net.minecraft.world.item.ItemStack stack) {
        if (!stack.is(MahjongContent.CLOTH_ITEM)) return false;
        if (player.level() != level || isRemoved() || !player.isAlive()
            || player.distanceToSqr(Vec3.atCenterOf(worldPosition)) > 64 || player.isSpectator() || !equipmentEditable()) {
            player.sendSystemMessage(Component.translatable("message.mchjong.equipment_locked"), true);
            return true;
        }
        if (!checkEquipmentMember(player)) return true;
        var previous = equipment.installCloth(stack);
        if (!player.isCreative()) stack.shrink(1);
        give(player, previous);
        invalidatePreparation();
        appearanceChanged();
        invalidateViews();
        return true;
    }

    private static void give(ServerPlayer player, net.minecraft.world.item.ItemStack stack) {
        if (!stack.isEmpty() && !player.getInventory().add(stack)) player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
    }

    @Override public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        dropEquipment();
    }

    public void dropEquipment() {
        if (!(level instanceof ServerLevel server)) return;
        if (host != null) top.skyeyefast.mchjong.replay.ReplayServer.retainOnRemoval(server.getServer(), host.session());
        for (var player : server.players())
            if (player.containerMenu instanceof top.skyeyefast.mchjong.item.PointStickMenu menu && menu.belongsTo(this)) player.closeContainer();
        var pot = equipment.abandonMatch();
        // Clear before spawning: neighbor removal and explosions must never duplicate a loaded set.
        var boxes = java.util.stream.IntStream.range(0, TableEquipment.BOX_SLOTS)
            .mapToObj(slot -> equipment.boxes().removeItemNoUpdate(slot)).toList();
        equipment.boxes().setChanged();
        var scorer = equipment.scorer().removeItemNoUpdate(0);
        equipment.scorer().setChanged();
        var tileBag = equipment.tileBag().removeItemNoUpdate(0);
        equipment.tileBag().setChanged();
        var magazine = equipment.magazine().removeItemNoUpdate(0);
        equipment.magazine().setChanged();
        var cloth = equipment.removeCloth();
        var sticks = new java.util.ArrayList<net.minecraft.world.item.ItemStack>();
        for (int side = 0; side < 4; side++) for (int slot = 0; slot < TableEquipment.STICK_SLOTS; slot++)
            sticks.add(equipment.drawer(side).removeItemNoUpdate(slot));
        boxes.forEach(stack -> net.minecraft.world.level.block.Block.popResource(level, worldPosition, stack));
        net.minecraft.world.level.block.Block.popResource(level, worldPosition, scorer);
        net.minecraft.world.level.block.Block.popResource(level, worldPosition, tileBag);
        net.minecraft.world.level.block.Block.popResource(level, worldPosition, magazine);
        net.minecraft.world.level.block.Block.popResource(level, worldPosition, cloth);
        sticks.forEach(stack -> net.minecraft.world.level.block.Block.popResource(level, worldPosition, stack));
        pot.forEach(stack -> net.minecraft.world.level.block.Block.popResource(level, worldPosition, stack));
    }

    private void flushReplays() {
        TableSession game = host == null ? null : host.session();
        if (!(level instanceof ServerLevel server) || game == null || game.pendingReplays().isEmpty()
            || server.getGameTime() < nextArchiveRetry) return;
        try {
            if (top.skyeyefast.mchjong.replay.ReplayServer.flush(server.getServer(), game)) setChanged();
        } catch (java.io.IOException | RuntimeException failure) {
            nextArchiveRetry = server.getGameTime() + 20 * 60;
            LOGGER.error("Cannot archive completed mahjong hands at {}; they remain in the table save", worldPosition, failure);
            setChanged();
        }
    }

    public void sit(ServerPlayer player, int seat) {
        TableSession session = serverSession();
        if (session == null) { open(player); return; }
        if (seatedViewer(player) != null) { open(player); return; }
        if (player.isSpectator() || player.isPassenger()) return;
        String error = seatPlayer(session, player, seat);
        if (error == null) sendView(player, true, false);
        else player.sendSystemMessage(Component.translatable(error), true);
    }

    void debugSeat(ServerPlayer player, int requested) throws CommandSyntaxException {
        TableSession session = serverSession();
        if (session == null) throw TableCommands.error("message.mchjong.table_unavailable");
        int seat = requested;
        if (seat < 0) {
            seat = session.seatOf(player.getUUID());
            if (seat < 0) {
                var free = freeStools(session);
                if (free.isEmpty()) throw TableCommands.error("message.mchjong.debug_no_free_stool");
                seat = free.getFirst();
            }
        }
        if (seatedViewer(player) != null && mountedAt(player, seat)) return;
        String error = seatPlayer(session, player, seat);
        if (error != null) throw TableCommands.error(error);
    }

    private String seatPlayer(TableSession session, ServerPlayer player, int seat) {
        if (session.removedPlayer(player.getUUID())) return "message.mchjong.room_removed";
        if (seat < 0 || seat >= session.capacity()) return "message.mchjong.inactive_seat";
        if (player.level() != level || !player.isAlive() || player.isSpectator() || player.isPassenger()
            || player.connection == null) return "message.mchjong.debug_seat_unavailable";
        BlockPos stool = TableGeometry.stool(worldPosition, seat);
        if (!level.getBlockState(stool).is(MahjongContent.STOOL)) return "message.mchjong.missing_stool";
        int membership = session.seatOf(player.getUUID());
        if (membership >= 0 && membership != seat || membership < 0 && (session.occupied(seat) || !session.lobby())
            || stoolOccupied(stool)) return "message.mchjong.occupied";
        SeatEntity mount = mount(player, seat);
        if (mount == null) return "message.mchjong.debug_seat_unavailable";
        if (!session.join(player.getUUID(), player.getGameProfile().name(), seat)) {
            player.stopRiding();
            mount.discard();
            return "message.mchjong.occupied";
        }
        setChanged();
        invalidateViews();
        return null;
    }

    private boolean stoolOccupied(BlockPos stool) {
        return !level.getEntitiesOfClass(SeatEntity.class, new AABB(stool).inflate(0.1), e -> !e.isRemoved() && e.isVehicle()).isEmpty();
    }

    private java.util.List<Integer> freeStools(TableSession session) {
        var free = new java.util.ArrayList<Integer>(session.capacity());
        for (int seat = 0; seat < session.capacity(); seat++) if (freeStool(session, seat)) free.add(seat);
        return free;
    }

    private boolean freeStool(TableSession session, int seat) {
        var stool = TableGeometry.stool(worldPosition, seat);
        if (session.occupied(seat) || !(level instanceof ServerLevel server)
            || !server.getChunkSource().hasChunk(stool.getX() >> 4, stool.getZ() >> 4)
            || !level.getBlockState(stool).is(MahjongContent.STOOL) || stoolOccupied(stool)) return false;
        var link = MahjongStoolBlock.linkedSeat(server, stool);
        return link != null && link.table() == this;
    }

    java.util.List<Integer> debugCompanionStools(ServerPlayer owner) throws CommandSyntaxException {
        TableSession session = serverSession();
        if (session == null || !session.lobby() || !session.allowsCompanionPlayers())
            throw TableCommands.error("message.mchjong.debug_companion_room");
        if (owner.level() != level || !owner.isAlive() || owner.isSpectator() || seatedViewer(owner) == null)
            throw TableCommands.error("message.mchjong.debug_companion_owner");
        if (!session.canAddCompanion(owner.getUUID()))
            throw TableCommands.error("message.mchjong.debug_companion_room");
        return freeStools(session);
    }

    /** Moves a room member to the seat assigned by the authoritative game state. */
    public void autoSeat(ServerPlayer player, TableSeatPayload payload) {
        TableSession session = serverSession();
        if (session == null || !worldPosition.equals(payload.pos()) || !session.tableId().equals(payload.tableId())
            || player.level() != level || isRemoved() || level.getBlockEntity(worldPosition) != this
            || !player.isAlive() || player.isRemoved() || player.isSpectator()
            || player.distanceToSqr(Vec3.atCenterOf(worldPosition)) > 36) return;
        int seat = session.seatOf(player.getUUID());
        if (seat < 0 || seat >= session.capacity()) return;
        BlockPos stool = TableGeometry.stool(worldPosition, seat);
        if (!level.getBlockState(stool).is(MahjongContent.STOOL)) return;
        if (player.getVehicle() instanceof SeatEntity current) {
            if (current.isRemoved() || current.getFirstPassenger() != player || !current.tablePos().equals(worldPosition)) return;
            if (current.seat() == seat) {
                if (session.join(player.getUUID(), player.getGameProfile().name(), seat)) {
                    setChanged();
                    invalidateViews();
                    sendView(player, false, false);
                }
                return;
            }
        } else if (player.isPassenger()) return;

        if (!level.getEntitiesOfClass(SeatEntity.class, new AABB(stool).inflate(0.1),
                entity -> !entity.isRemoved() && entity.isVehicle()).isEmpty()) return;
        player.stopRiding();
        SeatEntity mount = mount(player, seat);
        if (mount == null) return;
        if (!session.join(player.getUUID(), player.getGameProfile().name(), seat)) {
            player.stopRiding();
            mount.discard();
            return;
        }
        setChanged();
        invalidateViews();
        sendView(player, false, false);
    }

    private static final double COMPANION_SIT_RANGE_SQR = 2.5 * 2.5;

    /**
     * Existing companions retain membership on their assigned seat; new ones need a nearby living owner
     * and receive all free stools ordered nearest-first to the companion.
     */
    public List<Integer> companionSeats(TamableAnimal companion) {
        TableSession current = serverSession();
        if (current == null || !current.allowsCompanionPlayers()
            || companion.level() != level || !companion.isAlive() || companion.isRemoved()) return List.of();
        if (current.entityBot(companion.getUUID())) {
            int seat = current.seatOf(companion.getUUID());
            return seat >= 0 ? List.of(seat) : List.of();
        }
        if (!(companion.getOwner() instanceof ServerPlayer owner) || owner.level() != level
            || !owner.isAlive() || owner.isSpectator() || owner.distanceToSqr(Vec3.atCenterOf(worldPosition)) > 64
            || !current.canAddCompanion(owner.getUUID(), companion.getUUID())) return List.of();
        var free = freeStools(current);
        if (current.host() < 0) {
            var humanStools = free.stream().filter(seat -> {
                BlockPos stool = TableGeometry.stool(worldPosition, seat);
                return clearAboveSeat(owner, stool) && !seatApproaches(owner, stool).isEmpty();
            }).toList();
            if (humanStools.isEmpty()) return List.of();
            if (humanStools.size() == 1) free.remove(humanStools.getFirst());
        }
        free.sort(java.util.Comparator.comparingDouble(seat ->
            companion.distanceToSqr(Vec3.atCenterOf(TableGeometry.stool(worldPosition, seat)))));
        return List.copyOf(free);
    }

    /** Returns a reachable standing position with an unobstructed final move onto the stool. */
    public BlockPos companionApproach(TamableAnimal companion, int seat) {
        BlockPos stool = TableGeometry.stool(worldPosition, seat);
        if (!clearAboveSeat(companion, stool)) return null;
        if (canSitFrom(companion, companion.position(), stool)) return companion.blockPosition();
        Set<BlockPos> approaches = seatApproaches(companion, stool);
        approaches.removeIf(pos -> !companion.isWithinHome(pos));
        if (approaches.isEmpty()) return null;
        var path = companion.getNavigation().createPath(approaches, 0);
        return path != null && path.canReach() ? path.getTarget() : null;
    }

    private Set<BlockPos> seatApproaches(LivingEntity rider, BlockPos stool) {
        Set<BlockPos> approaches = new HashSet<>();
        if (!(level instanceof ServerLevel server)) return approaches;
        for (BlockPos pos : BlockPos.betweenClosed(stool.offset(-1, -1, -1), stool.offset(1, 1, 1))) {
            if (!server.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) continue;
            Vec3 standing = DismountHelper.findSafeDismountLocation(rider.getType(), level, pos, true);
            if (standing != null && canSitFrom(rider, standing, stool)) approaches.add(BlockPos.containing(standing));
        }
        return approaches;
    }

    private boolean clearAboveSeat(LivingEntity rider, BlockPos stool) {
        Vec3 top = stoolTop(stool);
        AABB body = rider.getDimensions(Pose.STANDING).makeBoundingBox(top.add(0, -SeatEntity.passengerOffset(rider), 0));
        // The riding pose overlaps the stool itself; only the space above it must be clear.
        return DismountHelper.canDismountTo(level, rider, new AABB(body.minX, top.y, body.minZ, body.maxX, body.maxY, body.maxZ));
    }

    private boolean canSitFrom(LivingEntity rider, Vec3 feet, BlockPos stool) {
        return feet.distanceToSqr(Vec3.atCenterOf(stool)) <= COMPANION_SIT_RANGE_SQR
            && level.clip(new ClipContext(feet.add(0, rider.getEyeHeight(), 0), stoolTop(stool).add(0, 0.01, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, rider)).getType() == HitResult.Type.MISS;
    }

    private static Vec3 stoolTop(BlockPos stool) {
        return Vec3.atBottomCenterOf(stool).add(0, TableGeometry.STOOL_HEIGHT, 0);
    }

    public UUID companionTableId(UUID companion) {
        TableSession current = serverSession();
        return current != null && current.entityBot(companion) ? current.tableId() : null;
    }

    public boolean sitCompanion(TamableAnimal companion, int seat) {
        TableSession game = serverSession();
        if (game == null || seat < 0 || companion.isPassenger()) return false;
        if (!companionSeats(companion).contains(seat)) return false;
        BlockPos stool = TableGeometry.stool(worldPosition, seat);
        boolean bound = game.entityBot(companion.getUUID());
        if (companion.distanceToSqr(Vec3.atCenterOf(stool)) > COMPANION_SIT_RANGE_SQR
            || !level.getBlockState(stool).is(MahjongContent.STOOL) || stoolOccupied(stool)
            || !bound && (!clearAboveSeat(companion, stool) || !canSitFrom(companion, companion.position(), stool))) return false;
        SeatEntity mount = mount(companion, seat);
        if (mount == null) return false;
        Component name = companion.getName();
        String displayName = name.getContents() instanceof TranslatableContents translated
            ? translated.getKey() : name.getString();
        if (!bound && !game.joinEntityBot(companion.getOwner().getUUID(), companion.getUUID(), displayName, seat)) {
            companion.stopRiding();
            mount.discard();
            return false;
        }
        setChanged();
        invalidateViews();
        return true;
    }

    public void leaveCompanion(UUID tableId, UUID companion) {
        TableSession current = serverSession();
        if (current != null && current.tableId().equals(tableId)
            && (current.allowsCompanionPlayers() || current.entityBot(companion))) {
            current.leaveEntityBot(companion);
            setChanged();
            invalidateViews();
        }
    }

    private SeatEntity mount(net.minecraft.world.entity.LivingEntity player, int seat) {
        SeatEntity mount = new SeatEntity(MahjongContent.SEAT_ENTITY, level);
        mount.initialize(worldPosition, seat, player.getUUID());
        if (!level.addFreshEntity(mount)) return null;
        if (!player.startRiding(mount, true, true)) {
            mount.discard();
            return null;
        }
        player.setYRot(TableGeometry.yaw(seat));
        player.setXRot(30);
        return mount;
    }

    public void stoodUp(UUID player) {
        TableSession session = serverSession();
        var current = ((ServerLevel) level).getServer().getPlayerList().getPlayer(player);
        if (current != null && current.level() == level && seatedViewer(current) != null) return;
        if (session != null) {
            int assigned = session.seatOf(player);
            boolean voluntary = current != null && current.isAlive() && !current.isSpectator()
                && assigned >= 0 && level.getBlockState(TableGeometry.stool(worldPosition, assigned)).is(MahjongContent.STOOL);
            session.unseat(player, voluntary);
            setChanged();
            invalidateViews();
        }
    }

    private boolean authorizedPlayer(ServerPlayer player) {
        return player.level() == level && player.isAlive() && !player.isSpectator() && authorizedViewer(player) != null;
    }

    /** Applies an action by its index in the session's issued options. */
    public void tableAction(ServerPlayer player, TableActionPayload payload) {
        TableSession session = serverSession();
        if (session == null || !session.tableId().equals(payload.tableId()) || !authorizedPlayer(player)) return;
        observeHandTransition(session);
        if (session.act(player.getUUID(), payload.tableId(), payload.incarnation(), payload.decision(), payload.actionIndex())) {
            observeHandTransition(session);
            flushExperience();
            invalidateViews();
            setChanged();
            flushReplays();
        }
        sendView(player, false, false);
    }

    /** Applies a physical free play table action or proposal vote. */
    public void freePlayAction(ServerPlayer player, FreePlayActionPayload payload) {
        TableSession session = serverSession();
        if (!(session instanceof FreePlaySession freePlay) || !freePlay.tableId().equals(payload.tableId())
            || !authorizedPlayer(player)) return;
        observeHandTransition(freePlay);
        if (freePlay.act(player.getUUID(), payload.tableId(), payload.incarnation(), payload.sequence(), payload.action())) {
            observeHandTransition(freePlay);
            invalidateViews();
            setChanged();
        }
        sendView(player, false, false);
    }

    /** Records the player's presentation acknowledgment or skip vote. */
    public void confirmNextHand(ServerPlayer player, NextHandPayload payload) {
        TableSession session = serverSession();
        if (session == null || !session.tableId().equals(payload.tableId()) || !authorizedPlayer(player)) return;
        observeHandTransition(session);
        boolean accepted = payload.presented()
            ? session.acknowledgeSettlement(player.getUUID(), payload.tableId(), payload.incarnation(), payload.decision())
            : session.confirmNextHand(player.getUUID(), payload.tableId(), payload.incarnation(), payload.decision());
        if (accepted) {
            observeHandTransition(session);
            invalidateViews();
            setChanged();
            flushReplays();
        }
        sendView(player, false, false);
    }

    public void actRoom(ServerPlayer player, TableRoomActionPayload payload) {
        TableSession session = serverSession();
        if (session == null || !session.tableId().equals(payload.tableId()) || !authorizedPlayer(player)) return;
        var offered = session.roomView(player.getUUID()).actions();
        boolean leaving = payload.actionIndex() >= 0 && payload.actionIndex() < offered.size()
            && (offered.get(payload.actionIndex()).type() == top.skyeyefast.mchjong.engine.RoomAction.Type.LEAVE_ROOM
                || offered.get(payload.actionIndex()).type() == top.skyeyefast.mchjong.engine.RoomAction.Type.KICK);
        if (session.actRoom(player.getUUID(), payload.tableId(), payload.incarnation(), payload.decision(), payload.actionIndex())) {
            observeHandTransition(session);
            invalidateViews();
            setChanged();
            flushReplays();
            if (leaving) refreshParticipants(false);
        }
        sendView(player, false, false);
    }

    public top.skyeyefast.mchjong.engine.TableRoomView roomView(ServerPlayer player) {
        TableSession session = serverSession();
        return session == null || player.level() != level ? null : projectedRoom(authorizedViewer(player));
    }

    public void configureVariant(ServerPlayer player, TableVariantPayload payload) {
        TableSession session = serverSession();
        if (session == null || !session.tableId().equals(payload.tableId())
            || authorizedViewer(player) == null
            || !host.selectVariant(player.getUUID(), payload.incarnation(), payload.decision(), payload.variant())) return;
        serverHost();
        if (host != null) observeHandTransition(host.session());
        invalidateViews();
        setChanged();
        sendView(player, false, true);
    }

    public void configureVisibility(ServerPlayer player, top.skyeyefast.mchjong.network.RiichiVisibilityPayload payload) {
        var current = participantSession(player);
        if (current == null || !current.tableId().equals(payload.tableId())) return;
        if (current.configureHandVisibility(player.getUUID(), payload.decision(), payload.visibility())) {
            setChanged();
            invalidateViews();
            refreshParticipants(false);
        }
        sendView(player, false, true);
    }

    public void configureRules(ServerPlayer player, MahjongVariant variant, UUID tableId, UUID incarnation, long decision,
                               Supplier<? extends TableRules> proposal) {
        var session = serverSession();
        if (session == null || session.variant() != variant || !session.tableId().equals(tableId)
            || !authorizedPlayer(player)) return;
        if (session.incarnation().equals(incarnation) && decision == session.decision()) {
            var rules = proposal.get();
            // A Washizu mahjong set never fits in one box; the lobby preparation check pairs its glass and opaque boxes.
            if (rules != null
                && (!(rules instanceof RiichiRules riichi)
                    || riichi.preset() == RiichiPreset.WASHIZU
                    || equipment.canSupplyReds(riichi.sanma(), riichi.redFives()))
                && session.configureRules(player.getUUID(), decision, rules)) {
                roomConfigurationChanged();
            }
        }
        sendView(player, false, true);
    }

    public void configureClock(ServerPlayer player, MahjongVariant variant, UUID tableId, UUID incarnation, long decision,
                               TimeControl control) {
        var session = serverSession();
        if (session == null || session.variant() != variant || !session.tableId().equals(tableId)
            || !authorizedPlayer(player)) return;
        if (session.incarnation().equals(incarnation)
            && decision == session.decision() && session.configureClock(player.getUUID(), control)) roomConfigurationChanged();
        sendView(player, false, true);
    }

    private void roomConfigurationChanged() {
        serverHost();
        setChanged();
        invalidateViews();
        refreshParticipants(false);
    }

    public void reorderHand(ServerPlayer player, top.skyeyefast.mchjong.network.RiichiHandOrderPayload payload) {
        RiichiGame current = participantGame(player);
        if (current == null || !current.tableId().equals(payload.tableId())) return;
        if (current.reorderHand(player.getUUID(), payload.decision(), payload.source(), payload.target(), payload.after())) {
            setChanged();
            invalidateViews();
        }
        sendView(player, false, false);
    }

    public void sessionControl(ServerPlayer player, TableSessionControlPayload payload) {
        if (player.level() != level || !player.isAlive() || player.isSpectator()) return;
        TableSession session = serverSession();
        if (session == null || !session.tableId().equals(payload.tableId())) return;
        boolean authorized = payload.operation() == TableSessionControlPayload.Operation.RESOLVE_LEAVE
            ? session.leaveDecision(player.getUUID()) || authorizedViewer(player) != null
            : authorizedViewer(player) != null;
        if (!authorized) return;
        boolean changed = switch (payload.operation()) {
            case CONVENIENCE_HINTS -> session.configureConvenienceHints(player.getUUID(), payload.token(), payload.enabled());
            case MANUAL_TIMEOUT -> session.configureManualTimeout(player.getUUID(), payload.token(), payload.enabled());
            case REQUEST_EXIT -> payload.token() == session.decision() && session.requestExit(player.getUUID());
            case ANSWER_EXIT -> session.answerExit(player.getUUID(), payload.token(), payload.enabled());
            case RESOLVE_LEAVE -> payload.token() == session.decision()
                && session.resolveLeave(player.getUUID(), payload.enabled());
        };
        if (changed) {
            observeHandTransition(session);
            refreshParticipants(payload.operation() == TableSessionControlPayload.Operation.REQUEST_EXIT);
            setChanged();
            invalidateViews();
            flushReplays();
        } else if (payload.operation() == TableSessionControlPayload.Operation.REQUEST_EXIT) {
            player.sendSystemMessage(Component.translatable("message.mchjong.exit_unavailable"), false);
        }
        sendView(player, false, true);
    }

    public void matchAutomation(ServerPlayer player, top.skyeyefast.mchjong.network.MatchAutomationPayload payload) {
        TableSession session = serverSession();
        if (session == null || !session.tableId().equals(payload.tableId()) || !authorizedPlayer(player)) return;
        boolean changed = session.configureAutomation(player.getUUID(), payload.tableId(), payload.incarnation(),
            payload.decision(), payload.option(), payload.enabled());
        if (changed) {
            refreshParticipants(false);
            setChanged();
            invalidateViews();
        }
        sendView(player, false, true);
    }

    public void riichiControl(ServerPlayer player, RiichiControlPayload payload) {
        RiichiSession session = participantSession(player);
        if (session == null || !session.tableId().equals(payload.tableId())) {
            sendView(player, false, true);
            return;
        }
        RiichiGame game = session.game();
        boolean changed = switch (payload.operation()) {
            case AUTO_SORT -> game != null && game.configureAutoPlay(player.getUUID(), payload.token(), top.skyeyefast.mchjong.engine.RiichiAutoPlay.Option.SORT, payload.enabled());
            case AUTO_KITA -> game != null && game.configureAutoPlay(player.getUUID(), payload.token(), top.skyeyefast.mchjong.engine.RiichiAutoPlay.Option.KITA, payload.enabled());
            case OPEN_HANDS -> session.configureOpenHands(player.getUUID(), payload.token(), payload.enabled());
        };
        if (changed) {
            refreshParticipants(false);
            setChanged();
            invalidateViews();
            flushReplays();
        }
        sendView(player, false, true);
    }

    private void refreshParticipants(boolean openVote) {
        TableSession session = host.session();
        for (ServerPlayer participant : ((ServerLevel) level).players()) {
            if (!(participant.getVehicle() instanceof SeatEntity seat) || !seat.tablePos().equals(worldPosition)) continue;
            if (session.seatOf(participant.getUUID()) < 0) participant.stopRiding();
            sendView(participant, openVote && session.roomView(participant.getUUID()).exitVote() != null, false);
        }
    }

    @Override protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput output) {
        super.saveAdditional(output);
        equipment.save(output);
        if (unreadableSave != null) output.store("session", com.mojang.serialization.Codec.BYTE_BUFFER, java.nio.ByteBuffer.wrap(unreadableSave));
        else if (host != null) {
            output.store("session", com.mojang.serialization.Codec.BYTE_BUFFER, java.nio.ByteBuffer.wrap(host.save().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            if (handStartingWall > 0) output.putInt("starting_wall", handStartingWall);
            savedRevision = host.session().revision();
            savedDealTicks = host.session().dealWaitTicks();
        }
    }

    @Override protected void loadAdditional(net.minecraft.world.level.storage.ValueInput input) {
        super.loadAdditional(input);
        equipment.load(input);
        invalidatePreparation();
        seatsSyncedOnce = false;
        if (input.list("boxes", net.minecraft.world.item.ItemStack.OPTIONAL_CODEC).isPresent()) {
            host = null;
            observedAdvancements = null;
            observeHandTransition(null);
            unreadableSave = null;
            invalidateViews();
            savedRevision = -1;
            savedDealTicks = -1;
        }
        var encodedSession = input.read("session", com.mojang.serialization.Codec.BYTE_BUFFER);
        if (encodedSession.isPresent()) {
            observedAdvancements = null;
            observeHandTransition(null);
            var bytes = encodedSession.get();
            byte[] saved = new byte[bytes.remaining()];
            bytes.get(saved);
            try {
                String encoded = java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(saved)).toString();
                host = TableHost.restore(encoded);
                loadedStartingWall = Math.max(0, input.getIntOr("starting_wall", 0));
                unreadableSave = null;
                invalidateViews();
                savedRevision = host.session().revision();
                savedDealTicks = host.session().dealWaitTicks();
            } catch (MahjongVariant.UnknownName missing) {
                host = null;
                unreadableSave = null;
                invalidateViews();
                savedRevision = -1;
                savedDealTicks = -1;
                LOGGER.warn("Dropped mahjong table session at {} for missing variant {}", worldPosition, missing.variantName());
            } catch (FreePlayProfile.UnknownProfile missing) {
                host = null;
                unreadableSave = null;
                invalidateViews();
                savedRevision = -1;
                savedDealTicks = -1;
                LOGGER.warn("Dropped mahjong table session at {} for missing free play profile {}", worldPosition, missing.profileId());
            } catch (RuntimeException | java.nio.charset.CharacterCodingException error) {
                unreadableSave = saved;
                host = null;
                invalidateViews();
                savedRevision = -1;
                savedDealTicks = -1;
                LOGGER.error("Cannot load mahjong table at {}. Original save retained.", worldPosition, error);
            }
        }
        if (input.childrenList("boxes").isPresent() || encodedSession.isPresent()) {
            if (host != null) {
                equipment.selectSession(host.session());
                observeAdvancements(host.session());
                observeHandTransition(host.session());
            } else {
                equipment.reconcileLoadedSelection();
            }
        }
    }

    @Override protected void writeAppearance(CompoundTag tag) {
        super.writeAppearance(tag);
        equipment.writeAppearance(tag);
    }

}
