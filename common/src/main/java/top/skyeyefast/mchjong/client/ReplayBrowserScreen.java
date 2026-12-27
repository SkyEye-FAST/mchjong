package top.skyeyefast.mchjong.client;

import top.skyeyefast.mchjong.text.CountedText;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

public final class ReplayBrowserScreen extends Screen {
    private static final int LOCAL_PAGE_SIZE = 12;
    private final Screen parent;
    private final ReplayMatch.Index index;
    private MahjongEditBox search;
    private MatchList matches;
    private int selected;
    private boolean localMode;
    private boolean localOldestFirst;
    private int localPage;
    private String localVariant;
    private ReplayMatch.CompletionFilter localCompletion;
    private ClientReplays.LocalCatalog rawLocalCatalog;
    private ClientReplays.LocalCatalog localCatalog = new ClientReplays.LocalCatalog(List.of(), 0);
    private List<ClientReplays.LocalMatch> localPageEntries = List.of();
    private boolean localLoading;
    private int localScanGeneration;
    private Component statusNote;

    public ReplayBrowserScreen(Screen parent, ReplayMatch.Index index) {
        super(Component.translatable("replay.mchjong.title"));
        this.parent = parent;
        this.index = java.util.Objects.requireNonNull(index);
        this.localOldestFirst = index.oldestFirst();
        this.localVariant = index.variant();
        this.localCompletion = index.completion();
    }
    public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int x, int y, float partialTick) {}

    private boolean oldestFirst() { return localMode ? localOldestFirst : index.oldestFirst(); }
    private String variantFilter() { return localMode ? localVariant : index.variant(); }
    private ReplayMatch.CompletionFilter completionFilter() { return localMode ? localCompletion : index.completion(); }
    private int activePage() { return localMode ? localPage : index.page(); }
    private boolean hasMore() {
        return localMode ? (localPage + 1) * LOCAL_PAGE_SIZE < localCatalog.matches().size() : index.more();
    }
    private List<ReplayMatch.Header> visibleHeaders() {
        return localMode ? localPageEntries.stream().map(ClientReplays.LocalMatch::header).toList() : index.matches();
    }

    private void startLocalScan() {
        localLoading = true;
        rawLocalCatalog = null;
        localCatalog = new ClientReplays.LocalCatalog(List.of(), 0);
        localPageEntries = List.of();
        int generation = ++localScanGeneration;
        var client = minecraft;
        ClientReplays.scanLocalAsync().whenComplete((catalog, failure) -> {
            if (client == null) return;
            client.execute(() -> {
                if (generation != localScanGeneration || !localMode) return;
                localLoading = false;
                rawLocalCatalog = failure == null && catalog != null ? catalog : new ClientReplays.LocalCatalog(List.of(), 0);
                if (client.screen == this) init(width, height);
            });
        });
    }

    private void applyLocalView() {
        if (rawLocalCatalog == null) {
            localCatalog = new ClientReplays.LocalCatalog(List.of(), 0);
            localPageEntries = List.of();
            return;
        }
        String query = search == null ? index.search() : search.getValue();
        localCatalog = ClientReplays.filterLocal(rawLocalCatalog, query, localOldestFirst, localVariant, localCompletion);
        int maxPage = Math.max(0, (localCatalog.matches().size() - 1) / LOCAL_PAGE_SIZE);
        localPage = Math.clamp(localPage, 0, maxPage);
        int start = localPage * LOCAL_PAGE_SIZE;
        localPageEntries = localCatalog.matches().subList(start, Math.min(localCatalog.matches().size(), start + LOCAL_PAGE_SIZE));
    }
    @Override protected void init() {
        int left = MahjongUi.PANEL_CONTENT_MARGIN, span = width - 2 * left;
        int footer = height - MahjongUi.PANEL_CONTENT_MARGIN - 22, actions = footer - 26;
        String text = search == null ? index.search() : search.getValue();
        search = addRenderableWidget(new MahjongEditBox(font, left, 38, span - 140, 20,
            Component.translatable("replay.mchjong.search")));
        search.setMaxLength(80);
        search.setHint(Component.translatable("replay.mchjong.search_hint"));
        search.setValue(text);
        addRenderableWidget(MahjongButton.create(Component.translatable("replay.mchjong.search"), ignored -> refresh(0, oldestFirst()))
            .bounds(left + span - 136, 38, 58, 20).build());
        addRenderableWidget(MahjongButton.create(Component.translatable(oldestFirst()
                ? "replay.mchjong.oldest" : "replay.mchjong.newest"), ignored -> refresh(0, !oldestFirst()))
            .bounds(left + span - 74, 38, 74, 20).build());

        int filterY = 62;
        int gap = 4;
        int sourceWidth = Math.clamp(span / 4, 72, 110);
        int completionWidth = Math.clamp((span - sourceWidth - 2 * gap) * 2 / 5, 76, 120);
        int variantWidth = span - sourceWidth - completionWidth - 2 * gap;
        addRenderableWidget(MahjongButton.create(
                Component.translatable(localMode ? "replay.mchjong.source.local" : "replay.mchjong.source.server"),
                ignored -> toggleSource())
            .bounds(left, filterY, sourceWidth, 20).build().selected(localMode));

        var variants = MahjongVariant.values().stream().filter(VariantDefinitions::keepsRecords)
            .filter(variant -> localMode || ClientVariantDefinitions.advertised(variant)).toList();
        var variantLabels = new ArrayList<Component>();
        variantLabels.add(Component.translatable("replay.mchjong.all_variants"));
        for (var variant : variants) variantLabels.add(Component.translatable("variant.mchjong." + variant.key()));
        int selectedVariant = 0;
        for (int i = 0; i < variants.size(); i++) {
            if (variants.get(i).key().equals(variantFilter())) { selectedVariant = i + 1; break; }
        }
        int finalSelectedVariant = selectedVariant;
        var variantButton = addRenderableWidget(MahjongButton.create(variantLabels.get(selectedVariant), button ->
                MahjongDropdown.open(this, (MahjongButton) button, Component.translatable("replay.mchjong.filter_variant"),
                    variantLabels, finalSelectedVariant, choice -> {
                        String next = choice == 0 ? "" : variants.get(choice - 1).key();
                        applyFilters(next, completionFilter());
                    }, null))
            .bounds(left + sourceWidth + gap, filterY, variantWidth, 20)
            .tooltip(Tooltip.create(Component.translatable("replay.mchjong.filter_variant"))).build().dropdown());
        variantButton.active = true;

        var completions = ReplayMatch.CompletionFilter.values();
        var completionLabels = List.<Component>of(
            Component.translatable("replay.mchjong.all_statuses"),
            Component.translatable("replay.mchjong.finished"),
            Component.translatable("replay.mchjong.ongoing"));
        var completionButton = addRenderableWidget(MahjongButton.create(completionLabels.get(completionFilter().ordinal()), button ->
                MahjongDropdown.open(this, (MahjongButton) button, Component.translatable("replay.mchjong.filter_status"),
                    completionLabels, completionFilter().ordinal(), choice -> applyFilters(variantFilter(), completions[choice]), null))
            .bounds(left + sourceWidth + gap + variantWidth + gap, filterY, completionWidth, 20)
            .tooltip(Tooltip.create(Component.translatable("replay.mchjong.filter_status"))).build().dropdown());
        completionButton.active = true;

        if (localMode) applyLocalView();
        var visible = visibleHeaders();
        selected = Math.clamp(selected, 0, Math.max(0, visible.size() - 1));
        int listTop = 86;
        matches = addRenderableWidget(new MatchList(left, listTop, span, actions - 6 - listTop));
        matches.move(0);
        setInitialFocus(matches);
        var open = addRenderableWidget(MahjongButton.create(Component.translatable("replay.mchjong.open"), ignored -> matches.activate())
            .bounds(left, actions, (span - 6) / 2, 22).build());
        var delete = addRenderableWidget(MahjongButton.create(Component.translatable("replay.mchjong.delete"), ignored -> confirmDelete())
            .bounds(left + (span + 6) / 2, actions, (span - 6) / 2, 22).build().danger());
        open.active = !visible.isEmpty();
        delete.active = !localMode && !visible.isEmpty();
        var previous = addRenderableWidget(MahjongButton.create(Component.literal("<"), ignored -> refresh(activePage() - 1, oldestFirst()))
            .bounds(left, footer, 35, 22).build());
        previous.active = activePage() > 0;
        var next = addRenderableWidget(MahjongButton.create(Component.literal(">"), ignored -> refresh(activePage() + 1, oldestFirst()))
            .bounds(left + span - 35, footer, 35, 22).build());
        next.active = hasMore();
        addRenderableWidget(MahjongButton.create(Component.translatable("gui.done"), ignored -> onClose())
            .bounds(width / 2 - 55, footer, 110, 22).build());
    }
    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int x, int y, float partialTick) {
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        MahjongUi.backdrop(graphics, width, height, width);
        int inset = MahjongUi.PANEL_CONTENT_MARGIN;
        int titleWidth = MahjongUi.big(graphics, font, title, inset, inset, MahjongUi.TEXT, 2, -1);
        int noteX = inset + titleWidth + 10;
        Component note = statusNote != null ? statusNote
            : localMode && localCatalog.skipped() > 0
                ? CountedText.of("replay.mchjong.local_skipped", 0, localCatalog.skipped())
                : Component.translatable("replay.mchjong.archive_note", activePage() + 1);
        MahjongUi.text(graphics, font, note, noteX, inset + 7, width - inset - noteX,
            statusNote != null ? MahjongUi.NEGATIVE : MahjongUi.MUTED, false, true);
        super.extractRenderState(graphics, x, y, partialTick);
    }
    @Override public void onClose() {
        localScanGeneration++;
        minecraft.setScreen(minecraft.level == null ? null : parent);
    }

    @Override public void removed() {
        ClientReplays.cancelOpen();
    }

    private void toggleSource() {
        ClientReplays.cancelOpen();
        statusNote = null;
        localMode = !localMode;
        if (localMode) {
            localPage = 0;
            localOldestFirst = index.oldestFirst();
            localVariant = index.variant();
            localCompletion = index.completion();
            startLocalScan();
        } else {
            localScanGeneration++;
            localLoading = false;
        }
        init(width, height);
    }

    private void applyFilters(String variant, ReplayMatch.CompletionFilter completion) {
        ClientReplays.cancelOpen();
        statusNote = null;
        if (localMode) {
            localVariant = variant;
            localCompletion = completion;
            localPage = 0;
            init(width, height);
        } else {
            ClientReplays.list(0, search.getValue(), index.oldestFirst(), variant, completion);
        }
    }

    private void refresh(int page, boolean oldestFirst) {
        ClientReplays.cancelOpen();
        statusNote = null;
        if (localMode) {
            localOldestFirst = oldestFirst;
            localPage = Math.max(0, page);
            init(width, height);
        } else {
            ClientReplays.list(page, search.getValue(), oldestFirst, index.variant(), index.completion());
        }
    }

    private void confirmDelete() {
        if (!localMode && !index.matches().isEmpty()) minecraft.setScreen(new DeleteReplayScreen(this, index.matches().get(selected)));
    }

    void delete(java.util.UUID id) {
        ClientReplays.delete(id, index.search(), index.oldestFirst(), index.variant(), index.completion());
    }

    private void openSelected() {
        var visible = visibleHeaders();
        if (visible.isEmpty()) return;
        if (!localMode) {
            ClientReplays.open(visible.get(selected).id());
            return;
        }
        statusNote = null;
        ClientReplays.openLocal(localPageEntries.get(selected).file(),
            () -> statusNote = Component.translatable("replay.mchjong.local_invalid"));
    }

    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key();
        if (search.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            refresh(0, oldestFirst());
            return true;
        }
        return super.keyPressed(event);
    }

    private final class MatchList extends AbstractWidget {
        private static final int ROW = 60;
        private int scroll;
        private long lastClick;
        MatchList(int x, int y, int width, int height) { super(x, y, width, height, title); }
        private Component label(int entry) {
            var match = visibleHeaders().get(entry);
            return RoomMembers.names(match.names());
        }
        private Component standings(ReplayMatch.Header match) {
            if (match.finalRanks().isEmpty()) return Component.empty();
            var seats = java.util.stream.IntStream.range(0, match.names().size()).boxed()
                .sorted(java.util.Comparator.comparingInt(seat -> match.finalRanks().get(seat))).toList();
            var text = Component.empty();
            for (int i = 0; i < seats.size(); i++) {
                int seat = seats.get(i);
                if (i > 0) text.append("  ");
                text.append(Component.literal(match.finalRanks().get(seat) + ". ")).append(RoomMembers.name(match.names().get(seat)))
                    .append(" " + (!match.exactScores().isEmpty()
                        ? String.format(java.util.Locale.ROOT, "%+d", match.exactScores().get(seat))
                        : String.format(java.util.Locale.ROOT, "%+.1f", match.finalScores().get(seat))));
            }
            return text;
        }
        private void move(int delta) {
            var visible = visibleHeaders();
            if (delta != 0) ClientReplays.cancelOpen();
            selected = Math.clamp(selected + delta, 0, Math.max(0, visible.size() - 1));
            scroll = Math.clamp(scroll, Math.max(0, (selected + 1) * ROW - height), selected * ROW);
        }
        private void activate() { openSelected(); }
        @Override protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            var visible = visibleHeaders();
            MahjongUi.groove(graphics, getX(), getY(), width, height);
            graphics.enableScissor(getX(), getY(), getX() + width, getY() + height);
            if (visible.isEmpty() && !(localMode && localLoading)) graphics.centeredText(font,
                Component.translatable(localMode ? "replay.mchjong.local_empty" : "replay.mchjong.empty"),
                getX() + width / 2, getY() + 18, MahjongUi.MUTED);
            for (int i = 0; i < visible.size(); i++) {
                int y = getY() + i * ROW - scroll;
                if (y + ROW < getY() || y > getY() + height) continue;
                var match = visible.get(i);
                // Rows are split by fine lines; the selected match is framed in brass.
                if (i > 0) graphics.fill(getX() + 6, y, getX() + width - 6, y + 1, MahjongUi.INPUT);
                if (i == selected) {
                    graphics.fill(getX() + 2, y + 2, getX() + width - 2, y + ROW - 2, MahjongUi.HOVER);
                    graphics.outline(getX() + 2, y + 2, width - 4, ROW - 4, MahjongUi.BRASS);
                }
                MahjongUi.text(graphics, font, label(i), getX() + 9, y + 7, width - 22, MahjongUi.TEXT, false);
                String date = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withZone(ZoneId.systemDefault())
                    .format(Instant.ofEpochMilli(match.startedAt()));
                var info = CountedText.of("replay.mchjong.entry", 1, date, match.hands(),
                    Component.translatable(match.complete() ? "replay.mchjong.finished" : "replay.mchjong.ongoing"));
                MahjongUi.text(graphics, font, info, getX() + 9, y + 21, width - 22, MahjongUi.MUTED, false);
                graphics.text(font, ClientVariantDefinitions.get(match.variant()).replayTitle(match),
                    getX() + 9, y + 33, MahjongUi.ACCENT);
                MahjongUi.text(graphics, font, standings(match), getX() + 9, y + 46, width - 22, MahjongUi.MUTED, false);
            }
            graphics.disableScissor();
            int content = visible.size() * ROW;
            if (content > height) {
                int track = height - 8, thumb = Math.max(16, track * height / content);
                int y = getY() + 4 + scroll * (track - thumb) / (content - height);
                graphics.fill(getX() + width - 5, getY() + 4, getX() + width - 3, getY() + height - 4, MahjongUi.EDGE);
                graphics.fill(getX() + width - 5, y, getX() + width - 3, y + thumb, MahjongUi.ACCENT);
            }
        }
        @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
            double mouseX = event.x(), mouseY = event.y();
            if (!super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(mouseX, mouseY, event.buttonInfo()), doubleClick)) return false;
            var visible = visibleHeaders();
            int entry = (int) (mouseY - getY() + scroll) / ROW;
            if (entry >= 0 && entry < visible.size()) {
                long now = net.minecraft.util.Util.getMillis();
                boolean open = entry == selected && now - lastClick < 250;
                if (entry != selected) ClientReplays.cancelOpen();
                selected = entry;
                lastClick = now;
                if (open) activate();
            }
            return true;
        }
        @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
            if (!isMouseOver(x, y)) return false;
            scroll = Math.clamp(scroll - (int) Math.round(vertical * ROW), 0, Math.max(0, visibleHeaders().size() * ROW - height));
            return true;
        }
        @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
            int key = event.key();
            if (!isFocused()) return false;
            switch (key) {
                case GLFW.GLFW_KEY_UP -> move(-1);
                case GLFW.GLFW_KEY_DOWN -> move(1);
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_SPACE -> activate();
                case GLFW.GLFW_KEY_DELETE -> confirmDelete();
                default -> { return super.keyPressed(event); }
            }
            return true;
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) {
            var visible = visibleHeaders();
            output.add(NarratedElementType.TITLE, visible.isEmpty()
                ? Component.translatable(localMode ? "replay.mchjong.local_empty" : "replay.mchjong.empty")
                : label(selected));
        }
    }
}
