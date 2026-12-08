package top.skyeyefast.mchjong.client;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.SeatEntity;

/** Client-local effects and optional recorded voices. Never invokes a speech backend. */
public final class RiichiAudio {
    private static final Map<MahjongTableBlockEntity, RiichiView> VIEWS = new WeakHashMap<>();
    private static final Map<MahjongTableBlockEntity, UUID> LOBBIES = new WeakHashMap<>();
    private static final Map<MahjongTableBlockEntity, Settlement> RESULTS = new WeakHashMap<>();

    private static final class Settlement {
        private final ResultReadout readout;
        private boolean finalVoicePlayed;

        private Settlement(RiichiView view, boolean alreadyShowing) {
            long now = Util.getMillis();
            readout = new ResultReadout(view, now);
            finalVoicePlayed = alreadyShowing;
            // Joining/reopening an already completed hand must not replay its announcements.
            if (alreadyShowing) readout.finish(now);
        }
    }

    private RiichiAudio() {}

    private static void world() {
        if (!TableAudio.syncWorld()) return;
        VIEWS.clear();
        LOBBIES.clear();
        RESULTS.clear();
    }

    public static void accept(MahjongTableBlockEntity table, RiichiView view) {
        world();
        BlockPos pos = table.getBlockPos();
        if (view == null) {
            VIEWS.remove(table);
            var room = table.clientRoom();
            if (room != null && room.lobby()) LOBBIES.put(table, room.tableId());
            clearSpeech(pos);
            RESULTS.remove(table);
            return;
        }
        RiichiView before = VIEWS.put(table, view);
        boolean fromLobby = view.tableId().equals(LOBBIES.remove(table));
        if (before != null && (!before.tableId().equals(view.tableId()) || before.viewerSeat() != view.viewerSeat())) {
            clearSpeech(pos);
            RESULTS.remove(table);
        }
        var settlement = RESULTS.get(table);
        if (view.viewerSeat() >= 0 && TableResults.available(view)) {
            if (settlement == null || !settlement.readout.matches(view)) {
                clearSpeech(pos);
                settlement = new Settlement(view, view.settlement() != null && view.settlement().standings());
                RESULTS.put(table, settlement);
            }
        } else if (settlement != null) {
            finishResult(pos, settlement.readout);
            RESULTS.remove(table);
        }
        boolean hearVoices = TableAudio.canHearVoices(pos);
        for (var cue : fromLobby && before == null ? RiichiAudioEvents.opening(view) : RiichiAudioEvents.between(before, view)) {
            if (cue.sound() != null && (!cue.sound().equals("table_mechanical") || table.automatic()))
                TableAudio.effect(cue.sound(), cue.sound().equals("ui_accent") ? null : pos, cue.delay());
            if (hearVoices && cue.voice() != null)
                TableAudio.enqueue(speech(pos, view, cue.seat(), cue.voice(), TableAudio.ticks() + cue.delay()));
        }
    }

    public static void tick() {
        world();
        TableAudio.tickQueue(left -> {
            var previous = settlementAt(left);
            if (previous != null) finishResult(left, previous.readout);
            else TableAudio.clearSpeech(left);
        });
        var client = Minecraft.getInstance();
        BlockPos pos = client.player != null && client.player.getVehicle() instanceof SeatEntity seat ? seat.tablePos() : null;
        if (pos == null || client.level == null) return;
        boolean speaking = VoicePresets.playing();
        if (client.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table && RiichiClientDefinition.view(table) != null) {
            var view = RiichiClientDefinition.view(table);
            var settlement = RESULTS.get(table);
            if (settlement != null && settlement.readout.matches(view)) {
                var result = settlement.readout;
                boolean finalStage = view.settlement() != null && view.settlement().standings();
                if (finalStage && !settlement.finalVoicePlayed) {
                    finishResult(pos, result);
                    if (!VoicePresets.playing()) {
                        settlement.finalVoicePlayed = true;
                        TableAudio.effect("match_end", null, 0);
                        TableAudio.speak(pos, "match_end");
                    }
                } else if (!finalStage && !TableAudio.hasQueuedSpeech()) {
                    var event = result.tick(Util.getMillis(), speaking);
                    if (event != null) {
                        switch (event.stage()) {
                            case POINTS -> TableAudio.effect("score_reveal", null, 0);
                            case LIMIT -> TableAudio.effect("grade_reveal", null, 0);
                            default -> { }
                        }
                        if (event.voice() != null)
                            TableAudio.speak(speech(pos, view, view.wins().get(event.winner()).seat(), event.voice(), TableAudio.ticks()));
                    }
                }
            }
            int own = view.viewerSeat();
            if (own < 0 || own >= view.clocks().size()) return;
            TableAudio.tickCountdown(view.tableId(), view.decision(), view.clocks().get(own).after(table.clientViewAgeMillis()));
        }
    }

    private static TableAudio.Speech speech(BlockPos table, RiichiView view, int seat, String event, long tick) {
        boolean remote = seat >= 0 && seat != view.viewerSeat();
        var preset = remote ? VoicePresets.forPlayer(view.seats().get(seat).name()) : TableSettings.get().voicePreset;
        return new TableAudio.Speech(table, tick, event, preset, remote);
    }

    public static void settingsChanged() { TableAudio.settingsChanged(); }

    private static Settlement settlementAt(BlockPos pos) {
        var current = Minecraft.getInstance().level;
        return current != null && current.getBlockEntity(pos) instanceof MahjongTableBlockEntity table ? RESULTS.get(table) : null;
    }

    public static ResultReadout result(BlockPos pos, RiichiView view) {
        var settlement = settlementAt(pos);
        return settlement != null && settlement.readout.matches(view) ? settlement.readout : null;
    }

    private static void clearSpeech(BlockPos table) { TableAudio.clearSpeech(table); }

    static void finishResult(ResultReadout readout) {
        if (readout == null) return;
        for (var entry : RESULTS.entrySet()) {
            if (entry.getValue().readout == readout) {
                finishResult(entry.getKey().getBlockPos(), readout);
                return;
            }
        }
        readout.finish(Util.getMillis());
    }

    private static void finishResult(BlockPos table, ResultReadout result) {
        result.finish(Util.getMillis());
        clearSpeech(table);
    }

    public static void preview() {
        TableAudio.effect("ron", null, 0);
        TableAudio.speak(null, "ron");
    }

    public static void close() {
        TableAudio.close();
        VIEWS.clear(); LOBBIES.clear(); RESULTS.clear();
    }
}
