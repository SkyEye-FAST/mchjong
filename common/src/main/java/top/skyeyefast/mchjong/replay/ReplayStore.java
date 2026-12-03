package top.skyeyefast.mchjong.replay;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.ReplayCodec;

/** One canonical replay, plus small per-participant indexes. No live hand is persisted here. */
public final class ReplayStore {
    public static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final int PAGE_SIZE = 12;
    private static final Logger LOGGER = LoggerFactory.getLogger("mchjong");
    private final Path root;
    public ReplayStore(Path root) { this.root = root; }

    public static final class Oversized extends IOException {
        private Oversized() { super("Replay exceeds the archive size limit"); }
    }

    /** Archives snapshots sealed by the engine. The load path validates them before playback. */
    public void save(ReplayMatch match) throws IOException {
        if (match.handCount() == 0) throw new IllegalArgumentException("Only completed hands can be archived");
        if (match.participants().stream().filter(player -> !player.bot())
                .allMatch(player -> Files.exists(deleted(player.id(), match.id())))) {
            Files.deleteIfExists(root.resolve(match.id() + ".json"));
            return;
        }
        byte[] contents = ReplayCodec.encode(match).getBytes(StandardCharsets.UTF_8);
        if (contents.length > MAX_BYTES) throw new Oversized();
        atomicWrite(root.resolve(match.id() + ".json"), contents);
        byte[] header = ReplayCodec.encode(match.header()).getBytes(StandardCharsets.UTF_8);
        for (var player : match.participants()) if (!player.bot() && !Files.exists(deleted(player.id(), match.id())))
            atomicWrite(index(player.id()).resolve(match.id() + ".json"), header);
    }

    public ReplayMatch load(UUID player, UUID matchId) throws IOException {
        // The index is an early reject, not the authorization check.
        Path headerFile = index(player).resolve(matchId + ".json");
        if (Files.exists(deleted(player, matchId)) || !Files.isRegularFile(headerFile))
            throw new IOException("Replay is not available to this player");
        var header = read(headerFile, ReplayMatch.Header.class, 16 * 1024);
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
        ReplayMatch match = load(player, matchId);
        atomicWrite(deleted(player, matchId), new byte[0]);
        Files.deleteIfExists(index(player).resolve(matchId + ".json"));
        if (match.participants().stream().filter(participant -> !participant.bot())
                .allMatch(participant -> Files.exists(deleted(participant.id(), matchId))))
            Files.deleteIfExists(root.resolve(matchId + ".json"));
    }

    public ReplayMatch.Index list(UUID player, int page, String search, boolean oldestFirst) throws IOException {
        if (page < 0 || page > 100_000 || search == null || search.length() > 80)
            throw new IllegalArgumentException("Invalid replay query");
        String query = search.strip().toLowerCase(Locale.ROOT);
        Path directory = index(player);
        if (!Files.isDirectory(directory)) return new ReplayMatch.Index(page, search, oldestFirst, java.util.List.of(), false);
        var matches = new ArrayList<ReplayMatch.Header>();
        try (var paths = Files.list(directory)) {
            for (Path file : paths.filter(path -> path.getFileName().toString().endsWith(".json")).toList()) {
                ReplayMatch.Header header;
                try {
                    header = read(file, ReplayMatch.Header.class, 16 * 1024);
                } catch (IOException invalid) {
                    if (!MahjongVariant.UnknownName.caused(invalid))
                        LOGGER.warn("Skipping unreadable replay index file {}", file, invalid);
                    continue;
                }
                if (!Files.exists(deleted(player, header.id())) && (query.isEmpty()
                        || header.id().toString().contains(query)
                        || header.names().stream().anyMatch(name -> name.toLowerCase(Locale.ROOT).contains(query))))
                    matches.add(header);
            }
        }
        Comparator<ReplayMatch.Header> order = Comparator.comparingLong(ReplayMatch.Header::updatedAt);
        if (!oldestFirst) order = order.reversed();
        matches.sort(order.thenComparing(ReplayMatch.Header::id));
        long start = (long) page * PAGE_SIZE;
        var entries = matches.stream().skip(start).limit(PAGE_SIZE).toList();
        return new ReplayMatch.Index(page, search, oldestFirst, entries, start + PAGE_SIZE < matches.size());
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
