package top.skyeyefast.mchjong.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.network.HongKongTablePayloads;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.TableRulesPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

final class HongKongRulesScreen extends Screen implements TableChildScreen {
    private final HongKongClientDefinition definition;
    private final Screen parent;
    private final BlockPos pos;
    private TableRoomView baseline;
    private boolean original, draft, rejected;
    private Boolean pending;
    private int pendingTicks;
    private SettingsLayout layout;
    private MahjongButton flowers, apply, reload, back;

    HongKongRulesScreen(HongKongClientDefinition definition, Screen parent, BlockPos pos) {
        super(Component.translatable("hong_kong.mchjong.rules.title"));
        this.definition = definition;
        this.parent = parent;
        this.pos = pos.immutable();
        loadConfirmed();
    }

    BlockPos tablePos() { return pos; }
    @Override public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int x, int y, float partial) {}

    private MahjongTableBlockEntity table() {
        var level = Minecraft.getInstance().level;
        return level != null && level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table ? table : null;
    }

    private void loadConfirmed() {
        var table = table();
        if (!(definition.snapshot(table) instanceof HongKongClientDefinition.Snapshot snapshot)) return;
        baseline = table.clientRoom();
        original = draft = snapshot.rules().flowers();
        rejected = false;
    }

    private boolean sameTable(TableRoomView room) {
        return baseline != null && room != null && room.variant() == definition.variant()
            && room.tableId().equals(baseline.tableId()) && room.incarnation().equals(baseline.incarnation());
    }

    private boolean stale(TableRoomView room) { return !sameTable(room) || room.decision() != baseline.decision(); }

    private Component editReason(TableRoomView room) {
        if (minecraft.getConnection() == null) return Component.translatable("rules.mchjong.disconnected");
        if (pending != null) return Component.translatable("rules.mchjong.pending");
        if (stale(room)) return Component.translatable("rules.mchjong.stale");
        if (!room.lobby() || room.exitVote() != null) return Component.translatable("rules.mchjong.phase_locked");
        return RoomLobby.host(room) ? null : Component.translatable("rules.mchjong.host_only");
    }

    void receivedView(boolean reply) {
        var table = table();
        var room = table == null ? null : table.clientRoom();
        if (reply && pending != null) {
            boolean accepted = sameTable(room) && room.decision() != baseline.decision()
                && definition.snapshot(table) instanceof HongKongClientDefinition.Snapshot snapshot
                && snapshot.rules().flowers() == pending;
            pending = null;
            if (accepted) { onClose(); return; }
            rejected = true;
        }
        if (apply != null) updateControls(room);
    }

    @Override protected void init() {
        layout = SettingsLayout.of(width, height, 0, 64);
        int half = (layout.span() - 4) / 2;
        flowers = addRenderableWidget(MahjongButton.create(flowerLabel(), ignored -> {
            draft = !draft;
            rejected = false;
            flowers.setMessage(flowerLabel());
            flowers.selected(draft);
            updateControls(room());
        }).bounds(layout.left(), layout.contentTop(), layout.span(), 20).build().selected(draft));
        addRenderableWidget(MahjongButton.create(Component.translatable("rules.mchjong.templates"), ignored ->
            minecraft.setScreen(new RuleTemplatesScreen<>(this, definition.variant(),
                top.skyeyefast.mchjong.engine.HongKongRules.class,
                () -> new top.skyeyefast.mchjong.engine.HongKongRules(draft),
                loaded -> {
                    draft = loaded.flowers();
                    rejected = false;
                },
                loaded -> editReason(room()))))
            .bounds(layout.left(), layout.contentTop() + 24, layout.span(), 20).build());
        reload = addRenderableWidget(MahjongButton.create(Component.translatable("rules.mchjong.reload"), ignored -> {
            loadConfirmed();
            flowers.setMessage(flowerLabel());
            flowers.selected(draft);
            updateControls(room());
        }).bounds(layout.left(), layout.paging(), layout.span(), 20).build());
        apply = addRenderableWidget(MahjongButton.create(Component.translatable("rules.mchjong.apply"), ignored -> submit())
            .bounds(layout.left(), layout.footer(), half, 20).build().primary());
        back = addRenderableWidget(MahjongButton.create(Component.translatable("gui.cancel"), ignored -> onClose())
            .bounds(layout.left() + half + 4, layout.footer(), half, 20).build());
        updateControls(room());
    }

    private Component flowerLabel() {
        return Component.translatable("settings.mchjong.toggle", Component.translatable("hong_kong.mchjong.rules.flowers"),
            Component.translatable(draft ? "options.on" : "options.off"));
    }

    private TableRoomView room() {
        var table = table();
        return table == null ? null : table.clientRoom();
    }

    private void updateControls(TableRoomView room) {
        var reason = editReason(room);
        flowers.active = reason == null;
        flowers.setTooltip(reason == null ? null : Tooltip.create(reason));
        apply.active = reason == null && draft != original;
        reload.visible = stale(room) || rejected;
        reload.active = pending == null && room != null && room.variant() == definition.variant();
        back.setMessage(Component.translatable(room == null || !room.lobby() || !RoomLobby.host(room) || pending != null
            ? "gui.back" : "gui.cancel"));
    }

    private void submit() {
        var room = room();
        updateControls(room);
        if (!apply.active) return;
        pending = draft;
        pendingTicks = 0;
        minecraft.getConnection().send(PayloadPackets.serverbound(new TableRulesPayload(pos, baseline.tableId(),
            baseline.incarnation(), baseline.decision(), new HongKongTablePayloads.Rules(draft))));
        updateControls(room);
    }

    @Override public void tick() {
        var room = room();
        if (room == null || room.variant() != definition.variant()) { onClose(); return; }
        if (pending != null && ++pendingTicks > 200) { pending = null; rejected = true; }
        updateControls(room);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float partial) {
        layout.paint(graphics, font, title);
        var notice = rejected ? Component.translatable("rules.mchjong.rejected") : editReason(room());
        if (notice != null)
            MahjongUi.text(graphics, font, notice, layout.left(), layout.paging() - 14, layout.span(), MahjongUi.MUTED, false);
        super.extractRenderState(graphics, x, y, partial);
    }

    @Override public void onClose() { minecraft.setScreen(definition.afterRules(parent, table())); }
}
