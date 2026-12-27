package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiDiscard;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Recipient-safe, interruptible presentation. Sampling never advances the game or sends a packet. */
public final class RiichiAnimation implements TableDeal {
    private static final Map<MahjongTableBlockEntity, RiichiAnimation> TABLES = new WeakHashMap<>();
    public record Frame(RiichiTableScene.Piece piece, float pitch) {}
    public record Cue(int seat, String key, long started) {}
    private record Key(RiichiTableScene.Area area, int seat, int identity) {}
    private record Motion(Frame from, Frame to, long start, long duration, double arc, long staged) {
        Frame at(long now) {
            if (now >= start + duration) return to;
            if (now <= start) {
                if (staged < 0) return moved(to, from.piece().position(), from.piece().yaw(), from.pitch(), from.piece().tile(), from.piece().back());
                return moved(to, from.piece().position().add(0, WallLift.offset(staged, now), 0), from.piece().yaw(),
                    from.pitch(), Tile.HIDDEN, true);
            }
            double fraction = net.minecraft.util.Mth.clamp((now - start) / (double) duration, 0, 1);
            double progress = ImmersiveMotion.smooth(fraction);
            Vec3 position = from.piece().position().lerp(to.piece().position(), progress).add(0, Math.sin(Math.PI * fraction) * arc, 0);
            float yaw = from.piece().yaw() + (float) (angle(to.piece().yaw() - from.piece().yaw()) * progress);
            float pitch = from.pitch() + (float) ((to.pitch() - from.pitch()) * progress);
            boolean sourceFace = fraction < 0.45 && from.piece().tile() < 0;
            return moved(to, position, yaw, pitch, sourceFace ? Tile.HIDDEN : to.piece().tile(),
                sourceFace || (fraction < 0.5 ? from.piece().back() : to.piece().back()));
        }
    }

    private RiichiView view;
    private java.util.UUID lobbyTable;
    private int lobbyViewer = -1;
    private Map<Key, Motion> motions = Map.of();
    /** Loose tiles on their way into the bag; they are gone from the scene when they arrive. */
    private List<Motion> bagged = List.of();
    private long bagFilling;
    private List<Frame> settled = List.of();
    private long ending;
    private long openingUntil;
    private long liftUntil;
    private final long[] riichiStarted = new long[4];
    private List<Cue> cues = List.of();
    private static final int BAG_STAGGER = 3;
    private static final int BAG_FLIGHT = 320;
    private static final int BAG_DURATION = 136 * BAG_STAGGER + BAG_FLIGHT;

    private net.minecraft.core.BlockPos table;
    private boolean console;
    private boolean builtConsole;

    public static RiichiAnimation of(MahjongTableBlockEntity table) {
        var animation = TABLES.computeIfAbsent(table, ignored -> new RiichiAnimation());
        animation.table = table.getBlockPos();
        animation.console = table.hasElectronicScorer();
        return animation;
    }

    static int dealTicks(MahjongTableBlockEntity table) {
        var room = table == null ? null : table.clientRoom();
        return room == null ? TableSession.DEAL_TICKS : room.dealTicks();
    }

    public List<Frame> settled() { return facingCamera(settled); }

    private List<Frame> facingCamera(List<Frame> frames) {
        float lean = view == null ? 0 : SeatedLean.degrees(table);
        if (lean <= 0) return frames;
        int viewer = view.viewerSeat();
        return frames.stream().map(frame -> {
            var piece = frame.piece();
            if (piece.seat() != viewer || piece.area() != RiichiTableScene.Area.HAND || piece.flat() || frame.pitch() != 0) return frame;
            var position = SeatedLean.position(piece.position(), piece.yaw(), lean, RiichiTableScene.DIMENSIONS.height());
            return new Frame(new RiichiTableScene.Piece(piece.tile(), piece.seat(), piece.area(), piece.index(), position,
                piece.yaw(), piece.flat(), piece.back()), -lean);
        }).toList();
    }
    public boolean dealing(long now) { return now < openingUntil; }
    boolean lifting(long now) { return now < liftUntil; }

    @Override public double dealProgress(int seat, int index, long now) {
        if (!dealing(now) && (!moving(now) || !view.rules().holeWall())) return 1;
        for (var target : settled) {
            var piece = target.piece();
            if (piece.area() != RiichiTableScene.Area.HAND || piece.seat() != seat || piece.index() != index) continue;
            var motion = motions.get(key(piece));
            if (motion == null || motion.duration() == 0) return 1;
            // After the deal, only actual draws fly from the hole. Sorting moves stay on the rail.
            if (!dealing(now) && motion.from().piece().area() != RiichiTableScene.Area.WALL) return 1;
            return net.minecraft.util.Mth.clamp((now - motion.start()) / (double) motion.duration(), 0, 1);
        }
        return 1;
    }
    public boolean moving(long now) { return now < ending; }
    public List<Cue> cues(long now) { return cues.stream().filter(cue -> now - cue.started() < 1100).toList(); }
    public double riichiProgress(int seat, long now) { return ImmersiveMotion.smooth((now - riichiStarted[seat]) / 450.0); }

    private static Frame frame(RiichiTableScene.Piece piece) {
        // Face-down tiles are physically flipped; repainting the face leaves the colored shell underneath.
        return new Frame(piece, piece.flat() ? piece.back() ? 90 : -90 : 0);
    }
    private static Frame moved(Frame target, Vec3 position, float yaw, float pitch, int tile, boolean back) {
        var piece = target.piece();
        return new Frame(new RiichiTableScene.Piece(tile, piece.seat(), piece.area(), piece.index(), position, yaw, piece.flat(), back), pitch);
    }
    private static double angle(double degrees) { return degrees - Math.floor((degrees + 180) / 360) * 360; }
    private static Key key(RiichiTableScene.Piece piece) {
        if (piece.area() == RiichiTableScene.Area.WALL || piece.area() == RiichiTableScene.Area.LOOSE)
            return new Key(RiichiTableScene.Area.WALL, -1, piece.index());
        if (piece.tile() >= 0) return new Key(null, -1, piece.tile());
        return new Key(piece.area(), piece.seat(), piece.index());
    }

    public List<Frame> sample(long now) { return facingCamera(table(now)); }

    // Motions start from the table pose; the camera-facing lean is applied only on output.
    private List<Frame> table(long now) {
        if (now >= ending) return settled;
        var frames = new ArrayList<>(settled.stream().map(target -> motions.get(key(target.piece())).at(now)).toList());
        for (var motion : bagged) if (now < motion.start() + motion.duration()) frames.add(motion.at(now));
        return frames;
    }

    double bagHeight(long now) {
        double height = RiichiTableScene.bagHeight(view);
        double filled = net.minecraft.util.Mth.clamp((now - bagFilling) / (double) BAG_DURATION, 0, 1);
        return RiichiTableScene.BAG_EMPTY_HEIGHT + (height - RiichiTableScene.BAG_EMPTY_HEIGHT) * filled;
    }

    public void accept(RiichiView next, int dealTicks, long now) {
        if (next == null) {
            view = null;
            settled = List.of();
            motions = Map.of();
            bagged = List.of();
            cues = List.of();
            ending = openingUntil = liftUntil = now;
            return;
        }
        boolean openingFromLobby = next.tableId().equals(lobbyTable) && next.viewerSeat() == lobbyViewer
            && next.handNumber() == 1 && next.phase() == RiichiView.Phase.TURN
            && next.seats().stream().allMatch(seat -> seat.river().isEmpty());
        lobbyTable = null;
        if (view != null && view.tableId().equals(next.tableId()) && next.revision() < view.revision()) return;
        boolean sameViewer = view != null && view.tableId().equals(next.tableId())
            && view.viewerSeat() == next.viewerSeat() && view.rules().equals(next.rules())
            && view.playerHandVisibility() == next.playerHandVisibility()
            && view.openHands() == next.openHands()
            && (view.playerHandVisibility() != top.skyeyefast.mchjong.engine.PlayerHandVisibility.RIICHI || view.viewerSeat() < 0
                || view.seats().get(view.viewerSeat()).riichi() == next.seats().get(next.viewerSeat()).riichi());
        if (sameViewer && next.revision() <= view.revision() && console == builtConsole) return;
        List<Frame> before = table(now);
        List<Frame> targets = RiichiTableScene.build(next, console).stream().map(RiichiAnimation::frame).toList();
        builtConsole = console;
        boolean newHand = sameViewer && next.handNumber() != view.handNumber()
            && next.phase() == RiichiView.Phase.TURN && next.seats().stream().allMatch(seat -> seat.river().isEmpty());
        if (!sameViewer && !openingFromLobby || sameViewer && next.handNumber() != view.handNumber() && !newHand) {
            // Rejoining or changing viewing permission must not replay or expose the old private hand.
            settled = targets;
            motions = Map.of();
            bagged = List.of();
            ending = openingUntil = liftUntil = now;
            cues = List.of();
            java.util.Arrays.fill(riichiStarted, now - 1000);
        } else if (newHand || openingFromLobby) {
            deal(next, targets, dealTicks, now);
        } else {
            transition(next, before, targets, now);
            announce(next, now);
        }
        view = next;
    }

    public void acceptLobby(java.util.UUID tableId, int viewerSeat, long now) {
        accept(null, 0, now);
        lobbyTable = tableId;
        lobbyViewer = viewerSeat;
    }

    private void deal(RiichiView next, List<Frame> targets, int dealTicks, long now) {
        var schedule = WallLift.dealSchedule(dealTicks);
        var updates = new HashMap<Key, Motion>();
        int players = next.rules().players();
        boolean hole = next.rules().holeWall();
        for (Frame target : targets) {
            var piece = target.piece();
            Motion motion;
            if (piece.area() == RiichiTableScene.Area.HAND) {
                int offset = Math.floorMod(piece.seat() - next.dealer(), players);
                int index = piece.index();
                Frame source;
                long staged;
                if (hole) {
                    source = frame(RiichiTableScene.holePiece(next, piece.seat(), -1));
                    staged = -1;
                } else {
                    int slot = index < 12 ? index / 4 * players * 4 + offset * 4 + index % 4
                        : index == 12 ? 12 * players + offset : 13 * players;
                    source = frame(RiichiTableScene.wallPiece(next, slot, true));
                    staged = now;
                }
                motion = new Motion(source, target, WallLift.dealFlightStart(schedule, now, 3, players, offset, index),
                    WallLift.FLIGHT_DURATION, 0.16, staged);
            } else if (hole) {
                Frame source = frame(RiichiTableScene.holePiece(next, piece.seat(), piece.index()));
                long duration = Math.min(WallLift.FLIGHT_DURATION, schedule.durationMillis());
                long start = now + Math.max(0, schedule.durationMillis() - duration);
                motion = new Motion(source, target, start, duration, 0.12, -1);
            } else {
                Frame source = moved(target, piece.position().add(0, -WallLift.DEPTH, 0), piece.yaw(), target.pitch(), piece.tile(), piece.back());
                motion = new Motion(source, target, now + WallLift.delay(piece.index()), WallLift.DURATION, 0, -1);
            }
            updates.put(key(piece), motion);
        }
        settled = targets;
        motions = updates;
        bagged = List.of();
        ending = openingUntil = now + schedule.durationMillis();
        liftUntil = hole ? now : WallLift.finish(now);
        cues = List.of();
        java.util.Arrays.fill(riichiStarted, now - 1000);
    }

    private void transition(RiichiView next, List<Frame> before, List<Frame> targets, long now) {
        boolean bag = RiichiTableScene.bagTable(next);
        boolean filling = bag && view.phase() == RiichiView.Phase.SHUFFLE && next.phase() != RiichiView.Phase.SHUFFLE;
        var toBag = new ArrayList<>(bagged.stream().filter(motion -> now < motion.start() + motion.duration()).toList());
        if (filling) bagFilling = now;
        Map<Key, Frame> sources = new HashMap<>();
        Map<Vec3, Frame> wallSlots = new HashMap<>();
        // The key must describe the authoritative tile, not the hidden face mid-flip.
        for (int i = 0; i < settled.size(); i++) {
            if (filling) {
                // The faces of the loose tiles do not tell which of them is drawn first.
                Frame loose = before.get(i);
                var piece = loose.piece();
                toBag.add(new Motion(loose, moved(loose, new Vec3(0, top.skyeyefast.mchjong.world.TableGeometry.FELT_Y + .04, 0),
                    piece.yaw(), loose.pitch(), piece.tile(), piece.back()), now + piece.index() * 53 % 136 * BAG_STAGGER, BAG_FLIGHT, .22, -1));
                continue;
            }
            sources.put(key(settled.get(i).piece()), before.get(i));
            if (view.wallBreak() != next.wallBreak() && settled.get(i).piece().area() == RiichiTableScene.Area.WALL)
                wallSlots.put(settled.get(i).piece().position(), before.get(i));
        }
        // A hole-wall kan or North moves its tiles and draws the replacement in one view; the replacement comes from the hole,
        // leaving the hidden hand sources to the tiles that went to the meld.
        boolean[] replacementDraw = new boolean[next.seats().size()];
        if (next.rules().holeWall() && next.phase() == RiichiView.Phase.TURN) {
            for (int seat = 0; seat < next.seats().size(); seat++) {
                var oldSeat = view.seats().get(seat);
                var nextSeat = next.seats().get(seat);
                if (nextSeat.drawn() == Tile.ABSENT) continue;
                boolean gained = nextSeat.norths().size() > oldSeat.norths().size();
                for (int i = 0; i < nextSeat.melds().size() && !gained; i++) {
                    var type = nextSeat.melds().get(i).type();
                    gained = (type == Meld.Type.OPEN_QUAD || type == Meld.Type.CONCEALED_QUAD || type == Meld.Type.ADDED_QUAD)
                        && (i >= oldSeat.melds().size() || type != oldSeat.melds().get(i).type());
                }
                replacementDraw[seat] = gained;
            }
        }
        java.util.function.Predicate<RiichiTableScene.Piece> replacement = piece -> piece.area() == RiichiTableScene.Area.HAND
            && replacementDraw[piece.seat()] && piece.index() == next.seats().get(piece.seat()).hand().size() - 1;
        Set<Key> targetKeys = new HashSet<>();
        // An opaque replacement shares its key with the vacated hand slot, which stays free for the meld.
        targets.forEach(target -> { if (!replacement.test(target.piece())) targetKeys.add(key(target.piece())); });
        List<Frame> drawn = new ArrayList<>();
        List<Frame> concealed = new ArrayList<>();
        for (var entry : sources.entrySet()) if (!targetKeys.contains(entry.getKey())) {
            Frame source = entry.getValue();
            if (source.piece().area() == RiichiTableScene.Area.WALL) drawn.add(source);
            else if (source.piece().area() == RiichiTableScene.Area.HAND && source.piece().tile() < 0) concealed.add(source);
        }
        drawn.sort(java.util.Comparator.comparingInt(source -> source.piece().index()));
        var updates = new HashMap<Key, Motion>();
        long finish = now;
        int handled = 0;
        for (Frame target : targets) {
            Key key = key(target.piece());
            Motion prior = motions.get(key);
            if (prior != null && !replacement.test(target.piece()) && prior.to().equals(target) && prior.start() + prior.duration() > now) {
                updates.put(key, prior);
                finish = Math.max(finish, prior.start() + prior.duration());
                continue;
            }
            var piece = target.piece();
            Frame source = replacement.test(piece) ? frame(RiichiTableScene.holePiece(next, piece.seat(), piece.index())) : sources.get(key);
            if (target.piece().area() == RiichiTableScene.Area.WALL && !wallSlots.isEmpty()) {
                Frame physical = wallSlots.get(target.piece().position());
                if (physical != null) source = moved(target, physical.piece().position(), physical.piece().yaw(), physical.pitch(),
                    target.piece().tile(), target.piece().back());
            }
            RiichiDiscard discard = null;
            if (target.piece().area() == RiichiTableScene.Area.RIVER) {
                int seat = target.piece().seat(), index = target.piece().index();
                if (index >= view.seats().get(seat).river().size()) {
                    discard = next.seats().get(seat).river().get(index);
                    if (source == null) {
                        // Hidden hands expose only the distinction, never a guessed physical identity.
                        var oldSeat = view.seats().get(seat);
                        int slot = RiichiTableScene.hiddenDiscardSlot(oldSeat.hand(), oldSeat.drawn(), discard.tsumogiri());
                        source = sources.get(new Key(RiichiTableScene.Area.HAND, seat, slot));
                    }
                }
            }
            if (source == null && target.piece().area() == RiichiTableScene.Area.HAND && view.handling() != null
                && view.handling().sourceSlot() >= 0 && target.piece().seat() == view.turn()) {
                // A physical draw starts at the server-issued wall slot.
                if (handled < view.handling().packetSize()) {
                    source = sources.get(new Key(RiichiTableScene.Area.WALL, -1, view.handling().sourceSlot() + handled++));
                    if (source != null) drawn.remove(source);
                }
            }
            if (source == null && target.piece().area() == RiichiTableScene.Area.HAND && !drawn.isEmpty()) source = drawn.remove(0);
            if (source == null && target.piece().area() != RiichiTableScene.Area.WALL) {
                int owner = target.piece().seat();
                for (int i = concealed.size() - 1; i >= 0; i--) if (concealed.get(i).piece().seat() == owner) {
                    source = concealed.remove(i);
                    break;
                }
            }
            // Tiles offered at the bag mouth rise out of the bag, once it is full.
            boolean rising = source == null && bag && piece.area() == RiichiTableScene.Area.WALL && piece.tile() < 0;
            if (rising) source = moved(target, piece.position().add(0, -.1, 0), piece.yaw(), target.pitch(), piece.tile(), piece.back());
            if (source == null && next.rules().holeWall()
                && (target.piece().area() == RiichiTableScene.Area.HAND || target.piece().area() == RiichiTableScene.Area.WALL)) {
                source = frame(RiichiTableScene.holePiece(next, target.piece().seat(), target.piece().index()));
            }
            if (source == null) source = target;
            boolean moving = source.piece().position().distanceToSqr(target.piece().position()) > 0.0025;
            long duration = source.equals(target) ? 0 : discard != null ? discard.tsumogiri() ? 300 : 480
                : target.piece().area() == RiichiTableScene.Area.MELD ? 440 : 300;
            double arc = discard != null ? discard.tsumogiri() ? 0.045 : 0.16 : 0.10;
            long start = rising && filling ? now + BAG_DURATION - duration : now;
            Motion motion = new Motion(source, target, start, duration, moving && !rising ? arc : 0, -1);
            updates.put(key, motion);
            finish = Math.max(finish, start + duration);
        }
        for (var motion : toBag) finish = Math.max(finish, motion.start() + motion.duration());
        settled = targets;
        motions = updates;
        bagged = List.copyOf(toBag);
        ending = Math.max(finish, openingUntil);
        if (next.phase() == RiichiView.Phase.HAND_END || next.phase() == RiichiView.Phase.MATCH_END) openingUntil = liftUntil = now;
    }

    private void announce(RiichiView next, long now) {
        var announcements = new ArrayList<>(cues(now));
        for (int seat = 0; seat < next.seats().size(); seat++) {
            var old = view.seats().get(seat);
            var player = next.seats().get(seat);
            if (player.riichi() && !old.riichi()) riichiStarted[seat] = now;
            if (player.river().size() > old.river().size() && player.river().get(player.river().size() - 1).riichi())
                announcements.add(new Cue(seat, "action.mchjong.riichi", now));
            for (int i = 0; i < player.melds().size(); i++) {
                var meld = player.melds().get(i);
                if (i >= old.melds().size() || meld.type() != old.melds().get(i).type())
                    announcements.add(new Cue(seat, new top.skyeyefast.mchjong.engine.RiichiAction(
                        top.skyeyefast.mchjong.engine.RiichiAction.Type.fromMeld(meld.type())).translationKey(), now));
            }
            if (player.norths().size() > old.norths().size()) announcements.add(new Cue(seat, "action.mchjong.nuki", now));
        }
        cues = List.copyOf(announcements);
    }
}
