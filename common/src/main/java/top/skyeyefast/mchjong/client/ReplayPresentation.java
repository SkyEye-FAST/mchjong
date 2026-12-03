package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.*;

/** Authorized replay records adapted to the same controls, table and receipts for every variant. */
@VariantApi
public record ReplayPresentation(List<Frame> frames, List<Decision> decisions, TableResultState result,
                          List<Integer> wall, List<List<Integer>> wallSlots, int deadStart,
                          List<Integer> doraSlots, List<Integer> uraSlots, List<Integer> wallDrawOrder) {
    public record Frame(TableBoardState board, Component caption, boolean settled, List<Integer> dora, int rawCursor, int replacements) {}
    /** A choice the {@code seat} made, shown at frame {@code cursor}. */
    public record Decision(int cursor, int seat) {}
    public static List<TableParticipant> participants(ReplayMatch match) {
        return match.participants().stream().map(p -> new TableParticipant(p.id(), p.name(), p.bot(), false, BotDifficulty.EASY, null, false)).toList();
    }
    static Component roundLabel(ReplayMatch match, int index) {
        return ClientVariantDefinitions.get(match.variant()).replayRoundLabel(match, index);
    }
    static ReplayPresentation of(ReplayMatch match, int index) {
        return ClientVariantDefinitions.get(match.variant()).replay(match, index);
    }
    public static Component caption(ReplayMatch match, int seat, String key) {
        return seat < 0 ? Component.translatable(key) : Component.translatable("replay.mchjong.player_action", RoomMembers.name(match.participants().get(seat).name()), Component.translatable(key));
    }
    private static List<List<Integer>> slots(int size, int players, int breakOffset) {
        var sides = new ArrayList<List<Integer>>();
        int stacks = size / (players * 2);
        for (int seat = 0; seat < players; seat++) {
            var entries = new ArrayList<Integer>();
            for (int layer = 0; layer < 2; layer++) for (int column = 0; column < stacks; column++) {
                int target = seat * stacks + column, found = -1;
                for (int slot = layer; slot < size; slot += 2) if (WallLayout.stack(slot, breakOffset, size) == target) { found = slot; break; }
                entries.add(found);
            }
            sides.add(List.copyOf(entries));
        }
        return List.copyOf(sides);
    }
    static ReplayPresentation riichi(ReplayMatch match, int index) {
        var h = match.payload(RiichiReplay.class).hands().get(index); var timeline = ReplayPlayback.timeline(match, index);
        var frames = timeline.frames().stream().map(f -> {
            var e = f.event(); String key = e == null ? "replay.mchjong.initial" : switch (e.kind()) {
                case DRAW -> "replay.mchjong.draw";
                case DISCARD -> e.riichi() ? "action.mchjong.riichi" : "action.mchjong.discard";
                case NUKI -> "action.mchjong.nuki";
                case MELD -> "action.mchjong." + e.meld().type().name().toLowerCase(Locale.ROOT);
                case RIICHI -> "replay.mchjong.deposit";
                case DORA -> "ui.mchjong.result_indicators";
            };
            return new Frame(TableBoardState.replay(match, h, f, 0), f.settled() ? Component.translatable("result.mchjong." + h.result())
                : caption(match, e == null ? -1 : e.seat(), key), f.settled(), f.dora(), f.rawCursor(), (int) h.events().stream().limit(f.rawCursor()).filter(event -> event.committed() && (event.kind() == ReplayHand.Kind.NUKI || event.kind() == ReplayHand.Kind.MELD && event.meld() != null && event.meld().quad())).count());
        }).toList();
        var decisions = new ArrayList<Decision>();
        for (int i = 0; i < h.decisions().size(); i++) {
            var d = h.decisions().get(i); int cursor = 0;
            for (int n = 0; n < frames.size() && frames.get(n).rawCursor() <= d.eventCursor(); n++) cursor = n;
            if (d.options().size() > 1 || d.options().get(d.selected()).type() != RiichiAction.Type.DISCARD && d.options().get(d.selected()).type() != RiichiAction.Type.PASS)
                decisions.add(new Decision(cursor, d.seat()));
        }
        return new ReplayPresentation(frames, List.copyOf(decisions), TableResultState.replay(match, h, 0), h.wall().tiles(),
            slots(h.wall().tiles().size(), match.participants().size(), h.wall().breakOffset()), h.wall().tiles().size() - 14, h.wall().dora(), h.wall().ura(),
            java.util.stream.IntStream.range(0,h.wall().tiles().size()).boxed().toList());
    }
    static int beforeAction(List<Integer> cursors, int action) {
        for (int i = 1; i < cursors.size(); i++) if (cursors.get(i) >= action) return i - 1;
        return cursors.size() - 1;
    }
}
