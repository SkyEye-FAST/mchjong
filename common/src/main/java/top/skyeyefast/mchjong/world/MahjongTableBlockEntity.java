package top.skyeyefast.mchjong.world;

import java.security.SecureRandom;
import java.util.UUID;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import top.skyeyefast.mchjong.network.PayloadPackets;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.RiichiGame;
import top.skyeyefast.mchjong.engine.RiichiRig;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.McrCodec;
import top.skyeyefast.mchjong.engine.McrSession;
import top.skyeyefast.mchjong.engine.SichuanSession;
import top.skyeyefast.mchjong.engine.TaiwanSession;
import top.skyeyefast.mchjong.engine.TaiwanCodec;
import top.skyeyefast.mchjong.network.TaiwanViewPayload;
import top.skyeyefast.mchjong.engine.SichuanCodec;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.network.NextHandPayload;
import top.skyeyefast.mchjong.network.RiichiActionPayload;
import top.skyeyefast.mchjong.network.TableActionPayload;
import top.skyeyefast.mchjong.network.McrViewPayload;
import top.skyeyefast.mchjong.network.SichuanViewPayload;
import top.skyeyefast.mchjong.network.TableRoomActionPayload;
import top.skyeyefast.mchjong.network.RiichiControlPayload;
import top.skyeyefast.mchjong.network.TableSessionControlPayload;
import top.skyeyefast.mchjong.network.TableVariantPayload;
import top.skyeyefast.mchjong.network.TableNetworking;
import top.skyeyefast.mchjong.network.TableSeatPayload;
import top.skyeyefast.mchjong.network.RiichiViewPayload;

public final class MahjongTableBlockEntity extends FurnitureBlockEntity {
    private static final Logger LOGGER = LoggerFactory.getLogger("mchjong");
    private static final SecureRandom SEEDS = new SecureRandom();
    private static final java.util.Set<MahjongTableBlockEntity> TABLES = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private TableHost host;
    private byte[] unreadableSave;
    private int ticks;
    private long sentRevision = -1;
    private WorldSettings.Policy sentWorldPolicy;
    private RiichiView clientView;
    private top.skyeyefast.mchjong.engine.RiichiRoomSettings clientRiichiSettings;
    private McrSession.View clientMcrView;
    private SichuanSession.View clientSichuanView;
    private top.skyeyefast.mchjong.item.SichuanDeck clientSichuanDeck;
    private net.minecraft.world.item.DyeColor clientSichuanCloth;
    private top.skyeyefast.mchjong.engine.SichuanRoomSettings clientSichuanSettings;
    private TaiwanSession.View clientTaiwanView;
    private top.skyeyefast.mchjong.item.TaiwanDeck clientTaiwanDeck;
    private net.minecraft.world.item.DyeColor clientTaiwanCloth;
    private top.skyeyefast.mchjong.engine.TaiwanRoomSettings clientTaiwanSettings;
    private top.skyeyefast.mchjong.engine.TimeControl clientMcrTimeControl;
    private top.skyeyefast.mchjong.engine.TableRoomView clientTableRoom;
    private top.skyeyefast.mchjong.item.McrDeck clientMcrDeck;
    private net.minecraft.world.item.DyeColor clientMcrCloth;
    private MahjongVariant clientVariant = MahjongVariant.RIICHI;
    private BotServiceState clientBotService;
    private WorldSettings.Policy clientWorldPolicy;
    private int clientRedOptions;
    private long clientViewReceivedNanos;
    private long nextArchiveRetry;
    private final TableEquipment equipment = new TableEquipment(this::equipmentChanged);
    private boolean syncingEquipment;
    private java.util.List<Integer> debugPaymentChanges;
    private int debugPaymentDeposits;
    private long debugPaymentRevision = -1;
    private final java.util.Map<UUID, Integer> hintedSeats = new java.util.HashMap<>();
    private final java.util.Map<UUID, Integer> seatHintEnds = new java.util.HashMap<>();

    public TableEquipment equipment() { return equipment; }
    public boolean automatic() { return getBlockState().is(MahjongContent.AUTO_TABLE); }

    public MahjongTableBlockEntity(BlockPos pos, BlockState state) { super(MahjongContent.TABLE_ENTITY, pos, state); }

    @Override public void setLevel(Level level) {
        super.setLevel(level);
        if (!level.isClientSide) TABLES.add(this);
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

    static java.util.List<MahjongTableBlockEntity> nearbyTables(ServerLevel level, net.minecraft.world.phys.Vec3 pos) {
        return java.util.List.copyOf(TABLES).stream().filter(table -> table.level == level && !table.isRemoved()
            && pos.distanceToSqr(table.worldPosition.getCenter()) <= 24 * 24
            && level.getChunkSource().hasChunk(table.worldPosition.getX() >> 4, table.worldPosition.getZ() >> 4)
            && level.getBlockEntity(table.worldPosition) == table).toList();
    }

    Component debugStools() {
        Component[] names = new Component[4];
        java.util.Arrays.fill(names, Component.translatable("message.mchjong.debug_empty_stool"));
        for (var mount : level.getEntitiesOfClass(SeatEntity.class, new AABB(worldPosition).inflate(4))) {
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
        host.session().closeMatch();
        synchronizeEquipment();
        refreshParticipants(false);
        flushReplays();
        setChanged();
        sentRevision = -1;
        return true;
    }

    boolean removeLobbyPlayer(UUID player) {
        var session = memberRoom(player);
        if (session == null || !session.removeLobbyPlayer(player)) return false;
        refreshParticipants(false);
        setChanged();
        sentRevision = -1;
        return true;
    }

    boolean queueDebugRig(RiichiRig scenario) {
        var session = serverRiichiSession();
        return session != null && session.queueRig(scenario);
    }

    void startDebugBotMatch(MahjongVariant variant, String preset) throws CommandSyntaxException {
        serverHost();
        if (host == null || unreadableSave != null) throw TableCommands.error("message.mchjong.table_unavailable");
        var previous = host;
        var policy = WorldSettings.of(level.getServer()).policy().gamePolicy();
        var replacement = TableHost.debugRoom(previous.session().tableId(), SEEDS.nextLong(), variant, preset);
        if (replacement.riichi() != null && policy.forcedPreset() != null
            && policy.forcedPreset() != replacement.riichi().rules().preset())
            throw TableCommands.error("message.mchjong.debug_botmatch_unavailable");
        replacement.session().configureDebug(TableDebugCommands.settings(level.getServer()));
        if (previous.riichi() != null && replacement.riichi() != null && previous.riichi().pendingRig() != null)
            replacement.riichi().queueRig(previous.riichi().pendingRig());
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
        if (replacement.riichi() != null && policy.forcedPreset() != null
            && policy.forcedPreset() != replacement.riichi().rules().preset())
            throw TableCommands.error("message.mchjong.debug_start_unavailable");
        replacement.session().configureDebug(TableDebugCommands.settings(level.getServer()));
        if (previous.riichi() != null && replacement.riichi() != null && previous.riichi().pendingRig() != null)
            replacement.riichi().queueRig(previous.riichi().pendingRig());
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
        synchronizeEquipment();
        appearanceChanged();
        setChanged();
        publishNearbyViews();
    }

    private TableHost serverHost() {
        if (level == null || level.isClientSide) throw new IllegalStateException("Private state accessed outside server");
        if (unreadableSave != null) return null;
        if (host == null) host = new TableHost(UUID.randomUUID(), SEEDS.nextLong());
        host.session().configureDebug(TableDebugCommands.settings(level.getServer()));
        var policy = WorldSettings.of(level.getServer()).policy();
        if (host.prepare(equipment, automatic(), policy.gamePolicy())) appearanceChanged();
        synchronizeEquipment();
        if (!host.available(equipment)) return null;
        synchronizeSeats();
        return host;
    }

    private RiichiGame serverGame() {
        var current = serverHost();
        return current == null ? null : current.riichiGame();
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
        boolean active = host != null && !host.session().lobby()
            && (host.session().lifecycle() != TableSession.Lifecycle.FINISHED
                || equipment.matchActive() && automaticPayments());
        if (automatic() || syncingEquipment || equipment.matchActive() == active) return;
        syncingEquipment = true;
        try {
            for (var player : ((ServerLevel) level).players())
                if (player.containerMenu instanceof top.skyeyefast.mchjong.item.PointStickMenu menu && menu.belongsTo(this)) player.closeContainer();
            if (active) {
                if (!equipment.prepareMatch()) throw new IllegalStateException("Starting match without its reserved supplies");
            }
            else {
                equipment.endMatch();
                debugPaymentChanges = null;
            }
            setChanged();
        } finally { syncingEquipment = false; }
    }

    private void synchronizeSeats() {
        TableSession session = host.session();
        var mounted = new java.util.HashMap<UUID, Integer>();
        var connected = new java.util.HashSet<UUID>();
        for (ServerPlayer player : ((ServerLevel) level).getServer().getPlayerList().getPlayers()) connected.add(player.getUUID());
        for (SeatEntity seat : level.getEntitiesOfClass(SeatEntity.class, new AABB(worldPosition).inflate(4))) {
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
                        Component.translatable("wind.mchjong." + new String[]{"east", "south", "west", "north"}[assigned]),
                        destination.getX(), destination.getY(), destination.getZ()));
                }
            } else if (level.getBlockState(TableGeometry.stool(worldPosition, seat.seat())).is(MahjongContent.STOOL))
                mounted.put(player.getUUID(), seat.seat());
        }
        session.synchronizeSeats(mounted, connected);
    }

    /** Recipient-only, short-lived cue at the actual furniture; never moves or mounts a player. */
    private void tickSeatHints() {
        var session = host.session();
        if (!session.lobby() || session.roomView(null).seating() != top.skyeyefast.mchjong.engine.RoomSeating.Stage.POSITIONING) {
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
            var particle = new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.89f, 0.75f, 0.51f), 0.65f);
            for (int corner = 0; corner < 4; corner++) serverLevel.sendParticles(player, particle, false,
                stool.getX() + (corner % 2 == 0 ? 0.18 : 0.82), stool.getY() + 1.05,
                stool.getZ() + (corner / 2 == 0 ? 0.18 : 0.82), 1, 0, 0.04, 0, 0);
        }
    }

    private boolean mountedAt(ServerPlayer player, int seat) {
        return player.getVehicle() instanceof SeatEntity mount && mount.tablePos().equals(worldPosition) && mount.seat() == seat;
    }

    private top.skyeyefast.mchjong.engine.TableRoomView projectedRoom(UUID viewer) {
        var room = host.session().roomView(viewer);
        return room.withEquipmentProblems(room.lobby() ? equipment.preparationProblems(host.session(), automatic()) : java.util.List.of());
    }

    public RiichiView clientView() { return clientView; }
    public top.skyeyefast.mchjong.engine.RiichiRoomSettings clientRiichiSettings() { return clientRiichiSettings; }
    public void acceptRiichiSettings(top.skyeyefast.mchjong.engine.RiichiRoomSettings settings) {
        if (level == null || !level.isClientSide) throw new IllegalStateException("Client Riichi settings on server");
        clientRiichiSettings = java.util.Objects.requireNonNull(settings);
    }
    public MahjongVariant clientVariant() { return clientVariant; }
    public void acceptVariant(MahjongVariant value) { clientVariant = java.util.Objects.requireNonNull(value); }
    public McrSession.View clientMcrView() { return clientMcrView; }
    public top.skyeyefast.mchjong.engine.TimeControl clientMcrTimeControl() { return clientMcrTimeControl; }
    public top.skyeyefast.mchjong.engine.TableRoomView clientTableRoom() { return clientTableRoom; }
    public top.skyeyefast.mchjong.item.McrDeck clientMcrDeck() { return clientMcrDeck; }
    public net.minecraft.world.item.DyeColor clientMcrCloth() { return clientMcrCloth; }
    public void acceptMcrView(McrSession.View view, top.skyeyefast.mchjong.engine.TableRoomView room,
                              top.skyeyefast.mchjong.item.McrDeck deck,
                              net.minecraft.world.item.DyeColor cloth, top.skyeyefast.mchjong.engine.TimeControl timeControl) {
        if (level == null || !level.isClientSide) throw new IllegalStateException("Client MCR snapshot on server");
        if (clientTableRoom != null && clientTableRoom.tableId().equals(room.tableId())
            && clientTableRoom.incarnation().equals(room.incarnation()) && room.revision() < clientTableRoom.revision()) return;
        clientMcrView = view;
        clientMcrTimeControl = timeControl;
        clientViewReceivedNanos = System.nanoTime();
        clientTableRoom = room;
        clientMcrDeck = deck;
        clientMcrCloth = cloth;
        clientVariant = MahjongVariant.MCR;
    }
    public top.skyeyefast.mchjong.engine.TableRoomView clientRoom() { return clientTableRoom; }
    public SichuanSession.View clientSichuanView() { return clientSichuanView; }
    public top.skyeyefast.mchjong.item.SichuanDeck clientSichuanDeck() { return clientSichuanDeck; }
    public net.minecraft.world.item.DyeColor clientSichuanCloth() { return clientSichuanCloth; }
    public top.skyeyefast.mchjong.engine.SichuanRoomSettings clientSichuanSettings() { return clientSichuanSettings; }
    public void acceptSichuanView(SichuanSession.View view, top.skyeyefast.mchjong.engine.TableRoomView room,
                                  top.skyeyefast.mchjong.item.SichuanDeck deck, net.minecraft.world.item.DyeColor cloth,
                                  top.skyeyefast.mchjong.engine.SichuanRoomSettings settings) {
        if (level == null || !level.isClientSide) throw new IllegalStateException("Client Sichuan snapshot on server");
        if (clientTableRoom != null && clientTableRoom.tableId().equals(room.tableId())
            && clientTableRoom.incarnation().equals(room.incarnation()) && room.revision() < clientTableRoom.revision()) return;
        clientSichuanView = view;
        clientSichuanDeck = deck;
        clientSichuanCloth = cloth;
        clientSichuanSettings = java.util.Objects.requireNonNull(settings);
        clientTableRoom = room;
        clientViewReceivedNanos = System.nanoTime();
        clientVariant = MahjongVariant.SICHUAN;
    }
    public TaiwanSession.View clientTaiwanView() { return clientTaiwanView; }
    public top.skyeyefast.mchjong.item.TaiwanDeck clientTaiwanDeck() { return clientTaiwanDeck; }
    public net.minecraft.world.item.DyeColor clientTaiwanCloth() { return clientTaiwanCloth; }
    public top.skyeyefast.mchjong.engine.TaiwanRoomSettings clientTaiwanSettings() { return clientTaiwanSettings; }
    public void acceptTaiwanView(TaiwanSession.View view, top.skyeyefast.mchjong.engine.TableRoomView room,
                                  top.skyeyefast.mchjong.item.TaiwanDeck deck, net.minecraft.world.item.DyeColor cloth,
                                  top.skyeyefast.mchjong.engine.TaiwanRoomSettings settings) {
        if (level == null || !level.isClientSide) throw new IllegalStateException("Client Taiwan snapshot on server");
        if (clientTableRoom != null && clientTableRoom.tableId().equals(room.tableId())
            && clientTableRoom.incarnation().equals(room.incarnation()) && room.revision() < clientTableRoom.revision()) return;
        clientTaiwanView = view;
        clientTaiwanDeck = deck;
        clientTaiwanCloth = cloth;
        clientTaiwanSettings = java.util.Objects.requireNonNull(settings);
        clientTableRoom = room;
        clientViewReceivedNanos = System.nanoTime();
        clientVariant = MahjongVariant.TAIWAN;
    }
    public BotServiceState clientBotService() { return clientBotService; }
    public void acceptBotService(BotServiceState state) {
        if (level == null || !level.isClientSide) throw new IllegalStateException("Client bot service state on server");
        clientBotService = java.util.Objects.requireNonNull(state);
    }
    public void acceptRoom(top.skyeyefast.mchjong.engine.TableRoomView room) {
        if (level == null || !level.isClientSide) throw new IllegalStateException("Client room state on server");
        clientTableRoom = java.util.Objects.requireNonNull(room);
    }
    public WorldSettings.Policy clientWorldPolicy() { return clientWorldPolicy; }
    public void acceptWorldPolicy(WorldSettings.Policy policy) {
        if (level == null || !level.isClientSide) throw new IllegalStateException("Client world policy on server");
        clientWorldPolicy = java.util.Objects.requireNonNull(policy);
    }
    public int clientRedOptions() { return clientRedOptions; }
    public void acceptRedOptions(int options) {
        if (level == null || !level.isClientSide) throw new IllegalStateException("Client supply state on server");
        clientRedOptions = options & 63;
    }
    public long clientViewAgeMillis() { return Math.max(0, System.nanoTime() - clientViewReceivedNanos) / 1_000_000L; }
    public void acceptView(RiichiView view) {
        if (level == null || !level.isClientSide) throw new IllegalStateException("Client snapshot on server");
        if (view != null && clientView != null && clientView.tableId().equals(view.tableId()) && view.revision() < clientView.revision()) return;
        clientView = view;
        clientViewReceivedNanos = System.nanoTime();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MahjongTableBlockEntity table) {
        TableHost host = table.serverHost();
        if (host == null) return;
        host.tick();
        table.flushExperience();
        table.synchronizeEquipment();
        table.updateDebugPayments();
        table.ticks++;
        table.tickSeatHints();
        table.flushReplays();
        var worldPolicy = WorldSettings.of(level.getServer()).policy();
        if (host.session().revision() != table.sentRevision || !worldPolicy.equals(table.sentWorldPolicy) || table.ticks % 40 == 0) {
            table.setChanged();
            table.publishNearbyViews();
        }
    }

    private void publishNearbyViews() {
        for (ServerPlayer player : ((ServerLevel) level).players()) {
            if (player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY(), worldPosition.getZ() + 0.5) <= 24 * 24)
                sendView(player, false, false);
        }
        sentRevision = host.session().revision();
        sentWorldPolicy = WorldSettings.of(level.getServer()).policy();
    }

    private boolean automaticPayments() {
        return !automatic() && (host.session().botOnlyMatch() || TableDebugCommands.settings(level.getServer()).autoplay);
    }

    private void updateDebugPayments() {
        var session = host.session();
        if (!equipment.matchActive() || !automaticPayments() || session.revision() == debugPaymentRevision) return;
        debugPaymentRevision = session.revision();
        var riichi = host.riichiGame();
        int baseline = riichi == null ? 500 : riichi.rules().startingPoints();
        int deposits = riichi == null ? 0 : riichi.riichiSticks();
        var changes = java.util.stream.IntStream.range(0, session.capacity())
            .mapToObj(seat -> pointScore(session, seat) - baseline).toList();
        if (changes.equals(debugPaymentChanges) && deposits == debugPaymentDeposits) return;
        if (debugPaymentChanges == null && deposits == 0 && changes.stream().allMatch(value -> value == 0)) return;
        debugPaymentChanges = changes;
        debugPaymentDeposits = deposits;
        if (equipment.settleAutomatically(changes, deposits)) setChanged();
        else LOGGER.debug("Cannot settle automated drawer payments at {} with the available supplies", worldPosition);
    }

    private void flushExperience() {
        RiichiSession game = host == null ? null : host.riichi();
        if (game == null || game.pendingExperience().isEmpty()) return;
        for (var entry : game.pendingExperience().entrySet()) {
            ServerPlayer player = ((ServerLevel) level).getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null) continue;
            player.giveExperiencePoints(game.takeExperience(entry.getKey()));
            setChanged();
        }
    }

    private UUID authorizedViewer(ServerPlayer player) {
        TableSession current = serverSession();
        if (current == null || player.serverLevel() != level || !player.isAlive() || player.isSpectator()) return null;
        if (current.lobby() && current.seatOf(player.getUUID()) >= 0
            && player.distanceToSqr(worldPosition.getCenter()) <= 64) return player.getUUID();
        return seatedViewer(player);
    }

    private UUID seatedViewer(ServerPlayer player) {
        TableSession session = host == null ? null : host.session();
        if (player.getVehicle() instanceof SeatEntity seat && seat.tablePos().equals(worldPosition)
            && seat.getFirstPassenger() == player && session != null && session.seatOf(player.getUUID()) == seat.seat()) return player.getUUID();
        return null;
    }

    public RiichiGame participantGame(ServerPlayer player) {
        return player.serverLevel() == level && authorizedViewer(player) != null ? serverGame() : null;
    }

    public RiichiSession participantSession(ServerPlayer player) {
        return player.serverLevel() == level && authorizedViewer(player) != null ? serverRiichiSession() : null;
    }

    public TableSession participantRoom(ServerPlayer player) {
        return player.serverLevel() == level && authorizedViewer(player) != null ? serverSession() : null;
    }

    private void sendView(ServerPlayer player, boolean open, boolean controlReply) {
        if (player.connection == null || !player.connection.isAcceptingMessages()) return;
        top.skyeyefast.mchjong.config.YakuSets.sendIfChanged(player);
        TableSession current = serverSession();
        if (current != null) switch (current.variant()) {
            case MCR -> { sendMcrView(player, open, controlReply); return; }
            case SICHUAN -> { sendSichuanView(player, open, controlReply); return; }
            case TAIWAN -> { sendTaiwanView(player, open, controlReply); return; }
            case RIICHI -> { }
        }
        RiichiSession session = serverRiichiSession();
        if (session == null) {
            if (open) player.displayClientMessage(Component.translatable("message.mchjong.corrupt"), false);
            return;
        }
        var policy = WorldSettings.of(level.getServer()).policy();
        UUID viewer = authorizedViewer(player);
        RiichiView snapshot = viewer == null ? session.spectatorView(policy.spectatorHandVisibility()) : session.view(viewer);
        player.connection.send(PayloadPackets.clientbound(
            new RiichiViewPayload(worldPosition, snapshot == null ? "" : TableNetworking.JSON.toJson(snapshot), open, controlReply,
                session.leaveDecision(player.getUUID()), equipment.redOptions(), projectedRoom(viewer),
                session.roomSettings(), host.botState(), policy,
                session.variant())));
    }

    private void sendMcrView(ServerPlayer player, boolean open, boolean controlReply) {
        McrSession session = host == null ? null : host.mcr();
        if (session == null || player.serverLevel() != level) return;
        var stock = equipment.mcrStock();
        UUID viewer = authorizedViewer(player);
        var snapshot = session.view(viewer);
        player.connection.send(PayloadPackets.clientbound(new McrViewPayload(worldPosition,
            snapshot == null ? "" : McrCodec.encodeSessionView(snapshot),
            projectedRoom(viewer),
            stock == null ? null : stock.deck(), equipment.clothColor(), open, controlReply, session.leaveDecision(player.getUUID()), session.timeControl(), WorldSettings.of(level.getServer()).policy())));
    }

    private void sendSichuanView(ServerPlayer player, boolean open, boolean controlReply) {
        SichuanSession session = host == null ? null : host.sichuan();
        if (session == null || player.serverLevel() != level) return;
        UUID viewer = authorizedViewer(player);
        var snapshot = session.view(viewer);
        player.connection.send(PayloadPackets.clientbound(new SichuanViewPayload(worldPosition,
            snapshot == null ? "" : SichuanCodec.encodeSessionView(snapshot), projectedRoom(viewer),
            equipment.sichuanStock(), equipment.clothColor(), open, controlReply, session.leaveDecision(player.getUUID()), session.roomSettings(), WorldSettings.of(level.getServer()).policy())));
    }

    private void sendTaiwanView(ServerPlayer player, boolean open, boolean controlReply) {
        TaiwanSession session = host == null ? null : host.taiwan();
        if (session == null || player.serverLevel() != level) return;
        UUID viewer = authorizedViewer(player);
        var snapshot = session.lobby() ? null : session.view(viewer);
        player.connection.send(PayloadPackets.clientbound(new TaiwanViewPayload(worldPosition,
            snapshot == null ? "" : TaiwanCodec.encodeSessionView(snapshot), projectedRoom(viewer),
            equipment.taiwanStock(session.rules()), equipment.clothColor(), open, controlReply, session.leaveDecision(player.getUUID()), session.roomSettings(), WorldSettings.of(level.getServer()).policy())));
    }

    public void open(ServerPlayer player) {
        if (unreadableSave != null) {
            player.displayClientMessage(Component.translatable("message.mchjong.corrupt"), false);
            return;
        }
        TableSession session = serverSession();
        if (session != null && !session.lobby() && authorizedViewer(player) == null) {
            player.displayClientMessage(Component.translatable("message.mchjong.watch_in_world"), true);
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
        player.displayClientMessage(Component.translatable("message.mchjong.equipment_members_only"), true);
        return false;
    }

    private void equipmentChanged() {
        debugPaymentChanges = null;
        debugPaymentRevision = -1;
        appearanceChanged();
        sentRevision = -1;
    }

    public void openStorage(ServerPlayer player) {
        if (player.serverLevel() != level || isRemoved() || player.isSpectator() || !equipmentEditable()
            || !player.isAlive() || player.distanceToSqr(worldPosition.getCenter()) > 64) {
            player.displayClientMessage(Component.translatable("message.mchjong.equipment_locked"), true);
            return;
        }
        if (!checkEquipmentMember(player)) return;
        player.openMenu(new net.minecraft.world.SimpleMenuProvider(
            (id, inventory, owner) -> new top.skyeyefast.mchjong.item.MahjongTableMenu(id, inventory, this),
            Component.translatable("storage.mchjong.title")));
    }

    public int drawerAt(net.minecraft.world.phys.BlockHitResult hit) {
        return automatic() ? -1 : TableGeometry.drawerSide(hit.getLocation().subtract(TableGeometry.world(worldPosition, net.minecraft.world.phys.Vec3.ZERO)));
    }

    public boolean canUseSticks(net.minecraft.world.entity.player.Player player, int side) {
        return side >= 0 && side < 4 && !automatic() && unreadableSave == null && player.level() == level
            && !isRemoved() && player.isAlive() && !player.isRemoved() && !player.isSpectator()
            && player.distanceToSqr(worldPosition.getCenter()) <= 64 && level.getBlockEntity(worldPosition) == this
            && (equipmentEditable() || player instanceof ServerPlayer server && participantRoom(server) != null);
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
        return pointScore(serverSession(), side);
    }

    private static int pointScore(TableSession session, int side) {
        if (session instanceof McrSession mcr) {
            var view = mcr.view(null);
            return view == null ? 500 : 500 + view.game().seats().get(side).points();
        }
        if (session instanceof TaiwanSession taiwan)
            return taiwan.game() == null ? 500 : Math.toIntExact(500 + taiwan.scores().get(side));
        if (session instanceof SichuanSession sichuan)
            return sichuan.game() == null ? 500 : 500 + sichuan.game().scores().get(side);
        RiichiGame game = session instanceof RiichiSession riichi ? riichi.game() : null;
        return game == null || side >= game.rules().players() ? 0 : game.points(side);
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
        if (player.serverLevel() != level || isRemoved() || !player.isAlive()
            || player.distanceToSqr(worldPosition.getCenter()) > 64 || !checkEquipmentMember(player)) return true;
        var removed = equipment.removeCloth();
        if (removed.isEmpty()) return false;
        give(player, removed);
        appearanceChanged();
        sentRevision = -1;
        return true;
    }

    public boolean useEquipment(ServerPlayer player, net.minecraft.world.item.ItemStack stack) {
        if (!stack.is(MahjongContent.CLOTH_ITEM)) return false;
        if (player.serverLevel() != level || isRemoved() || !player.isAlive()
            || player.distanceToSqr(worldPosition.getCenter()) > 64 || player.isSpectator() || !equipmentEditable()) {
            player.displayClientMessage(Component.translatable("message.mchjong.equipment_locked"), true);
            return true;
        }
        if (!checkEquipmentMember(player)) return true;
        var previous = equipment.installCloth(stack);
        if (!player.isCreative()) stack.shrink(1);
        give(player, previous);
        appearanceChanged();
        sentRevision = -1;
        return true;
    }

    private static void give(ServerPlayer player, net.minecraft.world.item.ItemStack stack) {
        if (!stack.isEmpty() && !player.getInventory().add(stack)) player.drop(stack, false);
    }

    public void dropEquipment() {
        if (level == null || level.isClientSide) return;
        for (var player : ((ServerLevel) level).players())
            if (player.containerMenu instanceof top.skyeyefast.mchjong.item.PointStickMenu menu && menu.belongsTo(this)) player.closeContainer();
        var pot = equipment.abandonMatch();
        // Clear before spawning: neighbor removal and explosions must never duplicate a loaded set.
        var boxes = java.util.stream.IntStream.range(0, TableEquipment.BOX_SLOTS)
            .mapToObj(slot -> equipment.boxes().removeItemNoUpdate(slot)).toList();
        equipment.boxes().setChanged();
        var cloth = equipment.removeCloth();
        var sticks = new java.util.ArrayList<net.minecraft.world.item.ItemStack>();
        for (int side = 0; side < 4; side++) for (int slot = 0; slot < TableEquipment.STICK_SLOTS; slot++)
            sticks.add(equipment.drawer(side).removeItemNoUpdate(slot));
        boxes.forEach(stack -> net.minecraft.world.level.block.Block.popResource(level, worldPosition, stack));
        net.minecraft.world.level.block.Block.popResource(level, worldPosition, cloth);
        sticks.forEach(stack -> net.minecraft.world.level.block.Block.popResource(level, worldPosition, stack));
        pot.forEach(stack -> net.minecraft.world.level.block.Block.popResource(level, worldPosition, stack));
        flushReplays();
    }

    private void flushReplays() {
        TableSession game = host == null ? null : host.session();
        boolean pending = game instanceof RiichiSession riichi && !riichi.pendingReplays().isEmpty()
            || game instanceof McrSession mcr && !mcr.pendingReplays().isEmpty()
            || game instanceof SichuanSession sichuan && !sichuan.pendingReplays().isEmpty()
            || game instanceof TaiwanSession taiwan && !taiwan.pendingReplays().isEmpty();
        if (!(level instanceof ServerLevel server) || !pending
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
        else player.displayClientMessage(Component.translatable(error), true);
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
        if (player.serverLevel() != level || !player.isAlive() || player.isSpectator() || player.isPassenger()
            || player.connection == null) return "message.mchjong.debug_seat_unavailable";
        BlockPos stool = TableGeometry.stool(worldPosition, seat);
        if (!level.getBlockState(stool).is(MahjongContent.STOOL)) return "message.mchjong.missing_stool";
        int membership = session.seatOf(player.getUUID());
        if (membership >= 0 && membership != seat || membership < 0 && (session.occupied(seat) || !session.lobby())
            || stoolOccupied(stool)) return "message.mchjong.occupied";
        SeatEntity mount = mount(player, seat);
        if (mount == null) return "message.mchjong.debug_seat_unavailable";
        if (!session.join(player.getUUID(), player.getGameProfile().getName(), seat)) {
            player.stopRiding();
            mount.discard();
            return "message.mchjong.occupied";
        }
        setChanged();
        sentRevision = -1;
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
        return !session.occupied(seat) && level.getBlockState(stool).is(MahjongContent.STOOL) && !stoolOccupied(stool);
    }

    java.util.List<Integer> debugCompanionStools(ServerPlayer owner) throws CommandSyntaxException {
        RiichiSession session = serverRiichiSession();
        if (session == null || !session.lobby() || !WorldSettings.of(level.getServer()).policy().allowCompanionPlayers())
            throw TableCommands.error("message.mchjong.debug_companion_room");
        if (owner.serverLevel() != level || !owner.isAlive() || owner.isSpectator() || seatedViewer(owner) == null)
            throw TableCommands.error("message.mchjong.debug_companion_owner");
        return freeStools(session);
    }

    /** Moves a room member to the seat assigned by the authoritative game state. */
    public void autoSeat(ServerPlayer player, TableSeatPayload payload) {
        TableSession session = serverSession();
        if (session == null || !worldPosition.equals(payload.pos()) || !session.tableId().equals(payload.tableId())
            || player.serverLevel() != level || isRemoved() || level.getBlockEntity(worldPosition) != this
            || !player.isAlive() || player.isRemoved() || player.isSpectator()
            || player.distanceToSqr(worldPosition.getCenter()) > 36) return;
        int seat = session.seatOf(player.getUUID());
        if (seat < 0 || seat >= session.capacity()) return;
        BlockPos stool = TableGeometry.stool(worldPosition, seat);
        if (!level.getBlockState(stool).is(MahjongContent.STOOL)) return;
        if (player.getVehicle() instanceof SeatEntity current) {
            if (current.isRemoved() || current.getFirstPassenger() != player || !current.tablePos().equals(worldPosition)) return;
            if (current.seat() == seat) {
                if (session.join(player.getUUID(), player.getGameProfile().getName(), seat)) {
                    setChanged();
                    sentRevision = -1;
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
        if (!session.join(player.getUUID(), player.getGameProfile().getName(), seat)) {
            player.stopRiding();
            mount.discard();
            return;
        }
        setChanged();
        sentRevision = -1;
        sendView(player, false, false);
    }

    /** Existing companions retain membership; new ones need a nearby living owner. */
    public int companionSeat(net.minecraft.world.entity.TamableAnimal companion) {
        RiichiSession current = serverRiichiSession();
        if (current == null || !WorldSettings.of(level.getServer()).policy().allowCompanionPlayers()
            || companion.level() != level || !companion.isAlive() || companion.isRemoved()) return -1;
        if (current.entityBot(companion.getUUID())) return current.seatOf(companion.getUUID());
        if (!(companion.getOwner() instanceof ServerPlayer owner) || owner.serverLevel() != level
            || !owner.isAlive() || owner.isSpectator() || owner.distanceToSqr(worldPosition.getCenter()) > 64
            || !current.lobby()) return -1;
        for (int seat = 0; seat < current.capacity(); seat++) if (freeStool(current, seat)) return seat;
        return -1;
    }

    public UUID companionTableId(UUID companion) {
        RiichiSession current = serverRiichiSession();
        return current != null && current.entityBot(companion) ? current.tableId() : null;
    }

    public boolean sitCompanion(net.minecraft.world.entity.TamableAnimal companion) {
        RiichiSession game = serverRiichiSession();
        if (game == null) return false;
        int seat = companionSeat(companion);
        if (seat < 0 || companion.isPassenger()) return false;
        BlockPos stool = TableGeometry.stool(worldPosition, seat);
        if (companion.distanceToSqr(stool.getCenter()) > 4 || !level.getBlockState(stool).is(MahjongContent.STOOL)
            || stoolOccupied(stool)) return false;
        SeatEntity mount = mount(companion, seat);
        if (mount == null) return false;
        Component name = companion.getName();
        String displayName = name.getContents() instanceof TranslatableContents translated
            ? translated.getKey() : name.getString();
        if (!game.entityBot(companion.getUUID())
            && !game.joinEntityBot(companion.getOwnerUUID(), companion.getUUID(), displayName, seat)) {
            companion.stopRiding();
            mount.discard();
            return false;
        }
        setChanged();
        sentRevision = -1;
        return true;
    }

    public void leaveCompanion(UUID tableId, UUID companion) {
        RiichiSession current = serverRiichiSession();
        if (current != null && current.tableId().equals(tableId)) {
            current.leaveEntityBot(companion);
            setChanged();
            sentRevision = -1;
        }
    }

    private SeatEntity mount(net.minecraft.world.entity.LivingEntity player, int seat) {
        SeatEntity mount = new SeatEntity(MahjongContent.SEAT_ENTITY, level);
        mount.initialize(worldPosition, seat, player.getUUID());
        if (!level.addFreshEntity(mount)) return null;
        if (!player.startRiding(mount, true)) {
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
        if (current != null && current.serverLevel() == level && seatedViewer(current) != null) return;
        if (session != null) {
            int assigned = session.seatOf(player);
            boolean voluntary = current != null && current.isAlive() && !current.isSpectator()
                && assigned >= 0 && level.getBlockState(TableGeometry.stool(worldPosition, assigned)).is(MahjongContent.STOOL);
            session.unseat(player, voluntary);
            setChanged();
            sentRevision = -1;
        }
    }

    public void act(ServerPlayer player, RiichiActionPayload payload) {
        RiichiSession session = serverRiichiSession();
        if (session == null || !session.tableId().equals(payload.tableId()) || authorizedViewer(player) == null) return;
        boolean changed = session.game() != null
            && session.game().act(player.getUUID(), payload.decision(), payload.action());
        if (changed) {
            flushExperience();
            setChanged();
            flushReplays();
        }
        sendView(player, false, false);
    }

    private boolean authorizedPlayer(ServerPlayer player) {
        return player.serverLevel() == level && player.isAlive() && !player.isSpectator() && authorizedViewer(player) != null;
    }

    /** Applies an issued action of an MCR, Sichuan mahjong or Taiwanese mahjong match; Riichi mahjong has its own payload. */
    public void tableAction(ServerPlayer player, TableActionPayload payload) {
        TableSession session = serverSession();
        if (session == null || !authorizedPlayer(player)) return;
        UUID id = player.getUUID();
        boolean changed = switch (session) {
            case McrSession mcr -> mcr.act(id, payload.tableId(), payload.incarnation(), payload.decision(), payload.actionIndex());
            case SichuanSession sichuan -> sichuan.act(id, payload.tableId(), payload.incarnation(), payload.decision(), payload.actionIndex());
            case TaiwanSession taiwan -> taiwan.act(id, payload.tableId(), payload.incarnation(), payload.decision(), payload.actionIndex());
            case RiichiSession ignored -> false;
        };
        if (changed) {
            sentRevision = -1;
            setChanged();
        }
        sendView(player, false, false);
    }

    /** Confirms the next hand of an MCR, Sichuan mahjong or Taiwanese mahjong match. */
    public void confirmNextHand(ServerPlayer player, NextHandPayload payload) {
        TableSession session = serverSession();
        if (session == null || !authorizedPlayer(player)) return;
        UUID id = player.getUUID();
        boolean changed = switch (session) {
            case McrSession mcr -> mcr.confirmNextHand(id, payload.tableId(), payload.incarnation(), payload.decision());
            case SichuanSession sichuan -> sichuan.confirmNextHand(id, payload.tableId(), payload.incarnation(), payload.decision());
            case TaiwanSession taiwan -> taiwan.confirmNextHand(id, payload.tableId(), payload.incarnation(), payload.decision());
            case RiichiSession ignored -> false;
        };
        if (changed) {
            sentRevision = -1;
            setChanged();
        }
        sendView(player, false, false);
    }

    public void actRoom(ServerPlayer player, TableRoomActionPayload payload) {
        TableSession session = serverSession();
        if (session == null || player.serverLevel() != level || !player.isAlive() || player.isSpectator()
            || authorizedViewer(player) == null) return;
        var offered = session.roomView(player.getUUID()).actions();
        boolean leaving = payload.actionIndex() >= 0 && payload.actionIndex() < offered.size()
            && (offered.get(payload.actionIndex()).type() == top.skyeyefast.mchjong.engine.RoomAction.Type.LEAVE_ROOM
                || offered.get(payload.actionIndex()).type() == top.skyeyefast.mchjong.engine.RoomAction.Type.KICK);
        if (session.actRoom(player.getUUID(), payload.tableId(), payload.incarnation(), payload.decision(), payload.actionIndex())) {
            sentRevision = -1;
            setChanged();
            if (leaving) refreshParticipants(false);
        }
        sendView(player, false, false);
    }

    /** Server-side recipient projection for world interactions and focused integration checks. */
    public McrSession.View mcrView(ServerPlayer player) {
        McrSession session = serverSession() instanceof McrSession mcr ? mcr : null;
        return session == null || player.serverLevel() != level ? null : session.view(player.getUUID());
    }

    public TaiwanSession.View taiwanView(ServerPlayer player) {
        TaiwanSession session = serverSession() instanceof TaiwanSession taiwan ? taiwan : null;
        return session == null || player.serverLevel() != level || session.lobby() ? null : session.view(authorizedViewer(player));
    }

    public top.skyeyefast.mchjong.engine.TableRoomView roomView(ServerPlayer player) {
        TableSession session = serverSession();
        return session == null || player.serverLevel() != level ? null : projectedRoom(authorizedViewer(player));
    }

    public void configureVariant(ServerPlayer player, TableVariantPayload payload) {
        TableSession session = serverSession();
        if (session == null || !session.tableId().equals(payload.tableId())
            || authorizedViewer(player) == null
            || session.roomView(player.getUUID()).seating() != top.skyeyefast.mchjong.engine.RoomSeating.Stage.GATHERING
            || !host.selectVariant(player.getUUID(), payload.incarnation(), payload.decision(), payload.variant())) return;
        serverHost();
        sentRevision = -1;
        setChanged();
        sendView(player, false, true);
    }

    public void configureRules(ServerPlayer player, top.skyeyefast.mchjong.network.RiichiRulesPayload payload) {
        var current = participantSession(player);
        var selection = payload.selection().resolve(MahjongVariant.RIICHI, id -> top.skyeyefast.mchjong.config.YakuSets.find(id, MahjongVariant.RIICHI));
        var rules = selection == null ? null : payload.rules(selection);
        if (current != null && current.tableId().equals(payload.tableId())
            && rules != null && equipment.canSupplyReds(rules.sanma(), rules.redFives())
            && current.configureRules(player.getUUID(), payload.decision(), rules)) {
            serverRiichiSession(); // Recheck both physical boxes against the accepted rules before publishing readiness.
            setChanged();
            sentRevision = -1;
            refreshParticipants(false);
        }
        sendView(player, false, true);
    }

    public void configureVisibility(ServerPlayer player, top.skyeyefast.mchjong.network.RiichiVisibilityPayload payload) {
        var current = participantSession(player);
        if (current != null && current.tableId().equals(payload.tableId())
            && current.configureHandVisibility(player.getUUID(), payload.decision(), payload.visibility())) {
            setChanged();
            sentRevision = -1;
            refreshParticipants(false);
        }
        sendView(player, false, true);
    }

    public void configureSichuanRules(ServerPlayer player, top.skyeyefast.mchjong.network.SichuanRulesPayload payload) {
        var session = serverSession() instanceof SichuanSession sichuan ? sichuan : null;
        if (session == null || player.serverLevel() != level || !player.isAlive() || player.isSpectator()
            || authorizedViewer(player) == null) return;
        if (session.tableId().equals(payload.tableId()) && session.incarnation().equals(payload.incarnation())
            && session.configureRules(player.getUUID(), payload.decision(), payload.rules())) {
            setChanged();
            sentRevision = -1;
            refreshParticipants(false);
        }
        sendSichuanView(player, false, true);
    }

    public void configureTaiwanRules(ServerPlayer player, top.skyeyefast.mchjong.network.TaiwanRulesPayload payload) {
        var session = serverSession() instanceof TaiwanSession taiwan ? taiwan : null;
        if (session == null || player.serverLevel() != level || !player.isAlive() || player.isSpectator()
            || authorizedViewer(player) == null) return;
        var selection = payload.selection().resolve(MahjongVariant.TAIWAN, id -> top.skyeyefast.mchjong.config.YakuSets.find(id, MahjongVariant.TAIWAN));
        if (selection != null
            && session.tableId().equals(payload.tableId()) && session.incarnation().equals(payload.incarnation())
            && session.configureRules(player.getUUID(), payload.decision(), payload.rules(selection).restore())) {
            serverHost();
            setChanged();
            sentRevision = -1;
            refreshParticipants(false);
        }
        sendTaiwanView(player, false, true);
    }

    public void configureTaiwanClock(ServerPlayer player, top.skyeyefast.mchjong.network.TaiwanClockPayload payload) {
        var session = serverSession() instanceof TaiwanSession taiwan ? taiwan : null;
        if (session == null || player.serverLevel() != level || !player.isAlive() || player.isSpectator()
            || authorizedViewer(player) == null) return;
        if (session.tableId().equals(payload.tableId()) && session.incarnation().equals(payload.incarnation())
            && payload.decision() == session.decision() && session.configureClock(player.getUUID(), payload.control())) {
            serverHost();
            setChanged();
            sentRevision = -1;
            refreshParticipants(false);
        }
        sendTaiwanView(player, false, true);
    }

    public void reorderHand(ServerPlayer player, top.skyeyefast.mchjong.network.RiichiHandOrderPayload payload) {
        RiichiGame current = participantGame(player);
        if (current != null && current.tableId().equals(payload.tableId())
            && current.reorderHand(player.getUUID(), payload.decision(), payload.source(), payload.target(), payload.after())) {
            setChanged();
            sentRevision = -1;
        }
        sendView(player, false, false);
    }

    public void sessionControl(ServerPlayer player, TableSessionControlPayload payload) {
        TableSession session = player.serverLevel() == level && player.isAlive() && !player.isSpectator()
            && (payload.operation() == TableSessionControlPayload.Operation.RESOLVE_LEAVE
                || authorizedViewer(player) != null) ? serverSession() : null;
        if (session == null || !session.tableId().equals(payload.tableId())) {
            sendView(player, false, true);
            return;
        }
        boolean changed = switch (payload.operation()) {
            case CONVENIENCE_HINTS -> session.configureConvenienceHints(player.getUUID(), payload.token(), payload.enabled());
            case MANUAL_TIMEOUT -> session.configureManualTimeout(player.getUUID(), payload.token(), payload.enabled());
            case REQUEST_EXIT -> payload.token() == session.decision() && session.requestExit(player.getUUID());
            case ANSWER_EXIT -> session.answerExit(player.getUUID(), payload.token(), payload.enabled());
            case RESOLVE_LEAVE -> payload.token() == session.decision()
                && session.resolveLeave(player.getUUID(), payload.enabled());
        };
        if (changed) {
            refreshParticipants(payload.operation() == TableSessionControlPayload.Operation.REQUEST_EXIT);
            setChanged();
            sentRevision = -1;
            flushReplays();
        } else if (payload.operation() == TableSessionControlPayload.Operation.REQUEST_EXIT) {
            player.displayClientMessage(Component.translatable("message.mchjong.exit_unavailable"), false);
        }
        sendView(player, false, true);
    }

    public void matchAutomation(ServerPlayer player, top.skyeyefast.mchjong.network.MatchAutomationPayload payload) {
        TableSession session = serverSession();
        if (session == null || player.serverLevel() != level || !player.isAlive() || player.isSpectator()
            || authorizedViewer(player) == null) {
            sendView(player, false, true);
            return;
        }
        boolean changed = session.configureAutomation(player.getUUID(), payload.tableId(), payload.incarnation(),
            payload.decision(), payload.option(), payload.enabled());
        if (changed) {
            refreshParticipants(false);
            setChanged();
            sentRevision = -1;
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
            sentRevision = -1;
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

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        equipment.save(tag, registries);
        if (unreadableSave != null) tag.putByteArray("session", unreadableSave);
        else if (host != null) tag.putByteArray("session", host.save().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        equipment.load(tag, registries);
        if (tag.contains("boxes")) {
            host = null;
            unreadableSave = null;
            sentRevision = -1;
        }
        if (tag.contains("session")) {
            byte[] saved = tag.getByteArray("session");
            try {
                String encoded = java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(saved)).toString();
                host = TableHost.restore(encoded);
                unreadableSave = null;
            } catch (RuntimeException | java.nio.charset.CharacterCodingException error) {
                unreadableSave = saved;
                host = null;
                LOGGER.error("Cannot load mahjong table at {}. Original save retained.", worldPosition, error);
            }
        }
    }

    @Override protected void writeAppearance(CompoundTag tag) {
        super.writeAppearance(tag);
        equipment.writeAppearance(tag);
    }

}
