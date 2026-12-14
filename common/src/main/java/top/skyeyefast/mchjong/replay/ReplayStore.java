package top.skyeyefast.mchjong.replay;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

/** One canonical replay, plus small per-participant indexes. No live hand is persisted here. */
public final class ReplayStore {
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    // Headers include custom award descriptions. A full page must fit in one transfer.
    private static final int MAX_HEADER_BYTES = 512 * 1024;
    private static final int PAGE_SIZE = 12;
    private static final int MAX_PER_PLAYER = 200;
    private static final int CACHED_PLAYERS = 64;
    private static final Comparator<ReplayMatch.Header> REVISION = Comparator.comparingInt(ReplayMatch.Header::hands)
        .thenComparing(ReplayMatch.Header::complete).thenComparingLong(ReplayMatch.Header::updatedAt);
    private static final long DELETED_MARKER_MAX_AGE_MILLIS = TimeUnit.DAYS.toMillis(30);
    // Empty markers, including ones from older saves, may still belong to a suspended match.
    private static final byte[] FINISHED_MARKER = {1};
    private static final Logger LOGGER = LoggerFactory.getLogger("mchjong");

    private record CachedHeader(FileTime modified, long size, ReplayMatch.Header header) {
        boolean matches(BasicFileAttributes attrs) {
            return modified.equals(attrs.lastModifiedTime()) && size == attrs.size();
        }
    }

    private final Path root;
    // The persistence worker serializes saves. Remember recent writes to avoid decoding a growing
    // archive again on every hand. Participant indexes can lag behind the archive after a failed write.
    private final Map<UUID, CachedHeader> lastWrites = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<UUID, CachedHeader> eldest) {
            return size() > 64;
        }
    };
    private final Map<UUID, Map<String, CachedHeader>> headerCache = Collections.synchronizedMap(
        new LinkedHashMap<>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<UUID, Map<String, CachedHeader>> eldest) {
                return size() > CACHED_PLAYERS;
            }
        });

    public ReplayStore(Path root) { this.root = root; }

    public static final class Oversized extends IOException {
        private Oversized() { super("Replay exceeds the archive size limit"); }
    }

    /** Archives snapshots sealed by the engine. The load path validates them before playback. */
    public void save(ReplayMatch match) throws IOException {
        if (!VariantDefinitions.keepsRecords(match.variant()))
            throw new IllegalArgumentException("Variant does not keep replays: " + match.variant());
        if (match.handCount() == 0) throw new IllegalArgumentException("Only completed hands can be archived");
        String fileName = match.id() + ".json";
        Path archive = root.resolve(fileName);
        var readers = new ArrayList<UUID>();
        for (var player : match.participants()) {
            if (player.bot()) continue;
            Path marker = deleted(player.id(), match.id());
            if (!Files.exists(marker)) readers.add(player.id());
            else if (match.complete() && Files.size(marker) == 0) atomicWrite(marker, FINISHED_MARKER);
        }
        if (readers.isEmpty()) {
            // The table and the removal journal can submit the same final snapshot independently.
            // Leave deletion markers for the normal orphan cleanup after both writes have settled.
            Files.deleteIfExists(archive);
            return;
        }
        var headerValue = match.header();
        if (Files.isRegularFile(archive)) {
            var cached = lastWrites.get(match.id());
            var stored = cached != null && cached.matches(Files.readAttributes(archive, BasicFileAttributes.class))
                ? cached.header() : read(archive, ReplayMatch.class, MAX_BYTES).header();
            // Equal revisions must still repair missing participant indexes after a partial write.
            if (REVISION.compare(stored, headerValue) > 0) return;
        }
        byte[] contents = ReplayCodec.encode(match).getBytes(StandardCharsets.UTF_8);
        byte[] header = ReplayCodec.encode(headerValue).getBytes(StandardCharsets.UTF_8);
        if (contents.length > MAX_BYTES || header.length > MAX_HEADER_BYTES) throw new Oversized();
        atomicWrite(archive, contents);
        lastWrites.put(match.id(), new CachedHeader(Files.getLastModifiedTime(archive), contents.length, headerValue));
        for (UUID player : readers) {
            Path indexFile = index(player).resolve(fileName);
            atomicWrite(indexFile, header);
            updateCachedHeader(player, indexFile, fileName, headerValue);
        }
        for (UUID player : readers) enforceRetention(player);
    }

    public ReplayMatch load(UUID player, UUID matchId) throws IOException {
        // The index is an early reject, not the authorization check.
        Path headerFile = index(player).resolve(matchId + ".json");
        if (Files.exists(deleted(player, matchId)) || !Files.isRegularFile(headerFile))
            throw new IOException("Replay is not available to this player");
        var header = read(headerFile, ReplayMatch.Header.class, MAX_HEADER_BYTES);
        ReplayMatch match = read(root.resolve(matchId + ".json"), ReplayMatch.class, MAX_BYTES);
        if (!header.id().equals(matchId) || header.variant() != match.variant()
            || !match.id().equals(matchId) || !match.permits(player) || match.handCount() == 0)
            throw new IOException("Replay is not available to this player");
        try { ReplayCodec.validate(match); }
        catch (RuntimeException invalid) { throw new IOException("Invalid replay timeline", invalid); }
        return match;
    }

    /** Removal is private to a participant; a durable marker prevents later hands from restoring it. */
    public void delete(UUID player, UUID matchId) throws IOException {
        var match = load(player, matchId);
        atomicWrite(deleted(player, matchId), match.complete() ? FINISHED_MARKER : new byte[0]);
        Files.deleteIfExists(index(player).resolve(matchId + ".json"));
        invalidateCachedHeader(player, matchId + ".json");
        if (!isReferencedAnywhere(matchId + ".json")) {
            Files.deleteIfExists(root.resolve(matchId + ".json"));
        }
    }

    public ReplayMatch.Index list(UUID player, int page, String search, boolean oldestFirst) throws IOException {
        return list(player, page, search, oldestFirst, "", ReplayMatch.CompletionFilter.ALL);
    }

    public ReplayMatch.Index list(UUID player, int page, String search, boolean oldestFirst,
                                  String variant, ReplayMatch.CompletionFilter completion) throws IOException {
        if (page < 0 || page > 100_000 || search == null || search.length() > 80
            || variant == null || variant.length() > 64 || completion == null)
            throw new IllegalArgumentException("Invalid replay query");
        String query = search.strip().toLowerCase(Locale.ROOT);
        String variantFilter = variant.strip().toLowerCase(Locale.ROOT);
        Path directory = index(player);
        if (!Files.isDirectory(directory))
            return new ReplayMatch.Index(page, search, oldestFirst, List.of(), false, variantFilter, completion);
        var matches = new ArrayList<ReplayMatch.Header>();
        for (var header : readPlayerHeaders(player, directory)) {
            if (!VariantDefinitions.keepsRecords(header.variant())) continue;
            if (Files.exists(deleted(player, header.id()))) continue;
            if (!variantFilter.isEmpty() && !header.variant().key().equals(variantFilter)) continue;
            if (completion == ReplayMatch.CompletionFilter.FINISHED && !header.complete()) continue;
            if (completion == ReplayMatch.CompletionFilter.ONGOING && header.complete()) continue;
            if (query.isEmpty()
                || header.id().toString().contains(query)
                || header.names().stream().anyMatch(name -> name.toLowerCase(Locale.ROOT).contains(query)))
                matches.add(header);
        }
        Comparator<ReplayMatch.Header> order = Comparator.comparingLong(ReplayMatch.Header::updatedAt);
        if (!oldestFirst) order = order.reversed();
        matches.sort(order.thenComparing(ReplayMatch.Header::id));
        long start = (long) page * PAGE_SIZE;
        var entries = matches.stream().skip(start).limit(PAGE_SIZE).toList();
        return new ReplayMatch.Index(page, search, oldestFirst, entries, start + PAGE_SIZE < matches.size(), variantFilter, completion);
    }

    public void pruneOrphanedDeleted() {
        Path byPlayer = root.resolve("by-player");
        if (!Files.isDirectory(byPlayer)) return;
        long cutoff = System.currentTimeMillis() - DELETED_MARKER_MAX_AGE_MILLIS;
        try (var players = Files.newDirectoryStream(byPlayer, Files::isDirectory)) {
            for (Path directory : players) {
                try (var markers = Files.newDirectoryStream(directory, "*.deleted")) {
                    for (Path marker : markers) {
                        String name = marker.getFileName().toString();
                        String id = name.substring(0, name.length() - ".deleted".length());
                        if (Files.exists(root.resolve(id + ".json")) || Files.size(marker) == 0) continue;
                        if (Files.getLastModifiedTime(marker).toMillis() < cutoff) Files.deleteIfExists(marker);
                    }
                } catch (IOException | RuntimeException failure) {
                    LOGGER.warn("Cannot prune expired replay deletion markers in {}", directory, failure);
                }
            }
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Cannot prune expired replay deletion markers", failure);
        }
    }

    private List<ReplayMatch.Header> readPlayerHeaders(UUID player, Path directory) throws IOException {
        Map<String, CachedHeader> cache;
        synchronized (headerCache) {
            cache = headerCache.computeIfAbsent(player, ignored -> new HashMap<>());
        }
        var matches = new ArrayList<ReplayMatch.Header>();
        var present = new HashSet<String>();
        try (var files = Files.newDirectoryStream(directory, "*.json")) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                present.add(name);
                var attrs = Files.readAttributes(file, BasicFileAttributes.class);
                CachedHeader entry;
                synchronized (headerCache) {
                    entry = cache.get(name);
                }
                ReplayMatch.Header header;
                if (entry != null && entry.matches(attrs)) {
                    header = entry.header();
                } else {
                    try {
                        header = read(file, ReplayMatch.Header.class, MAX_HEADER_BYTES);
                    } catch (IOException invalid) {
                        if (!MahjongVariant.UnknownName.caused(invalid))
                            LOGGER.warn("Skipping unreadable replay index file {}", file, invalid);
                        header = null;
                    }
                    synchronized (headerCache) {
                        cache.put(name, new CachedHeader(attrs.lastModifiedTime(), attrs.size(), header));
                    }
                }
                if (header != null) matches.add(header);
            }
        }
        synchronized (headerCache) {
            cache.keySet().retainAll(present);
        }
        return matches;
    }

    private void updateCachedHeader(UUID player, Path file, String fileName, ReplayMatch.Header header) {
        try {
            var attrs = Files.readAttributes(file, BasicFileAttributes.class);
            synchronized (headerCache) {
                var cache = headerCache.get(player);
                if (cache != null) cache.put(fileName, new CachedHeader(attrs.lastModifiedTime(), attrs.size(), header));
            }
        } catch (IOException ignored) {
            invalidateCachedHeader(player, fileName);
        }
    }

    private void invalidateCachedHeader(UUID player, String fileName) {
        synchronized (headerCache) {
            var cache = headerCache.get(player);
            if (cache != null) cache.remove(fileName);
        }
    }

    private void enforceRetention(UUID player) throws IOException {
        Path directory = index(player);
        int count = 0;
        try (var files = Files.newDirectoryStream(directory, "*.json")) {
            for (var it = files.iterator(); it.hasNext(); it.next()) count++;
        }
        if (count <= MAX_PER_PLAYER) return;
        var headers = new ArrayList<>(readPlayerHeaders(player, directory));
        if (headers.size() <= MAX_PER_PLAYER) return;
        headers.sort(Comparator.comparingLong(ReplayMatch.Header::updatedAt).thenComparing(ReplayMatch.Header::id));
        int toRemove = headers.size() - MAX_PER_PLAYER;
        for (int i = 0; i < toRemove; i++) {
            var header = headers.get(i);
            UUID matchId = header.id();
            String fileName = matchId + ".json";
            Files.deleteIfExists(directory.resolve(fileName));
            invalidateCachedHeader(player, fileName);
            if (!isReferencedAnywhere(fileName)) {
                Files.deleteIfExists(root.resolve(fileName));
            }
        }
    }

    private boolean isReferencedAnywhere(String fileName) throws IOException {
        Path byPlayer = root.resolve("by-player");
        if (!Files.isDirectory(byPlayer)) return false;
        try (var players = Files.newDirectoryStream(byPlayer, Files::isDirectory)) {
            for (Path dir : players) if (Files.exists(dir.resolve(fileName))) return true;
        }
        return false;
    }

    private Path index(UUID player) { return root.resolve("by-player").resolve(player.toString()); }
    private Path deleted(UUID player, UUID match) { return index(player).resolve(match + ".deleted"); }

    private <T> T read(Path path, Class<T> type, int limit) throws IOException {
        if (Files.size(path) > limit) throw new IOException("Replay file exceeds its size limit");
        try {
            T value = ReplayCodec.decode(Files.readString(path, StandardCharsets.UTF_8), type);
            if (value == null) throw new IOException("Empty replay file");
            return value;
        } catch (RuntimeException failure) { throw new IOException("Invalid replay file", failure); }
    }

    public static void atomicWrite(Path destination, byte[] contents) throws IOException {
        Files.createDirectories(destination.getParent());
        Path temporary = Files.createTempFile(destination.getParent(), ".mchjong-", ".tmp");
        try {
            Files.write(temporary, contents);
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
    }
}
