package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.RiichiGame;
import top.skyeyefast.mchjong.engine.RiichiAction;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.RiichiActionPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.SeatEntity;

/** Client-local effects and optional recorded voices. Never invokes a speech backend. */
public final class RiichiAudio {
    private static final Map<MahjongTableBlockEntity, RiichiView> VIEWS = new WeakHashMap<>();
    private static final Map<MahjongTableBlockEntity, UUID> LOBBIES = new WeakHashMap<>();
    private static final Map<MahjongTableBlockEntity, Settlement> RESULTS = new WeakHashMap<>();
    private static final ArrayList<Speech> SPEECH = new ArrayList<>();
    private record Speech(BlockPos table, long tick, String voice, ResourceLocation preset, boolean remote) {}
    private static ClientLevel level;
    private static long ticks;
    private static UUID clockTable;
    private static long clockDecision = -1;
    private static int lastSecond = -1;
    private static BlockPos seatedTable;

    private static final class Settlement {
        private final ResultReadout readout;
        private boolean finalVoicePlayed;
        private long acknowledged = -1;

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
        var current = Minecraft.getInstance().level;
        if (current == level) return;
        VIEWS.clear();
        LOBBIES.clear();
        SPEECH.clear();
        VoicePresets.stop();
        RESULTS.clear();
        seatedTable = null;
        clockTable = null;
        clockDecision = -1;
        lastSecond = -1;
        level = current;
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
                settlement = new Settlement(view, before == null || TableResults.available(before));
                RESULTS.put(table, settlement);
            }
        } else if (settlement != null) {
            finishResult(pos, settlement.readout);
            RESULTS.remove(table);
        }
        var player = Minecraft.getInstance().player;
        boolean hearVoices = player != null
            && (!(player.getVehicle() instanceof SeatEntity seat) || pos.equals(seat.tablePos()))
            && player.distanceToSqr(Vec3.atCenterOf(pos)) <= 256;
        for (var cue : fromLobby && before == null ? RiichiAudioEvents.opening(view) : RiichiAudioEvents.between(before, view)) {
            if (cue.sound() != null && (!cue.sound().equals("table_mechanical") || table.automatic()))
                TableAudio.effect(cue.sound(), cue.sound().equals("ui_accent") ? null : pos, cue.delay());
            if (hearVoices && cue.voice() != null)
                SPEECH.add(speech(pos, view, cue.seat(), cue.voice(), ticks + cue.delay()));
        }
    }

    public static void tick() {
        world();
        ticks++;
        var client = Minecraft.getInstance();
        BlockPos pos = client.player != null && client.player.getVehicle() instanceof SeatEntity seat ? seat.tablePos() : null;
        if (seatedTable != null && !seatedTable.equals(pos)) {
            var previous = settlementAt(seatedTable);
            if (previous != null) finishResult(seatedTable, previous.readout);
            else VoicePresets.stop(seatedTable);
        }
        if (pos != null) SPEECH.removeIf(speech -> !pos.equals(speech.table()));
        seatedTable = pos;
        VoicePresets.playing();
        if (TableSettings.get().voiceSource == TableSettings.VoiceSource.OFF || TableSettings.get().voiceVolume <= 0)
            VoicePresets.stop();
        boolean speaking = VoicePresets.playing();
        if (!speaking && !SPEECH.isEmpty() && SPEECH.getFirst().tick() <= ticks) {
            speak(SPEECH.removeFirst());
            speaking = VoicePresets.playing();
        }
        if (pos == null) {
            clockTable = null;
            return;
        }
        if (client.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table && RiichiClientDefinition.view(table) != null) {
            var view = RiichiClientDefinition.view(table);
            var settlement = RESULTS.get(table);
            if (settlement != null && settlement.readout.matches(view)) {
                var result = settlement.readout;
                boolean finalStage = view.phase() == RiichiView.Phase.MATCH_END
                    && view.settlementTicks() <= RiichiGame.SETTLEMENT_TICKS;
                if (finalStage && !settlement.finalVoicePlayed) {
                    finishResult(pos, result);
                    if (!VoicePresets.playing()) {
                        settlement.finalVoicePlayed = true;
                        TableAudio.effect("match_end", null, 0);
                        speak(pos, "match_end");
                    }
                } else if (!finalStage && SPEECH.isEmpty()) {
                    var event = result.tick(Util.getMillis(), speaking);
                    if (event != null) {
                        switch (event.stage()) {
                            case POINTS -> TableAudio.effect("score_reveal", null, 0);
                            case LIMIT -> TableAudio.effect("grade_reveal", null, 0);
                            default -> { }
                        }
                        if (event.voice() != null)
                            speak(speech(pos, view, view.wins().get(event.winner()).seat(), event.voice(), ticks));
                    }
                }
                if (!finalStage && result.complete() && settlement.acknowledged != view.decision() && client.getConnection() != null) {
                    for (int i = 0; i < view.actions().size(); i++) if (view.actions().get(i).type() == RiichiAction.Type.SETTLEMENT_DONE) {
                        client.getConnection().send(PayloadPackets.serverbound(
                            new RiichiActionPayload(table.getBlockPos(), view.tableId(), view.decision(), i)));
                        settlement.acknowledged = view.decision();
                        break;
                    }
                }
            }
            int own = view.viewerSeat();
            if (own < 0 || own >= view.clocks().size()) return;
            var clock = view.clocks().get(own).after(table.clientViewAgeMillis());
            int seconds = (clock.moveTicks() + clock.reserveTicks() + 19) / 20;
            if (!view.tableId().equals(clockTable) || view.decision() != clockDecision) {
                clockTable = view.tableId(); clockDecision = view.decision(); lastSecond = -1;
            }
            if (clock.active() && seconds > 0 && seconds <= 5 && seconds != lastSecond) {
                lastSecond = seconds;
                if (TableSettings.get().countdownSounds) TableAudio.effect("countdown", null, 0);
            }
        }
    }

    private static void speak(BlockPos table, String event) {
        speak(new Speech(table, ticks, event, TableSettings.get().voicePreset, false));
    }

    private static Speech speech(BlockPos table, RiichiView view, int seat, String event, long tick) {
        boolean remote = seat >= 0 && seat != view.viewerSeat();
        var preset = remote ? VoicePresets.forPlayer(view.seats().get(seat).name()) : TableSettings.get().voicePreset;
        return new Speech(table, tick, event, preset, remote);
    }

    private static void speak(Speech speech) {
        var settings = TableSettings.get();
        switch (settings.voiceSource) {
            case OFF -> { }
            case SELECTED -> {
                if (settings.voiceVolume > 0) VoicePresets.play(speech.voice(), (float) settings.voiceVolume, speech.preset(), speech.remote(), speech.table());
            }
        }
    }

    public static void settingsChanged() {
        SPEECH.clear();
        VoicePresets.stop();
    }

    private static Settlement settlementAt(BlockPos pos) {
        return level != null && level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table ? RESULTS.get(table) : null;
    }

    public static ResultReadout result(BlockPos pos, RiichiView view) {
        var settlement = settlementAt(pos);
        return settlement != null && settlement.readout.matches(view) ? settlement.readout : null;
    }

    private static void clearSpeech(BlockPos table) {
        SPEECH.removeIf(speech -> table.equals(speech.table()));
        VoicePresets.stop(table);
    }

    /** First skip reveals the receipt locally; only a subsequent skip advances the server. */
    public static boolean finishResult(BlockPos pos, RiichiView view) {
        var readout = result(pos, view);
        return readout != null && finishResult(pos, readout);
    }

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

    private static boolean finishResult(BlockPos table, ResultReadout result) {
        boolean pending = !result.complete();
        result.finish(Util.getMillis());
        clearSpeech(table);
        return pending;
    }

    public static void preview() {
        TableAudio.effect("ron", null, 0);
        speak(null, "ron");
    }

    public static void close() {
        VoicePresets.stop();
        VIEWS.clear(); LOBBIES.clear(); SPEECH.clear(); RESULTS.clear();
        seatedTable = null; level = null;
    }
}
