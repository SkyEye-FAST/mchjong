package top.skyeyefast.mchjong.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.skyeyefast.mchjong.item.TileFacePreset;
import net.minecraft.resources.ResourceLocation;

class PresetArchivesTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrapMinecraft() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @TempDir Path directory;
    private static final byte[] PNG = java.util.Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+lm5kAAAAASUVORK5CYII=");

    @Test void loadsSeveralZipsAndSeveralPresetsPerZip() throws Exception {
        write(directory.resolve("first.zip"), List.of("smoke:ink", "smoke:paper"), false);
        write(directory.resolve("second.zip"), List.of("other:blue"), false);
        var presets = PresetArchives.loadDirectory(directory, PresetArchives.Kind.FACE);
        assertEquals(3, presets.faces().size());
        assertEquals("Ink", presets.faces().get(new TileFacePreset(ResourceLocation.parse("smoke:ink"))).name());
        assertEquals(45, presets.faces().get(new TileFacePreset(ResourceLocation.parse("other:blue"))).tiles().size());
        assertEquals(3, PresetArchives.read(new ByteArrayInputStream(PresetArchives.bundle(presets, PresetArchives.Kind.FACE)),
            PresetArchives.Kind.FACE).faces().size());
    }

    @Test void rejectsIncompletePreset() throws Exception {
        write(directory.resolve("incomplete.zip"), List.of("smoke:ink"), true);
        assertThrows(IOException.class, () -> PresetArchives.loadDirectory(directory, PresetArchives.Kind.FACE));
    }

    @Test void bundleHashDependsOnPresetContent() throws Exception {
        Path file = directory.resolve("faces.zip");
        var kind = PresetArchives.Kind.FACE;
        write(file, List.of("smoke:ink", "smoke:paper"), false);
        byte[] original = PresetArchives.bundle(PresetArchives.loadDirectory(directory, kind), kind);
        try (var zip = new ZipInputStream(new ByteArrayInputStream(original))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;)
                assertEquals(LocalDateTime.of(2000, 1, 1, 0, 0), entry.getTimeLocal());
        }
        String hash = PresetArchives.sha256(original);
        assertEquals(64, hash.length());
        write(file, List.of("smoke:paper", "smoke:ink"), false);
        assertEquals(hash, PresetArchives.sha256(PresetArchives.bundle(PresetArchives.loadDirectory(directory, kind), kind)));
        write(file, List.of("smoke:wood", "smoke:ink"), false);
        assertNotEquals(hash, PresetArchives.sha256(PresetArchives.bundle(PresetArchives.loadDirectory(directory, kind), kind)));
    }

    @Test void backArchivesUseTheirOwnCategoryAndRejectMixedFiles() throws Exception {
        byte[] back = PNG.clone();
        java.nio.ByteBuffer.wrap(back, 16, 4).putInt(256);
        java.nio.ByteBuffer.wrap(back, 20, 4).putInt(384);
        Path path = directory.resolve("backs.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            put(zip, "smoke/ink/preset.toml", "name = \"Ink back\"\n".getBytes(StandardCharsets.UTF_8));
            put(zip, "smoke/ink/back.png", back);
        }
        var loaded = PresetArchives.loadDirectory(directory, PresetArchives.Kind.BACK);
        assertEquals(1, loaded.backs().size());
        assertEquals("Ink back", loaded.backs().get(ResourceLocation.parse("smoke:ink")).name());
        assertEquals(1, PresetArchives.read(new ByteArrayInputStream(PresetArchives.bundle(loaded, PresetArchives.Kind.BACK)),
            PresetArchives.Kind.BACK).backs().size());
        assertThrows(IOException.class, () -> PresetArchives.loadDirectory(directory, PresetArchives.Kind.FACE));
    }

    @Test void stickArchivesBoundTheModelToALongBar() throws Exception {
        byte[] image = PNG.clone();
        java.nio.ByteBuffer.wrap(image, 16, 4).putInt(384);
        java.nio.ByteBuffer.wrap(image, 20, 4).putInt(32);
        Path path = directory.resolve("sticks.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            put(zip, "smoke/wood/preset.toml", "name = \"Wood\"\nlength = 12\nwidth = 1\nheight = 0.5\n".getBytes(StandardCharsets.UTF_8));
            put(zip, "smoke/wood/stick.png", image);
            put(zip, "smoke/white/preset.toml", "name = \"White\"\nlength = 8\nwidth = 1.5\nheight = 1\n".getBytes(StandardCharsets.UTF_8));
            put(zip, "smoke/white/stick.png", image);
        }
        var presets = PresetArchives.loadDirectory(directory, PresetArchives.Kind.STICK);
        assertEquals(2, presets.sticks().size());
        assertEquals(12, presets.sticks().get(ResourceLocation.parse("smoke:wood")).length());
        assertEquals(2, PresetArchives.read(new ByteArrayInputStream(PresetArchives.bundle(presets, PresetArchives.Kind.STICK)),
            PresetArchives.Kind.STICK).sticks().size());
        assertThrows(IOException.class, () -> PresetArchives.loadDirectory(directory, PresetArchives.Kind.BACK));
        try (var zip = new ZipOutputStream(Files.newOutputStream(directory.resolve("invalid.zip")))) {
            put(zip, "smoke/short/preset.toml", "name = \"Short\"\nlength = 8\nwidth = 2\nheight = 0.5\n".getBytes(StandardCharsets.UTF_8));
            put(zip, "smoke/short/stick.png", image);
        }
        assertThrows(IOException.class, () -> PresetArchives.loadDirectory(directory, PresetArchives.Kind.STICK));
    }

    @Test void stickArchivesRejectReservedIdsAndKeepPost0120CustomOverrides() throws Exception {
        byte[] image = PNG.clone();
        java.nio.ByteBuffer.wrap(image, 16, 4).putInt(384);
        java.nio.ByteBuffer.wrap(image, 20, 4).putInt(32);
        var stick = new PresetArchives.Stick("Custom Ivory", image, 11.2f, .96f, .4f);
        for (var id : List.of(BuiltinPresets.DEFAULT, ResourceLocation.parse("mchjong:bamboo"))) {
            var presets = new PresetArchives.Collection(Map.of(), Map.of(), Map.of(id, stick), Map.of());
            byte[] archive = PresetArchives.bundle(presets, PresetArchives.Kind.STICK);
            assertThrows(IOException.class, () -> PresetArchives.read(new ByteArrayInputStream(archive), PresetArchives.Kind.STICK));
        }
        var overrideId = ResourceLocation.parse("mchjong:ivory");
        var custom = new PresetArchives.Collection(Map.of(), Map.of(), Map.of(overrideId, stick), Map.of());
        byte[] archive = PresetArchives.bundle(custom, PresetArchives.Kind.STICK);
        var restored = PresetArchives.read(new ByteArrayInputStream(archive), PresetArchives.Kind.STICK);
        assertEquals("Custom Ivory", restored.sticks().get(overrideId).name());
    }

    @Test void voiceRecordingsStopAtEightSeconds() throws Exception {
        VorbisClip.validate(ogg(64_000));
        assertThrows(IOException.class, () -> VorbisClip.validate(ogg(64_001)));
        try (var zip = new ZipOutputStream(Files.newOutputStream(directory.resolve("voices.zip")))) {
            put(zip, "smoke/first/preset.toml", "name = \"First\"\n".getBytes(StandardCharsets.UTF_8));
            put(zip, "smoke/first/voices/ron.ogg", ogg(8000));
            for (String event : top.skyeyefast.mchjong.engine.ScoreAnnouncements.SUBTITLES.keySet())
                put(zip, "smoke/first/voices/" + event + ".ogg", ogg(8000));
            put(zip, "smoke/second/preset.toml", "name = \"Second\"\n".getBytes(StandardCharsets.UTF_8));
            put(zip, "smoke/second/voices/riichi.ogg", ogg(8000));
        }
        var presets = PresetArchives.loadDirectory(directory, PresetArchives.Kind.VOICE);
        assertEquals(2, presets.voices().size());
        var restored = PresetArchives.read(new ByteArrayInputStream(PresetArchives.bundle(presets, PresetArchives.Kind.VOICE)),
            PresetArchives.Kind.VOICE);
        assertEquals(2, restored.voices().size());
        assertEquals(1 + top.skyeyefast.mchjong.engine.ScoreAnnouncements.SUBTITLES.size(),
            restored.voices().get(net.minecraft.resources.ResourceLocation.parse("smoke:first")).recordings().size());
        assertThrows(IOException.class, () -> PresetArchives.loadDirectory(directory, PresetArchives.Kind.STICK));
    }

    @Test void rejectsCombinedBundleExceedingEntryLimit() throws Exception {
        write(directory.resolve("first.zip"), java.util.stream.IntStream.range(0, 45).mapToObj(i -> "smoke:face_a_" + i).toList(), false);
        write(directory.resolve("second.zip"), java.util.stream.IntStream.range(0, 45).mapToObj(i -> "smoke:face_b_" + i).toList(), false);
        var presets = PresetArchives.loadDirectory(directory, PresetArchives.Kind.FACE);
        assertThrows(IOException.class, () -> PresetArchives.bundle(presets, PresetArchives.Kind.FACE));
    }

    private static byte[] ogg(long samples) {
        byte[] data = new byte[85];
        var numbers = java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        for (int offset : new int[]{0, 58}) {
            data[offset] = 'O'; data[offset + 1] = 'g'; data[offset + 2] = 'g'; data[offset + 3] = 'S';
            numbers.putInt(offset + 14, 123);
        }
        data[5] = 2; data[26] = 1; data[27] = 30;
        data[28] = 1;
        for (int i = 0; i < 6; i++) data[29 + i] = (byte) "vorbis".charAt(i);
        data[39] = 1;
        numbers.putInt(40, 8000);
        data[63] = 4;
        numbers.putLong(64, samples);
        numbers.putInt(76, 1);
        return data;
    }

    private static void write(Path target, List<String> ids, boolean omitLast) throws IOException {
        try (var zip = new ZipOutputStream(Files.newOutputStream(target))) {
            for (String raw : ids) {
                var id = new TileFacePreset(ResourceLocation.parse(raw));
                String manifest = id.id().getNamespace() + "/" + id.id().getPath() + "/preset.toml";
                put(zip, manifest, ("name = \"" + (raw.equals("smoke:ink") ? "Ink" : raw) + "\"\n")
                    .getBytes(StandardCharsets.UTF_8));
                for (int i = 0; i < PresetArchives.TILE_KEYS.size() - (omitLast ? 1 : 0); i++)
                    put(zip, PresetArchives.tilePath(id, PresetArchives.TILE_KEYS.get(i)), PNG);
            }
        }
    }

    private static void put(ZipOutputStream zip, String path, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(path)); zip.write(bytes); zip.closeEntry();
    }
}
