package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.ExternalBot;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiRoomSettings;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TimeControl;

/** The last accepted room and its variant's client projection. */
public final class ClientTableState {
    public interface Snapshot {
        TimeControl timeControl();
        default List<ExternalBot> externalBots() { return List.of(); }
        default ViewRevision viewRevision() { return null; }
    }

    public record ViewRevision(MahjongVariant variant, UUID tableId, long revision) {
        boolean olderThan(ViewRevision previous) {
            return previous != null && variant == previous.variant && tableId.equals(previous.tableId)
                && revision < previous.revision;
        }
    }

    private final TableRoomView room;
    private final Snapshot snapshot;
    private final ViewRevision lastViewRevision;
    private final long receivedNanos = System.nanoTime();

    private ClientTableState(TableRoomView room, Snapshot snapshot, ViewRevision lastViewRevision) {
        this.room = room;
        this.snapshot = Objects.requireNonNull(snapshot);
        this.lastViewRevision = lastViewRevision;
    }

    /** Returns null when either revision would roll back the matching room or view. */
    public static ClientTableState update(ClientTableState previous, TableRoomView room, Snapshot snapshot) {
        var view = snapshot.viewRevision();
        var lastView = previous == null ? null : previous.lastViewRevision;
        if (previous != null && (olderRoom(room, previous.room) || view != null && view.olderThan(lastView))) return null;
        // A lobby clears its own view revision. A different variant does not replace that view's revision.
        if (view == null && lastView != null && lastView.variant() != room.variant()) view = lastView;
        return new ClientTableState(room, snapshot, view);
    }

    private static boolean olderRoom(TableRoomView room, TableRoomView previous) {
        return room.tableId().equals(previous.tableId()) && room.incarnation().equals(previous.incarnation())
            && room.revision() < previous.revision();
    }

    public MahjongVariant variant() { return room.variant(); }
    public TableRoomView room() { return room; }
    public Snapshot snapshot() { return snapshot; }
    public RiichiRoomSettings riichiSettings() {
        return snapshot instanceof RiichiClientDefinition.Snapshot riichi ? riichi.settings() : null;
    }
    public <T extends Snapshot> T snapshot(Class<T> type) { return type.isInstance(snapshot) ? type.cast(snapshot) : null; }
    public long ageMillis() { return Math.max(0, System.nanoTime() - receivedNanos) / 1_000_000L; }
}
