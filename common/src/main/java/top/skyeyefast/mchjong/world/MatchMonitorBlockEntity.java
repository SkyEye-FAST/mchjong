package top.skyeyefast.mchjong.world;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import top.skyeyefast.mchjong.engine.TableSignals;

/** Reads public state from the table above or a linked table within 32 blocks and drives redstone outputs. */
public final class MatchMonitorBlockEntity extends BlockEntity {
    public static final double LINK_RANGE = 32.0;
    public static final int PULSE_TICKS = 20;

    public enum Signal {
        MATCH_IN_PROGRESS("match_in_progress", true),
        TURN("turn", false),
        DEALER("dealer", false),
        WIN("win", false),
        DRAWN_HAND("drawn_hand", true),
        MATCH_END("match_end", true);

        private final String key;
        private final boolean ignoresSeat;

        Signal(String key, boolean ignoresSeat) {
            this.key = key;
            this.ignoresSeat = ignoresSeat;
        }

        public String key() { return key; }
        public boolean ignoresSeat() { return ignoresSeat; }

        public static Signal byKey(String key) {
            for (Signal candidate : values()) if (candidate.key.equals(key)) return candidate;
            return MATCH_IN_PROGRESS;
        }
    }

    public enum SeatChoice {
        ALL("all", -1),
        SOUTH("south", 0),
        EAST("east", 1),
        NORTH("north", 2),
        WEST("west", 3);

        private final String key;
        private final int seat;

        SeatChoice(String key, int seat) {
            this.key = key;
            this.seat = seat;
        }

        public String key() { return key; }
        public int seat() { return seat; }

        public static SeatChoice byKey(String key) {
            for (SeatChoice candidate : values()) if (candidate.key.equals(key)) return candidate;
            return ALL;
        }
    }

    public enum ComparatorMode {
        WALL("wall"),
        SEATED("seated");

        private final String key;

        ComparatorMode(String key) { this.key = key; }
        public String key() { return key; }

        public static ComparatorMode byKey(String key) {
            for (ComparatorMode candidate : values()) if (candidate.key.equals(key)) return candidate;
            return WALL;
        }
    }

    public enum Status {
        BELOW("below"),
        LINKED("linked"),
        MISSING("missing"),
        UNLINKED("unlinked");

        private final String key;

        Status(String key) { this.key = key; }
        public String key() { return key; }
    }

    private BlockPos linkedPos;
    private Signal signal = Signal.MATCH_IN_PROGRESS;
    private SeatChoice seat = SeatChoice.ALL;
    private ComparatorMode comparatorMode = ComparatorMode.WALL;
    private Status status = Status.UNLINKED;
    private TableSignals previousSignals;
    private BlockPos lastTargetPos;
    private int pulseTicks;
    private int comparatorOutput;

    public MatchMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(MahjongContent.MONITOR_ENTITY, pos, state);
    }

    public BlockPos linkedPos() { return linkedPos; }
    public Signal signal() { return signal; }
    public SeatChoice seat() { return seat; }
    public ComparatorMode comparatorMode() { return comparatorMode; }
    public Status status() { return status; }
    public int comparatorOutput() { return comparatorOutput; }

    public void setLinkedPos(BlockPos pos) {
        linkedPos = pos == null ? null : pos.immutable();
        previousSignals = null;
        lastTargetPos = null;
        pulseTicks = 0;
        refreshStatus();
        setChanged();
    }

    public void setSignal(Signal next) {
        Objects.requireNonNull(next);
        if (signal == next) return;
        signal = next;
        pulseTicks = 0;
        setChanged();
    }

    public void setSeat(SeatChoice next) {
        Objects.requireNonNull(next);
        if (seat == next) return;
        seat = next;
        pulseTicks = 0;
        setChanged();
    }

    public void setComparatorMode(ComparatorMode next) {
        Objects.requireNonNull(next);
        if (comparatorMode == next) return;
        comparatorMode = next;
        setChanged();
    }

    void refreshStatus() {
        if (level == null || level.isClientSide()) return;
        status = resolveTarget(level, worldPosition, linkedPos).status();
    }

    /** Current reading from the table above or linked table, or {@code null} when unlinked or missing. */
    public MahjongTableBlockEntity.MonitorReading reading() {
        if (level == null || level.isClientSide()) return null;
        return resolveReading(level, worldPosition, linkedPos).reading();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MatchMonitorBlockEntity monitor) {
        monitor.tickServer(level, pos, state);
    }

    private void tickServer(Level level, BlockPos pos, BlockState state) {
        Resolved resolved = resolveReading(level, pos, linkedPos);
        Target target = resolved.target();
        MahjongTableBlockEntity.MonitorReading reading = resolved.reading();
        status = target.status();
        if (reading == null) {
            previousSignals = null;
            lastTargetPos = null;
            pulseTicks = 0;
            applyOutputs(level, pos, state, false, 0);
            return;
        }
        if (!Objects.equals(lastTargetPos, target.pos())) {
            previousSignals = null;
            pulseTicks = 0;
            lastTargetPos = target.pos();
        }
        TableSignals current = reading.signals();
        if (previousSignals == null) {
            previousSignals = current;
            pulseTicks = 0;
        } else {
            boolean triggered = switch (signal) {
                case WIN -> {
                    int newWinners = current.winners() & ~previousSignals.winners();
                    yield seat == SeatChoice.ALL ? newWinners != 0 : (newWinners & (1 << seat.seat())) != 0;
                }
                case DRAWN_HAND -> !previousSignals.handEnded() && current.handEnded() && current.winners() == 0;
                case MATCH_END -> previousSignals.playing() && !current.playing()
                    || !previousSignals.finished() && current.finished();
                default -> false;
            };
            if (triggered) pulseTicks = PULSE_TICKS;
            else if (pulseTicks > 0) pulseTicks--;
            previousSignals = current;
        }
        boolean nextPowered = switch (signal) {
            case MATCH_IN_PROGRESS -> current.playing();
            case TURN -> seat == SeatChoice.ALL ? current.turn() >= 0 : current.turn() == seat.seat();
            case DEALER -> current.playing()
                && (seat == SeatChoice.ALL ? current.dealer() >= 0 : current.dealer() == seat.seat());
            case WIN, DRAWN_HAND, MATCH_END -> pulseTicks > 0;
        };
        int start = reading.startingWall();
        int nextComparator = switch (comparatorMode) {
            case WALL -> current.remaining() <= 0 || start <= 0 ? 0
                : Math.clamp((15 * current.remaining() + start - 1) / start, 1, 15);
            case SEATED -> Math.clamp(current.seated(), 0, 4);
        };
        applyOutputs(level, pos, state, nextPowered, nextComparator);
    }

    private void applyOutputs(Level level, BlockPos pos, BlockState state, boolean powered, int comparator) {
        if (state.getValue(MatchMonitorBlock.POWERED) != powered) {
            level.setBlock(pos, state.setValue(MatchMonitorBlock.POWERED, powered), 3);
        }
        if (comparatorOutput != comparator) {
            comparatorOutput = comparator;
            setChanged();
            level.updateNeighbourForOutputSignal(pos, state.getBlock());
        }
    }

    private record Target(MahjongTableBlockEntity table, BlockPos pos, Status status) {}

    private record Resolved(Target target, MahjongTableBlockEntity.MonitorReading reading) {}

    private static Resolved resolveReading(Level level, BlockPos pos, BlockPos linkedPos) {
        Target target = resolveTarget(level, pos, linkedPos);
        MahjongTableBlockEntity.MonitorReading reading = target.table() == null ? null : target.table().monitorReading();
        if (target.table() != null && reading == null) {
            target = new Target(null, null, Status.MISSING);
        }
        return new Resolved(target, reading);
    }

    private static Target resolveTarget(Level level, BlockPos pos, BlockPos linkedPos) {
        BlockPos above = pos.above();
        if (level.isLoaded(above) && level.getBlockState(above).getBlock() instanceof MahjongTableBlock
            && level.getBlockEntity(above) instanceof MahjongTableBlockEntity table) {
            return new Target(table, above, Status.BELOW);
        }
        if (linkedPos == null) return new Target(null, null, Status.UNLINKED);
        if (pos.getCenter().distanceToSqr(linkedPos.getCenter()) <= LINK_RANGE * LINK_RANGE
            && level.isLoaded(linkedPos) && level.getBlockState(linkedPos).getBlock() instanceof MahjongTableBlock
            && level.getBlockEntity(linkedPos) instanceof MahjongTableBlockEntity table) {
            return new Target(table, linkedPos, Status.LINKED);
        }
        return new Target(null, null, Status.MISSING);
    }

    @Override protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (linkedPos != null) output.store("linked_table", BlockPos.CODEC, linkedPos);
        output.putString("signal", signal.key());
        output.putString("seat", seat.key());
        output.putString("comparator", comparatorMode.key());
    }

    @Override protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        linkedPos = input.read("linked_table", BlockPos.CODEC).orElse(null);
        signal = Signal.byKey(input.getStringOr("signal", Signal.MATCH_IN_PROGRESS.key()));
        seat = SeatChoice.byKey(input.getStringOr("seat", SeatChoice.ALL.key()));
        comparatorMode = ComparatorMode.byKey(input.getStringOr("comparator", ComparatorMode.WALL.key()));
        previousSignals = null;
        lastTargetPos = null;
        pulseTicks = 0;
        comparatorOutput = 0;
    }
}
