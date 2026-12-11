package top.skyeyefast.mchjong.client;

import static top.skyeyefast.mchjong.engine.FreePlayDefinition.FREE_PLAY;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.engine.FreePlayCodec;
import top.skyeyefast.mchjong.engine.FreePlayProfile;
import top.skyeyefast.mchjong.engine.FreePlayRules;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.FreePlayView;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.RoomSeating;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.item.DeckAdmission;
import top.skyeyefast.mchjong.network.FreePlayTablePayloads;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.TableRulesPayload;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Client presentation, lobby profile option and world renderer for free play tables. */
final class FreePlayClientDefinition implements ClientVariantDefinition {
    record Snapshot(FreePlaySession.View view, FreePlayRules rules, DeckAdmission.Appearance deck, DyeColor cloth)
        implements ClientTableState.Snapshot {
        @Override public TimeControl timeControl() { return TimeControl.MANUAL; }
        @Override public ClientTableState.ViewRevision viewRevision() {
            return view == null ? null : new ClientTableState.ViewRevision(FREE_PLAY, view.tableId(), view.revision());
        }
        FreePlayProfile profile() {
            return VariantDefinitions.freePlayProfile(rules.profile()).orElse(null);
        }
    }

    private static final Map<MahjongTableBlockEntity, Integer> LIFT_GENERATIONS = new WeakHashMap<>();

    static Snapshot snapshotOf(MahjongTableBlockEntity table) {
        var state = table == null ? null : table.clientState();
        return state == null || state.variant() != FREE_PLAY ? null : state.snapshot(Snapshot.class);
    }

    @Override public MahjongVariant variant() { return FREE_PLAY; }
    @Override public boolean supportsClock() { return false; }

    @Override public void receive(TableViewPayload payload) {
        var client = Minecraft.getInstance();
        var pos = payload.pos();
        if (client.level == null || !(client.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table)) return;
        var body = (FreePlayTablePayloads.View) payload.body();
        var view = body.view().isEmpty() ? null : FreePlayCodec.decodeSessionView(body.view());
        var room = payload.room();
        if ((room.lifecycle() == TableSession.Lifecycle.LOBBY) != (view == null)) return;
        if (view != null && (!view.tableId().equals(room.tableId()) || !view.incarnation().equals(room.incarnation())
            || view.table().viewerSeat() != room.viewerSeat()
            || !view.table().profileId().equals(body.rules().profile()))) return;
        var profile = VariantDefinitions.freePlayProfile(body.rules().profile()).orElse(null);
        if (profile == null) return;

        var previous = snapshotOf(table);
        var previousRoom = table.clientRoom();
        var state = new Snapshot(view, body.rules(), payload.deck(), payload.cloth());
        if (!table.acceptClientState(room, state)) return;
        table.acceptWorldPolicy(payload.world());

        boolean sameTable = previousRoom != null && previousRoom.tableId().equals(room.tableId());
        boolean sameIncarnation = sameTable && previousRoom.incarnation().equals(room.incarnation());
        boolean opening = view != null && sameTable && previousRoom.lobby();
        int previousDealWait = previous == null || previous.view() == null ? 0 : previous.view().table().dealWaitTicks();
        int liftGen = LIFT_GENERATIONS.getOrDefault(table, 0);
        boolean autoLift = view != null && !view.table().manual()
            && (opening || view.table().dealWaitTicks() > 0 && previousDealWait == 0);
        if (autoLift) {
            liftGen++;
            LIFT_GENERATIONS.put(table, liftGen);
        }

        var animation = TableAnimation.of(table);
        if (view != null) {
            var handOrder = FreePlayHandOrder.of(table);
            var pieces = FreePlayTableScene.pieces(table, view, profile);
            var boardState = FreePlayTableScene.boardState(view.table(), profile, handOrder, view.tableId(), view.incarnation());
            animation.accept(boardState, TableAnimation.world(pieces), room.tableId(), room.incarnation(),
                view.revision(), liftGen, autoLift, !view.table().manual(),
                view.table().dealWaitTicks(), Util.getMillis(), !view.table().canUndo());
        } else {
            animation.accept(null, List.of(), room.tableId(), room.incarnation(), room.revision(), liftGen,
                false, false, 0, Util.getMillis(), false);
        }

        playAudio(pos, table.automatic(), opening, sameIncarnation, previous == null ? null : previous.view(), view);

        if (payload.leaveDecision()) {
            if (!(client.screen instanceof TableLeaveScreen leave && leave.matches(pos, room.tableId()))) {
                client.setScreen(new TableLeaveScreen(pos, room.tableId(), room.decision()));
            }
            return;
        }
        if (client.screen instanceof TableLeaveScreen leave && leave.matches(pos, room.tableId())) {
            client.setScreen(null);
        }
        var root = TableChildScreen.root(client.screen);
        var active = FreePlayTableScreen.active(root);
        var lobby = root instanceof ChineseLobbyScreen screen && screen.matches(this, pos) ? screen : null;
        boolean tableShowing = active != null && active.tablePos().equals(pos);
        boolean showing = tableShowing || lobby != null;
        if (!room.lobby() && room.viewerSeat() < 0) {
            if (showing) client.setScreen(null);
            return;
        }
        if (previousRoom != null && previousRoom.viewerSeat() >= 0 && room.viewerSeat() < 0 && room.lobby() && showing) {
            client.setScreen(null);
            return;
        }
        if (view == null) {
            if (payload.open() || showing || ClientVariantDefinitions.otherLobbyShowing(client.screen, pos, FREE_PLAY)) {
                if (lobby != null) lobby.receivedView();
                else client.setScreen(lobbyScreen(pos));
            }
            return;
        }
        if (!payload.open() && !showing) return;
        if (tableShowing) active.receivedView();
        else client.setScreen(tableScreen(pos, false));
    }

    private static void playAudio(BlockPos pos, boolean automatic, boolean opening, boolean sameIncarnation,
                                  FreePlaySession.View priorView, FreePlaySession.View nextView) {
        if (nextView == null) return;
        if (opening) {
            if (automatic) TableAudio.effect("table_mechanical", pos, 0);
            return;
        }
        if (!sameIncarnation || priorView == null) return;
        var prior = priorView.table();
        var next = nextView.table();
        if (next.dealWaitTicks() > 0 && prior.dealWaitTicks() == 0) {
            TableAudio.effect("table_mechanical", pos, 0);
            return;
        }
        if (!next.canUndo()) return;
        if ((prior.diceHeld() && !next.diceHeld() || !prior.dice().equals(next.dice()))
            && !next.dice().isEmpty() && next.dice().getFirst() > 0) {
            TableAudio.effect("dice", pos, 0);
            return;
        }
        boolean discarded = false;
        boolean drew = false;
        boolean melded = false;
        boolean kong = false;
        int totalHandGain = 0;
        for (int seat = 0; seat < next.seatCount(); seat++) {
            var oldSeat = prior.seats().get(seat);
            var newSeat = next.seats().get(seat);
            if (newSeat.river().size() > oldSeat.river().size()) discarded = true;
            if (newSeat.handCount() > oldSeat.handCount()) {
                drew = true;
                totalHandGain += newSeat.handCount() - oldSeat.handCount();
            }
            if (newSeat.flowers().size() > oldSeat.flowers().size()) melded = true;
            if (newSeat.melds().size() > oldSeat.melds().size()) {
                var added = newSeat.melds().getLast();
                if (added.tiles().size() >= 4) kong = true;
                else melded = true;
            } else if (newSeat.melds().size() == oldSeat.melds().size()) {
                for (int i = 0; i < newSeat.melds().size(); i++) {
                    int nextSize = newSeat.melds().get(i).tiles().size();
                    if (nextSize > oldSeat.melds().get(i).tiles().size()) {
                        if (nextSize >= 4) kong = true;
                        else melded = true;
                    }
                }
            }
        }
        if (discarded) TableAudio.effect("tile_discard", pos, 0);
        else if (kong) TableAudio.effect("tile_kong", pos, 0);
        else if (melded || totalHandGain >= 4) TableAudio.effect("tile_call", pos, 0);
        else if (drew) TableAudio.effect("tile_draw", pos, 0);
    }

    @Override public Screen tableScreen(BlockPos pos, boolean immersive) {
        return new FreePlayTableScreen(pos, immersive);
    }

    @Override public Screen lobbyScreen(BlockPos pos) {
        return new ChineseLobbyScreen(this, pos);
    }

    @Override public boolean lobbyShowing(Screen root, BlockPos pos) {
        return root instanceof ChineseLobbyScreen lobby && lobby.matches(this, pos);
    }

    @Override public List<RoomLobby.Option> rulesOptions(Screen parent, MahjongTableBlockEntity table, TableRoomView room) {
        var snap = snapshotOf(table);
        var profiles = VariantDefinitions.freePlayProfiles().stream()
            .filter(profile -> ClientVariantDefinitions.advertised(profile.variant())).toList();
        if (snap == null || profiles.isEmpty()) return List.of();
        int selected = 0;
        for (int i = 0; i < profiles.size(); i++) {
            if (profiles.get(i).id().equals(snap.rules().profile())) {
                selected = i;
                break;
            }
        }
        var choices = profiles.stream().map(FreePlayClientDefinition::profileLabel).toList();
        var reason = profileEditReason(room);
        return List.of(RoomLobby.Option.choice(Component.translatable("free_play.mchjong.profile"), choices, selected,
            reason == null, reason, index -> {
                var current = table.clientRoom();
                var connection = Minecraft.getInstance().getConnection();
                if (connection != null && profileEditReason(current) == null && index >= 0 && index < profiles.size()) {
                    connection.send(PayloadPackets.serverbound(new TableRulesPayload(table.getBlockPos(),
                        current.tableId(), current.incarnation(), current.decision(),
                        new FreePlayTablePayloads.Rules(profiles.get(index).id()))));
                }
            }));
    }

    private static Component profileEditReason(TableRoomView room) {
        if (Minecraft.getInstance().getConnection() == null) return Component.translatable("rules.mchjong.disconnected");
        if (room == null || !room.lobby() || room.seating() != RoomSeating.Stage.GATHERING || room.exitVote() != null) {
            return Component.translatable("rules.mchjong.phase_locked");
        }
        return RoomLobby.host(room) ? null : Component.translatable("rules.mchjong.host_only");
    }

    @Override public Component presetSubtitle(Screen parent, MahjongTableBlockEntity table) {
        var snap = snapshotOf(table);
        var profile = snap == null ? null : snap.profile();
        return profile == null ? Component.empty() : profileLabel(profile);
    }

    static Component profileLabel(FreePlayProfile profile) {
        var variantName = ClientVariantDefinitions.get(profile.variant()).name();
        long variantCount = VariantDefinitions.freePlayProfiles().stream()
            .filter(entry -> entry.variant() == profile.variant()).count();
        if (variantCount <= 1) return variantName;
        int slash = profile.id().indexOf('/');
        String preset = slash >= 0 ? profile.id().substring(slash + 1) : profile.id();
        var presetLabel = presetLabel(profile.variant(), preset);
        return Component.translatable("free_play.mchjong.profile_name", variantName, presetLabel);
    }

    private static Component presetLabel(MahjongVariant variant, String preset) {
        if (variant == MahjongVariant.RIICHI) return Component.translatable("rule.mchjong." + preset);
        if (variant == MahjongVariant.SICHUAN) return Component.translatable("sichuan.mchjong.rules.preset." + preset);
        if (variant == MahjongVariant.TAIWAN) return Component.translatable("taiwan.mchjong.preset." + preset);
        return Component.translatableWithFallback(variant.key() + ".mchjong.preset." + preset, preset);
    }

    @Override public void renderWorld(MahjongTableBlockEntity table, PoseStack pose, MultiBufferSource buffers, int light) {
        var snap = snapshotOf(table);
        if (snap == null || snap.view() == null || snap.profile() == null || snap.deck() == null) return;
        var sessionView = snap.view();
        var profile = snap.profile();
        var handOrder = FreePlayHandOrder.of(table);
        var pieces = FreePlayTableScene.pieces(table, sessionView, profile);
        var boardState = FreePlayTableScene.boardState(sessionView.table(), profile, handOrder,
            sessionView.tableId(), sessionView.incarnation());
        var screen = FreePlayTableScreen.active(Minecraft.getInstance().screen);
        var active = screen != null && screen.tablePos().equals(table.getBlockPos()) ? screen : null;
        FreePlaySceneRenderer.render(sessionView.table(), profile, snap.deck(), pieces, boardState, table,
            pose, buffers, light,
            piece -> active == null ? 0 : active.highlight(piece),
            piece -> active != null && active.selected(piece));
    }

    @Override public TileDimensions tileDimensions() { return TileDimensions.LARGE; }

    @Override public MeldLayout meldLayout(Meld meld, int owner, boolean reveal) {
        return MeldLayout.nativeMeld(meld, owner, tileDimensions(), reveal);
    }

    @Override public Component replayTitle(ReplayMatch.Header match) {
        throw new UnsupportedOperationException("Free play does not record replays");
    }

    @Override public Component replayRoundLabel(ReplayMatch match, int index) {
        throw new UnsupportedOperationException("Free play does not record replays");
    }

    @Override public ReplayPresentation replay(ReplayMatch match, int index) {
        throw new UnsupportedOperationException("Free play does not record replays");
    }

    @Override public Component pattern(String id) {
        throw new UnsupportedOperationException("Free play does not record statistics");
    }

    @Override public Component bestWin(MatchSummary.BestWin best) {
        throw new UnsupportedOperationException("Free play does not record statistics");
    }

    @Override public String ruleHelpAwardPrefix(String entry) { return null; }
}
