package top.skyeyefast.mchjong.client;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;

/** Uses the connection's online roster; server-side commands resolve and authorize the target. */
public final class TableInviteScreen extends Screen implements TableChildScreen {
    private static final int ROW_HEIGHT = 20, ROW_STEP = 24, CONTROLS_GAP = 3;
    private final KeyedFocus focus = new KeyedFocus();
    private final Screen parent;
    private final net.minecraft.core.BlockPos pos;
    private final Map<String, MahjongButton> invitations = new HashMap<>();
    private int page;
    private int pages = 1;
    private int left, top, span, panelHeight;

    public TableInviteScreen(Screen parent, net.minecraft.core.BlockPos pos) {
        super(Component.translatable("ui.mchjong.invite"));
        this.parent = parent;
        this.pos = pos.immutable();
    }
    @Override public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}

    @Override protected void rebuildWidgets() {
        String key = focus.beforeRebuild(this);
        super.rebuildWidgets();
        if (key != null) focus.restore(this, key, this::fallbackFocus);
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (!super.mouseClicked(event, doubleClick)) return false;
        focus.afterClick(this, this::fallbackFocus);
        return true;
    }

    private String fallbackFocus(String key) {
        if (pages > 1 && key.equals("previous")) return "next";
        if (pages > 1 && key.equals("next")) return "previous";
        return "done";
    }

    private MahjongButton addKeyedWidget(String key, MahjongButton button) {
        return addRenderableWidget(focus.track(key, button));
    }

    @Override protected void init() {
        focus.clear();
        invitations.clear();
        if (minecraft.getConnection() == null || minecraft.player == null) return;
        List<PlayerInfo> players = minecraft.getConnection().getOnlinePlayers().stream()
            .filter(info -> !info.getProfile().id().equals(minecraft.player.getUUID()))
            .sorted(Comparator.comparing(info -> info.getProfile().name(), String.CASE_INSENSITIVE_ORDER)).toList();
        span = Math.min(320, width - 2 * MahjongUi.PANEL_CONTENT_MARGIN);
        panelHeight = Math.min(238, height - 48);
        left = (width - span) / 2;
        top = (height - panelHeight) / 2;
        int listTop = top + MahjongUi.INSET + 24;
        int footer = top + panelHeight - MahjongUi.INSET - 20, paging = footer - 26;
        // Leave felt between the final tile's shadow and the next control's focus outline.
        int rows = MahjongUi.fittingRows(footer - listTop - CONTROLS_GAP, ROW_HEIGHT, ROW_STEP);
        if (players.size() > rows)
            rows = MahjongUi.fittingRows(paging - listTop - CONTROLS_GAP, ROW_HEIGHT, ROW_STEP);
        pages = Math.max(1, (players.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        for (int index = page * rows; index < Math.min(players.size(), (page + 1) * rows); index++) {
            var profile = players.get(index).getProfile();
            var button = addKeyedWidget("invite:" + profile.id(), MahjongButton.create(Component.literal(profile.name()), ignored -> {
                if (minecraft.getConnection() != null) minecraft.getConnection().sendCommand("mchjong invite " + profile.id());
                onClose();
            }).bounds(left, listTop + (index % rows) * ROW_STEP, span, ROW_HEIGHT).build());
            invitations.put(profile.name(), button);
        }
        if (pages > 1) {
            var previous = addKeyedWidget("previous", MahjongButton.create(Component.literal("<"), ignored -> { page--; rebuildWidgets(); })
                .bounds(left, paging, 32, 20).build());
            previous.active = page > 0;
            var next = addKeyedWidget("next", MahjongButton.create(Component.literal(">"), ignored -> { page++; rebuildWidgets(); })
                .bounds(left + span - 32, paging, 32, 20).build());
            next.active = page + 1 < pages;
        }
        addKeyedWidget("done", MahjongButton.create(Component.translatable("gui.done"), ignored -> onClose())
            .bounds(left, footer, span, 20).build());
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        var room = minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof top.skyeyefast.mchjong.world.MahjongTableBlockEntity table ? table.clientRoom() : null;
        if (room != null) invitations.forEach((name, button) -> button.active = room.seats().stream()
            .noneMatch(seat -> seat.participant().id() != null && !seat.participant().bot()
                && seat.participant().name().equals(name)));
        MahjongUi.panel(graphics, left - MahjongUi.INSET, top, span + 2 * MahjongUi.INSET, panelHeight);
        MahjongUi.text(graphics, font, title, left, top + MahjongUi.INSET, span, MahjongUi.TEXT, false);
        if (pages > 1) graphics.centeredText(font, (page + 1) + " / " + pages, width / 2,
            top + panelHeight - MahjongUi.INSET - 40, MahjongUi.MUTED);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }
    @Override public void onClose() { minecraft.setScreen(minecraft.level == null ? null : parent); }
}
