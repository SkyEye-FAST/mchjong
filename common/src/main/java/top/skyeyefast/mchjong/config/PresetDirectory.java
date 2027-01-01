package top.skyeyefast.mchjong.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Polls ZIP metadata; two identical observations let archive writers finish before loading. */
public final class PresetDirectory {
    private record Stamp(long size, FileTime modified, Object key) {}
    private final Path root;
    private final List<PresetArchives.Kind> kinds;
    private Map<Path, Stamp> observed, candidate, applied, failed;
    private int retryDelay, retryWait;

    public PresetDirectory(Path root) throws IOException {
        this(root, List.of(PresetArchives.Kind.values()));
    }

    public PresetDirectory(Path root, PresetArchives.Kind kind) throws IOException {
        this(root, List.of(kind));
    }

    private PresetDirectory(Path root, List<PresetArchives.Kind> kinds) throws IOException {
        this.root = root;
        this.kinds = List.copyOf(kinds);
        observed = candidate = snapshot();
    }

    public boolean changed() throws IOException {
        var current = snapshot();
        boolean ready = current.equals(observed) && !current.equals(applied);
        observed = current;
        if (!ready || current.equals(failed) && --retryWait > 0) return false;
        candidate = current;
        return true;
    }

    /** Records the most recently observed ready snapshot as loaded. */
    public void markApplied() {
        applied = candidate;
        failed = null;
    }

    /**
     * Retries the most recently observed ready snapshot at growing intervals, up to one minute of polls. Returns
     * whether this is its first failure, so that a damaged archive is logged once.
     */
    public boolean markFailed() {
        boolean first = !candidate.equals(failed);
        failed = candidate;
        retryDelay = retryWait = first ? 1 : Math.min(2 * retryDelay, 60);
        return first;
    }

    private Map<Path, Stamp> snapshot() throws IOException {
        var result = new HashMap<Path, Stamp>();
        for (var kind : kinds) {
            Path directory = root.resolve(kind.directory());
            if (!Files.exists(directory)) continue;
            try (var files = Files.list(directory)) {
                for (Path file : files.filter(path -> path.getFileName().toString().endsWith(".zip")).toList()) {
                    var attributes = Files.readAttributes(file, BasicFileAttributes.class);
                    if (attributes.isRegularFile()) result.put(file,
                        new Stamp(attributes.size(), attributes.lastModifiedTime(), attributes.fileKey()));
                }
            }
        }
        return Map.copyOf(result);
    }
}
