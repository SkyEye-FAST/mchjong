package top.skyeyefast.mchjong.config;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PresetDirectoryTest {
    @TempDir Path root;

    @Test void additionsReplacementsAndRemovalWaitForStableZipMetadataAndRetryUntilApplied() throws Exception {
        var monitor = new PresetDirectory(root);
        assertTrue(monitor.changed());
        monitor.markApplied();
        assertFalse(monitor.changed());
        Path voices = Files.createDirectories(root.resolve("voices"));
        Path archive = voices.resolve("test.zip");
        Files.writeString(archive, "partial");
        assertFalse(monitor.changed());
        Files.writeString(archive, "completed archive");
        assertFalse(monitor.changed());
        assertTrue(monitor.changed());
        assertTrue(monitor.changed(), "Transient load failures retry until markApplied()");
        assertTrue(monitor.markFailed(), "The first failure is logged");
        assertTrue(monitor.changed());
        assertFalse(monitor.markFailed(), "A retry of the same archives is not logged again");
        assertFalse(monitor.changed(), "Later retries wait longer");
        assertTrue(monitor.changed());
        monitor.markApplied();
        assertFalse(monitor.changed());
        Files.writeString(voices.resolve("ignored.tmp"), "temporary");
        assertFalse(monitor.changed());
        Files.delete(archive);
        assertFalse(monitor.changed());
        assertTrue(monitor.changed());
        monitor.markApplied();
        assertFalse(monitor.changed());
    }
}
