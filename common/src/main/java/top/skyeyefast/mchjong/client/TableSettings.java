package top.skyeyefast.mchjong.client;

import com.electronwill.nightconfig.core.Config;
import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.config.TomlFiles;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.world.SeatEntity;
import top.skyeyefast.mchjong.world.TableGeometry;

/** Local presentation preferences. Never sent to the server or stored in a table save. */
public final class TableSettings {
    public enum Information {
        SEAT_CARDS, ROUND_STATUS,
        RULES, ROUND, REMAINING, DEPOSITS, TURN, DORA, FOCUS,
        NAMES, WINDS, ROLES, POINTS, RANKS, STATUS, MELDS, RESULTS, EXPLANATION_MARKS;

        public String key() { return "settings.mchjong.info." + name().toLowerCase(Locale.ROOT); }
    }
    public enum DiscardMode { SINGLE_CLICK, DOUBLE_CLICK }
    public enum TileLabels { NAME, MPSZ }
    public enum GuideLines { ALWAYS, HOVER, OFF }
    public enum VoiceSource { SELECTED, OFF }
    /** Which way the immersive display panel's text reads: toward each seat, as on the table, or all toward the viewer. */
    public enum PanelText { SEATS, VIEWER }

    private static TableSettings current;
    private EnumSet<Information> hiddenInformation = EnumSet.noneOf(Information.class);
    public DiscardMode discardMode = DiscardMode.SINGLE_CLICK;
    public TileLabels tileLabels = TileLabels.NAME;
    public GuideLines guideLines = GuideLines.HOVER;
    public boolean actionTiles = true;
    public boolean highlightTiles = true;
    public boolean highlightMatching = true;
    public boolean autoSeat = true;
    public boolean animations = true;
    public boolean showRiver = true;
    public PanelText panelText = PanelText.SEATS;
    public VoiceSource voiceSource = VoiceSource.SELECTED;
    public ResourceLocation riichiStickPreset = RiichiStickPresets.DEFAULT;
    public ResourceLocation voicePreset = VoicePresets.DEFAULT;
    public double effectsVolume = 0.7;
    public double voiceVolume = 0.8;
    public boolean countdownSounds = true;
    public boolean recommendPatchouli = true;
    public static final double MIN_CAMERA_DISTANCE = 1.6;
    public static final double MAX_CAMERA_DISTANCE = 2.8;
    public static final double MIN_CAMERA_HEIGHT = 1.35;
    public static final double MAX_CAMERA_HEIGHT = 2.5;
    public static final double CAMERA_TARGET_Z = .20;
    public double cameraDistance = TableGeometry.STOOL_DISTANCE;
    public double cameraHeight = 2.10;
    private transient SeatedCameraState camera;

    public SeatedCameraState camera() {
        if (camera == null) camera = new SeatedCameraState(cameraDistance, cameraHeight);
        return camera;
    }

    public Vec3 cameraPosition(SeatEntity seat) {
        return TableGeometry.world(seat.tablePos(), SeatedCamera.state(seat).eye(seat.seat()));
    }

    public float cameraPitch() {
        return (float) Math.toDegrees(Math.atan2(cameraHeight - TableGeometry.FELT_Y,
            cameraDistance - CAMERA_TARGET_Z));
    }

    /** Fit the near playing-surface corners at the reset angle, independently of free looking. */
    public double cameraFov(double requested, double aspectRatio) {
        double pitch = Math.toRadians(cameraPitch());
        double tileTop = TableGeometry.FELT_Y + TileDimensions.LARGE.height();
        double nearestDepth = (cameraDistance - TableGeometry.FELT_HALF_WIDTH) * Math.cos(pitch)
            + (cameraHeight - tileTop) * Math.sin(pitch);
        // Leave 2.5% of the viewport on each side of the complete tile envelopes.
        double required = Math.toDegrees(2 * Math.atan(TableGeometry.FELT_HALF_WIDTH
            / (nearestDepth * aspectRatio * .95)));
        return Math.max(requested, required);
    }

    public static TableSettings get() {
        if (current == null) {
            try { current = load(configPath()); }
            catch (IOException | RuntimeException failure) {
                LoggerFactory.getLogger("mchjong").warn("Cannot read table settings; using defaults without replacing the file", failure);
                current = new TableSettings();
            }
        }
        return current;
    }

    public static Path configPath() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config/mchjong-client.toml");
    }

    public static TableSettings load(Path path) throws IOException {
        if (!java.nio.file.Files.exists(path)) return new TableSettings();
        var config = TomlFiles.read(path);
        var settings = new TableSettings();
        Object hidden = config.get("hiddenInformation");
        if (hidden != null) {
            if (hidden instanceof java.util.List<?> names) {
                for (Object name : names) {
                    Information info = enumOrNull(name, Information.class);
                    if (info != null) settings.hiddenInformation.add(info);
                    else warnInvalid("hiddenInformation", name);
                }
            } else {
                warnInvalid("hiddenInformation", hidden);
            }
        }
        settings.discardMode = enumOrDefault(config, "discardMode", settings.discardMode, DiscardMode.class);
        settings.tileLabels = enumOrDefault(config, "tileLabels", settings.tileLabels, TileLabels.class);
        settings.guideLines = enumOrDefault(config, "guideLines", settings.guideLines, GuideLines.class);
        settings.voiceSource = enumOrDefault(config, "voiceSource", settings.voiceSource, VoiceSource.class);
        settings.riichiStickPreset = resourceOrDefault(config, "riichiStickPreset", settings.riichiStickPreset);
        settings.voicePreset = resourceOrDefault(config, "voicePreset", settings.voicePreset);
        settings.actionTiles = boolOrDefault(config, "actionTiles", settings.actionTiles);
        settings.highlightTiles = boolOrDefault(config, "highlightTiles", settings.highlightTiles);
        settings.highlightMatching = boolOrDefault(config, "highlightMatching", settings.highlightMatching);
        settings.autoSeat = boolOrDefault(config, "autoSeat", settings.autoSeat);
        settings.animations = boolOrDefault(config, "animations", settings.animations);
        settings.showRiver = boolOrDefault(config, "showRiver", settings.showRiver);
        settings.panelText = enumOrDefault(config, "panelText", settings.panelText, PanelText.class);
        settings.countdownSounds = boolOrDefault(config, "countdownSounds", settings.countdownSounds);
        settings.recommendPatchouli = boolOrDefault(config, "recommendPatchouli", settings.recommendPatchouli);
        settings.effectsVolume = net.minecraft.util.Mth.clamp(numberOrDefault(config, "effectsVolume", settings.effectsVolume), 0, 1);
        settings.voiceVolume = net.minecraft.util.Mth.clamp(numberOrDefault(config, "voiceVolume", settings.voiceVolume), 0, 1);
        settings.cameraDistance = net.minecraft.util.Mth.clamp(numberOrDefault(config, "cameraDistance", settings.cameraDistance), MIN_CAMERA_DISTANCE, MAX_CAMERA_DISTANCE);
        settings.cameraHeight = net.minecraft.util.Mth.clamp(numberOrDefault(config, "cameraHeight", settings.cameraHeight), MIN_CAMERA_HEIGHT, MAX_CAMERA_HEIGHT);
        return settings;
    }

    public void save(Path path) throws IOException {
        Config config = Config.inMemory();
        config.set("hiddenInformation", hiddenInformation.stream().map(Enum::name).toList());
        config.set("discardMode", discardMode.name());
        config.set("tileLabels", tileLabels.name());
        config.set("guideLines", guideLines.name());
        config.set("voiceSource", voiceSource.name());
        config.set("riichiStickPreset", riichiStickPreset.toString());
        config.set("voicePreset", voicePreset.toString());
        config.set("actionTiles", actionTiles);
        config.set("highlightTiles", highlightTiles);
        config.set("highlightMatching", highlightMatching);
        config.set("autoSeat", autoSeat);
        config.set("animations", animations);
        config.set("showRiver", showRiver);
        config.set("panelText", panelText.name());
        config.set("countdownSounds", countdownSounds);
        config.set("recommendPatchouli", recommendPatchouli);
        config.set("effectsVolume", effectsVolume);
        config.set("voiceVolume", voiceVolume);
        config.set("cameraDistance", cameraDistance);
        config.set("cameraHeight", cameraHeight);
        TomlFiles.write(path, config);
    }

    private static <E extends Enum<E>> E enumOrNull(Object value, Class<E> type) {
        if (!(value instanceof String name)) return null;
        try { return Enum.valueOf(type, name); }
        catch (IllegalArgumentException invalid) { return null; }
    }
    private static <E extends Enum<E>> E enumOrDefault(Config config, String key, E fallback, Class<E> type) {
        Object value = config.get(key);
        if (value == null) return fallback;
        E parsed = enumOrNull(value, type);
        if (parsed == null) {
            warnInvalid(key, value);
            return fallback;
        }
        return parsed;
    }
    private static ResourceLocation resourceOrDefault(Config config, String key, ResourceLocation fallback) {
        Object value = config.get(key);
        if (value == null) return fallback;
        ResourceLocation parsed = value instanceof String text ? ResourceLocation.tryParse(text) : null;
        if (parsed == null) {
            warnInvalid(key, value);
            return fallback;
        }
        return parsed;
    }
    private static boolean boolOrDefault(Config config, String key, boolean fallback) {
        Object value = config.get(key);
        if (value == null) return fallback;
        if (value instanceof Boolean result) return result;
        warnInvalid(key, value);
        return fallback;
    }
    private static double numberOrDefault(Config config, String key, double fallback) {
        Object value = config.get(key);
        if (value == null) return fallback;
        if (value instanceof Number result && Double.isFinite(result.doubleValue())) return result.doubleValue();
        warnInvalid(key, value);
        return fallback;
    }
    private static void warnInvalid(String key, Object value) {
        LoggerFactory.getLogger("mchjong").warn("Invalid table setting {} ({}); using default", key, value);
    }

    public boolean show(Information information) {
        return information == Information.REMAINING && !showRiver || !hiddenInformation.contains(information);
    }
    boolean showRemainingWithoutHeader() { return !showRiver && !show(Information.ROUND_STATUS); }

    public void toggle(Information information) {
        if (!hiddenInformation.remove(information)) hiddenInformation.add(information);
    }
    /**
     * Whether to outline a face-up public tile because the viewer points at a hand tile of the same kind. A red five
     * matches the ordinary fives of its suit; flowers are unique and match nothing.
     */
    boolean matches(int tile, int hovered) {
        return highlightMatching && tile >= 0 && hovered >= 0 && !Tile.isFlower(tile) && !Tile.isFlower(hovered)
            && Tile.kind(tile) == Tile.kind(hovered);
    }

    public enum Category { INFORMATION, INTERACTION, VIEW, AUDIO }

    public void reset(Category category) {
        var defaults = new TableSettings();
        switch (category) {
            case INFORMATION -> hiddenInformation.clear();
            case INTERACTION -> {
                discardMode = defaults.discardMode; tileLabels = defaults.tileLabels; guideLines = defaults.guideLines;
                actionTiles = defaults.actionTiles; highlightTiles = defaults.highlightTiles;
                highlightMatching = defaults.highlightMatching;
                autoSeat = defaults.autoSeat; animations = defaults.animations;
            }
            case VIEW -> {
                showRiver = defaults.showRiver; panelText = defaults.panelText; cameraDistance = defaults.cameraDistance; cameraHeight = defaults.cameraHeight;
                camera().reset(cameraDistance, cameraHeight);
            }
            case AUDIO -> {
                voiceSource = defaults.voiceSource; effectsVolume = defaults.effectsVolume;
                voiceVolume = defaults.voiceVolume; countdownSounds = defaults.countdownSounds;
            }
        }
    }

    public void reset() {
        TableSettings defaults = new TableSettings();
        hiddenInformation.clear();
        discardMode = defaults.discardMode;
        tileLabels = defaults.tileLabels;
        guideLines = defaults.guideLines;
        actionTiles = defaults.actionTiles;
        highlightTiles = defaults.highlightTiles;
        highlightMatching = defaults.highlightMatching;
        autoSeat = defaults.autoSeat;
        animations = defaults.animations;
        showRiver = defaults.showRiver;
        panelText = defaults.panelText;
        voiceSource = defaults.voiceSource;
        riichiStickPreset = defaults.riichiStickPreset;
        voicePreset = defaults.voicePreset;
        effectsVolume = defaults.effectsVolume;
        voiceVolume = defaults.voiceVolume;
        countdownSounds = defaults.countdownSounds;
        cameraDistance = defaults.cameraDistance;
        cameraHeight = defaults.cameraHeight;
        camera().reset(cameraDistance, cameraHeight);
    }
}
