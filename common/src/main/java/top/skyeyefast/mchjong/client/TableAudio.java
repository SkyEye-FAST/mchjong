package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.world.MahjongSounds;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;
import top.skyeyefast.mchjong.world.SeatEntity;

/** Shared positional tile effects, turn-clock countdown ticks, and queued voice playback. */
public final class TableAudio {
    record Speech(BlockPos table, long tick, String voice, Identifier preset, boolean remote) {}

    private static final ArrayList<Speech> SPEECH = new ArrayList<>();
    private static ClientLevel level;
    private static long ticks;
    private static UUID clockTable;
    private static long clockDecision = -1;
    private static int lastSecond = -1;
    private static BlockPos seatedTable;

    private TableAudio() {}

    public static void effect(String name, BlockPos pos, int delay) {
        var random = RandomSource.create();
        effect(name, pos, delay, pitchFor(name, random), random);
    }

    static void effect(String name, BlockPos pos, int delay, float pitch) {
        effect(name, pos, delay, pitch, RandomSource.create());
    }

    private static void effect(String name, BlockPos pos, int delay, float pitch, RandomSource random) {
        float volume = (float) TableSettings.get().effectsVolume;
        if (volume <= 0) return;
        var event = MahjongSounds.effect(name);
        var sound = pos == null ? SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(event), pitch, volume)
            : new SimpleSoundInstance(event, SoundSource.BLOCKS, volume, pitch, random,
                pos.getX() + .5, pos.getY() + .94, pos.getZ() + .5);
        Minecraft.getInstance().getSoundManager().playDelayed(sound, delay);
    }

    private static float pitchFor(String name, RandomSource random) {
        return switch (name) {
            case "tile_draw", "tile_discard", "tile_call", "tile_kong", "riichi_stick", "dice" ->
                0.95f + random.nextFloat() * 0.10f;
            case "table_mechanical" -> 0.98f + random.nextFloat() * 0.04f;
            default -> 1.0f;
        };
    }

    static void opening(BlockPos pos, boolean automatic) {
        if (automatic) effect("table_mechanical", pos, 0);
        effect("dice", pos, 4);
        effect("tile_call", pos, 10);
    }

    static boolean canHearVoices(BlockPos pos) {
        var player = Minecraft.getInstance().player;
        return player != null
            && (!(player.getVehicle() instanceof SeatEntity seat) || pos.equals(seat.tablePos()))
            && player.distanceToSqr(Vec3.atCenterOf(pos)) <= 256;
    }

    static boolean syncWorld() {
        var current = Minecraft.getInstance().level;
        if (current == level) return false;
        SPEECH.clear();
        VoicePresets.stop();
        seatedTable = null;
        clockTable = null;
        clockDecision = -1;
        lastSecond = -1;
        level = current;
        return true;
    }

    static long ticks() { return ticks; }

    static boolean hasQueuedSpeech() { return !SPEECH.isEmpty(); }

    static void enqueue(Speech speech) { SPEECH.add(speech); }

    static void enqueueVoice(BlockPos table, int viewerSeat, int seat, String name, String voice, int delay) {
        boolean remote = seat >= 0 && seat != viewerSeat;
        var preset = remote && name != null ? VoicePresets.forPlayer(name) : TableSettings.get().voicePreset;
        SPEECH.add(new Speech(table, ticks + delay, voice, preset, remote));
    }

    static void speak(BlockPos table, String event) {
        speak(new Speech(table, ticks, event, TableSettings.get().voicePreset, false));
    }

    static void speak(Speech speech) {
        var settings = TableSettings.get();
        switch (settings.voiceSource) {
            case OFF -> { }
            case SELECTED -> {
                if (settings.voiceVolume > 0) VoicePresets.play(speech.voice(), (float) settings.voiceVolume, speech.preset(), speech.remote(), speech.table());
            }
        }
    }

    static void clearSpeech(BlockPos table) {
        SPEECH.removeIf(speech -> table.equals(speech.table()));
        VoicePresets.stop(table);
    }

    static void clearCountdown() { clockTable = null; }

    static void tickCountdown(UUID tableId, long decision, TimeControl.Clock clock) {
        int seconds = (clock.moveTicks() + clock.reserveTicks() + 19) / 20;
        if (!tableId.equals(clockTable) || decision != clockDecision) {
            clockTable = tableId;
            clockDecision = decision;
            lastSecond = -1;
        }
        if (clock.active() && seconds > 0 && seconds <= 5 && seconds != lastSecond) {
            lastSecond = seconds;
            if (TableSettings.get().countdownSounds) effect("countdown", null, 0, 0.94f + (5 - seconds) * 0.05f);
        }
    }

    static void tickQueue(java.util.function.Consumer<BlockPos> onLeaveTable) {
        syncWorld();
        ticks++;
        var client = Minecraft.getInstance();
        BlockPos pos = client.player != null && client.player.getVehicle() instanceof SeatEntity seat ? seat.tablePos() : null;
        if (seatedTable != null && !seatedTable.equals(pos)) onLeaveTable.accept(seatedTable);
        if (pos != null) SPEECH.removeIf(speech -> !pos.equals(speech.table()));
        seatedTable = pos;
        VoicePresets.playing();
        if (TableSettings.get().voiceSource == TableSettings.VoiceSource.OFF || TableSettings.get().voiceVolume <= 0)
            VoicePresets.stop();
        boolean speaking = VoicePresets.playing();
        if (!speaking && !SPEECH.isEmpty() && SPEECH.getFirst().tick() <= ticks) {
            speak(SPEECH.removeFirst());
        }
        if (pos == null || client.level == null) {
            clearCountdown();
            return;
        }
        if (client.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table
            && table.clientState() != null
            && table.clientState().snapshot() instanceof ChineseClientDefinition.Snapshot snap
            && snap.controls() != null && !snap.controls().ended() && !snap.controls().paused()) {
            var controls = snap.controls();
            tickCountdown(controls.tableId(), controls.decision(), controls.clock().after(table.clientViewAgeMillis()));
        }
    }

    static void settingsChanged() {
        SPEECH.clear();
        VoicePresets.stop();
    }

    static void close() {
        VoicePresets.stop();
        SPEECH.clear();
        seatedTable = null;
        clockTable = null;
        clockDecision = -1;
        lastSecond = -1;
        level = null;
    }

    @VariantApi
    public static void tiles(List<String> effects, int oldRiver, int river, int oldDraw, int draw,
                              int oldHand, int hand, List<Meld> oldMelds, List<Meld> melds) {
        if (river > oldRiver) effects.add("tile_discard");
        if (draw != Tile.ABSENT && (oldDraw == Tile.ABSENT || hand > oldHand)) effects.add("tile_draw");
        for (int i = 0; i < melds.size(); i++) {
            var meld = melds.get(i);
            // Revealing concealed identities at settlement is not another physical call.
            if (i < oldMelds.size() && meld.type() == oldMelds.get(i).type()) continue;
            effects.add(switch (meld.type()) {
                case SEQUENCE, TRIPLET -> "tile_call";
                case OPEN_QUAD, CONCEALED_QUAD, ADDED_QUAD -> "tile_kong";
            });
        }
    }
}
