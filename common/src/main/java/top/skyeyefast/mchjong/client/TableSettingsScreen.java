package top.skyeyefast.mchjong.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public final class TableSettingsScreen extends Screen implements TableChildScreen {
    private static final int ROW_HEIGHT = 22, FLOW_GAP = 4;

    private record RowItem(String key, AbstractWidget widget) {}
    private record CheckItem(String key, Component label, boolean enabled, boolean active, Component tooltip, Runnable toggle) {}
    private record PageLine(boolean checkLine, int index, int yOffset) {}

    private final Screen parent;
    private final TableSettings settings = TableSettings.get();
    private int tab;
    private int page;
    private boolean saveFailed;
    private int pages;
    private SettingsLayout layout;
    private final List<RowItem> rows = new ArrayList<>();
    private final List<CheckItem> checks = new ArrayList<>();
    private final KeyedFocus focus = new KeyedFocus();

    public TableSettingsScreen(Screen parent) {
        super(Component.translatable("settings.mchjong.title"));
        this.parent = parent;
    }
    @Override public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}

    @Override protected void rebuildWidgets() {
        String focusedKey = focus.beforeRebuild(this);
        super.rebuildWidgets();
        focus.restore(this, focusedKey);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!super.mouseClicked(event, doubleClick)) return false;
        focus.afterClick(this);
        return true;
    }

    private <T extends AbstractWidget> T addKeyedWidget(String key, T widget) {
        return addRenderableWidget(focus.track(key, widget));
    }

    @Override protected void init() {
        clearWidgets();
        focus.clear();
        rows.clear();
        checks.clear();
        var probe = SettingsLayout.of(width, height, 4 * ROW_HEIGHT, 0);
        int left = probe.bodyLeft(), span = probe.bodyWidth();
        if (tab == 0) {
            for (var information : TableSettings.Information.values()) {
                addCheck(information.key(), settings.show(information),
                    information != TableSettings.Information.REMAINING || settings.showRiver,
                    null, () -> settings.toggle(information));
            }
        } else if (tab == 1) {
            addChoice("settings.mchjong.discard", left, span, settings.discardMode, value -> settings.discardMode = value);
            addChoice("settings.mchjong.guides", left, span, settings.guideLines, value -> settings.guideLines = value);
            addChoice("settings.mchjong.tile_labels", left, span, settings.tileLabels, value -> settings.tileLabels = value);
            addCheck("settings.mchjong.action_tiles", settings.actionTiles, true, null,
                () -> settings.actionTiles = !settings.actionTiles);
            addCheck("settings.mchjong.highlight", settings.highlightTiles, true, null,
                () -> settings.highlightTiles = !settings.highlightTiles);
            addCheck("settings.mchjong.highlight_matching", settings.highlightMatching, true, null,
                () -> settings.highlightMatching = !settings.highlightMatching);
            addCheck("settings.mchjong.animations", settings.animations, true, null,
                () -> settings.animations = !settings.animations);
            addCheck("settings.mchjong.auto_seat", settings.autoSeat, true,
                Component.translatable("settings.mchjong.auto_seat_help"),
                () -> settings.autoSeat = !settings.autoSeat);
        } else if (tab == 2) {
            rows.add(new RowItem("camera_distance", new CameraSlider(left, 0, span, true)));
            rows.add(new RowItem("camera_height", new CameraSlider(left, 0, span, false)));
            addAction("settings.mchjong.reset_view", left, span, this::resetView);
            addToggle("settings.mchjong.river", left, span, settings.showRiver, () -> settings.showRiver = !settings.showRiver);
            addChoice("settings.mchjong.panel_text", left, span, settings.panelText, value -> settings.panelText = value)
                .setTooltip(Tooltip.create(Component.translatable("settings.mchjong.panel_text.help")));
        } else {
            rows.add(new RowItem("effects_volume", new VolumeSlider(left, 0, span, false)));
            addToggle("settings.mchjong.countdown", left, span, settings.countdownSounds, () -> settings.countdownSounds = !settings.countdownSounds);
            addAction("settings.mchjong.audio_preview", left, span, RiichiAudio::preview);
            addChoice("settings.mchjong.voice", left, span, settings.voiceSource, value -> {
                settings.voiceSource = value; RiichiAudio.settingsChanged();
            }).setTooltip(Tooltip.create(Component.translatable("settings.mchjong.voice_preset_note")));
            var voiceVolume = new VolumeSlider(left, 0, span, true);
            voiceVolume.active = settings.voiceSource == TableSettings.VoiceSource.SELECTED;
            rows.add(new RowItem("voice_volume", voiceVolume));
        }

        var checkLabels = checks.stream().map(CheckItem::label).toList();
        var checkFlow = CheckFlow.layout(font, checkLabels, span);
        int flowGap = !rows.isEmpty() && checkFlow.lines() > 0 ? FLOW_GAP : 0;
        int tailGap = checkFlow.lines() > 0 ? FLOW_GAP : 0;
        int contentHeight = rows.size() * ROW_HEIGHT + flowGap + checkFlow.lines() * CheckFlow.LINE_HEIGHT + tailGap;
        layout = SettingsLayout.of(width, height, 4 * ROW_HEIGHT, contentHeight);
        left = layout.bodyLeft();
        span = layout.bodyWidth();

        for (int i = 0; i < 4; i++) {
            final int index = i;
            var button = MahjongButton.create(Component.translatable("settings.mchjong.tab." + i), ignored -> {
                tab = index; page = 0; rebuildWidgets();
            }).bounds(layout.left() + 4, layout.contentTop() + i * ROW_HEIGHT, layout.rail() - 4, 20).build().navigation();
            button.selected(tab == i);
            addKeyedWidget("tab:" + i, button);
        }

        int pageHeight = Math.max(ROW_HEIGHT, layout.paging() - layout.contentTop());
        var pageLines = paginate(rows.size(), checkFlow.lines(), pageHeight);
        pages = pageLines.size();
        page = Math.clamp(page, 0, pages - 1);
        for (var line : pageLines.get(page)) {
            int y = layout.contentTop() + line.yOffset();
            if (!line.checkLine()) {
                var row = rows.get(line.index());
                row.widget().setY(y);
                addKeyedWidget(row.key(), row.widget());
            } else {
                for (int i = 0; i < checks.size(); i++) {
                    var place = checkFlow.items().get(i);
                    if (place.line() != line.index()) continue;
                    var item = checks.get(i);
                    Component narration = Component.translatable("settings.mchjong.toggle", item.label(),
                        Component.translatable(item.enabled() ? "options.on" : "options.off"));
                    Tooltip tooltip = item.tooltip() == null ? null : Tooltip.create(
                        place.width() < MahjongButton.checkWidth(font, item.label())
                            ? item.label().copy().append("\n").append(item.tooltip())
                            : item.tooltip());
                    var button = MahjongButton.create(narration, ignored -> { item.toggle().run(); rebuildWidgets(); })
                        .bounds(left + place.x(), y, place.width(), CheckFlow.LINE_HEIGHT)
                        .tooltip(tooltip).build().check(item.label(), item.enabled());
                    button.active = item.active();
                    addKeyedWidget(item.key(), button);
                }
            }
        }
        if (pages > 1) {
            var previous = MahjongButton.create(Component.literal("<"), ignored -> { page--; rebuildWidgets(); })
                .bounds(left, layout.paging(), 30, 20).build().navigation();
            previous.active = page > 0;
            addKeyedWidget("page:prev", previous);
            var next = MahjongButton.create(Component.literal(">"), ignored -> { page++; rebuildWidgets(); })
                .bounds(left + span - 30, layout.paging(), 30, 20).build().navigation();
            next.active = page + 1 < pages;
            addKeyedWidget("page:next", next);
        }
        int column = (span - 6) / 2;
        addKeyedWidget("reset", MahjongButton.create(Component.translatable("settings.mchjong.reset_category"), ignored -> {
            settings.reset(TableSettings.Category.values()[tab]);
            if (tab == 3) RiichiAudio.settingsChanged();
            if (tab == 2) resetView();
            rebuildWidgets();
        }).bounds(left, layout.footer(), column, 20).build());
        addKeyedWidget("done", MahjongButton.create(Component.translatable("gui.done"), ignored -> onClose())
            .bounds(left + column + 6, layout.footer(), column, 20).build().primary());
    }

    private static List<List<PageLine>> paginate(int rowCount, int checkLines, int pageHeight) {
        var result = new ArrayList<List<PageLine>>();
        var current = new ArrayList<PageLine>();
        int y = 0;
        for (int i = 0; i < rowCount; i++) {
            if (y > 0 && y + ROW_HEIGHT > pageHeight) {
                result.add(current);
                current = new ArrayList<>();
                y = 0;
            }
            current.add(new PageLine(false, i, y));
            y += ROW_HEIGHT;
        }
        for (int line = 0; line < checkLines; line++) {
            int gap = line == 0 && y > 0 ? FLOW_GAP : 0;
            if (y > 0 && y + gap + CheckFlow.LINE_HEIGHT + FLOW_GAP > pageHeight) {
                result.add(current);
                current = new ArrayList<>();
                y = 0;
                gap = 0;
            }
            y += gap;
            current.add(new PageLine(true, line, y));
            y += CheckFlow.LINE_HEIGHT;
        }
        if (!current.isEmpty() || result.isEmpty()) result.add(current);
        return result;
    }

    private void addCheck(String key, boolean enabled, boolean active, Component tooltip, Runnable toggle) {
        checks.add(new CheckItem(key, Component.translatable(key), enabled, active, tooltip, toggle));
    }

    private MahjongButton addToggle(String key, int left, int span, boolean enabled, Runnable toggle) {
        Component label = Component.translatable("settings.mchjong.toggle", Component.translatable(key),
            Component.translatable(enabled ? "options.on" : "options.off"));
        var button = MahjongButton.create(label, ignored -> { toggle.run(); rebuildWidgets(); })
            .bounds(left, 0, span, 20).build()
            .option(Component.translatable(key), Component.empty()).checked(enabled);
        rows.add(new RowItem(key, button));
        return button;
    }

    private <E extends Enum<E>> MahjongButton addChoice(String key, int left, int span, E value, java.util.function.Consumer<E> choose) {
        Component label = Component.translatable(key);
        Component current = Component.translatable(key + "." + value.name().toLowerCase(Locale.ROOT));
        var values = value.getDeclaringClass().getEnumConstants();
        var captions = java.util.Arrays.stream(values).map(option -> (Component) Component.translatable(key + "." + option.name().toLowerCase(Locale.ROOT))).toList();
        var button = MahjongButton.create(Component.translatable("settings.mchjong.toggle", label, current),
            pressed -> MahjongDropdown.open(this, (MahjongButton) pressed, label, captions, value.ordinal(),
                index -> choose.accept(values[index]), index -> null))
            .bounds(left, 0, span, 20).build().option(label, current).dropdown();
        rows.add(new RowItem(key, button));
        return button;
    }

    private void addAction(String key, int left, int span, Runnable action) {
        Component label = Component.translatable(key);
        rows.add(new RowItem(key, MahjongButton.create(label, ignored -> action.run()).bounds(left, 0, span, 20)
            .build().option(label, Component.literal("›"))));
    }

    private void resetView() {
        if (TableChildScreen.root(parent) instanceof TableScreen table) table.resetView();
        else settings.camera().reset(settings.cameraDistance, settings.cameraHeight);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        layout.paint(graphics, font, title);
        if (pages > 1) graphics.centeredText(font, (page + 1) + " / " + pages,
            layout.bodyLeft() + layout.bodyWidth() / 2, layout.paging() + 6, MahjongUi.MUTED);
        if (saveFailed) MahjongUi.text(graphics, font, Component.translatable("settings.mchjong.save_failed"),
            layout.bodyLeft(), layout.paging() - 10, layout.bodyWidth(), MahjongUi.NEGATIVE, false);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override public void onClose() {
        try {
            settings.save(TableSettings.configPath());
            var root = TableChildScreen.root(parent);
            boolean table = root instanceof TableScreen || root instanceof TableScreens.Lobby || root instanceof TableResultsScreen;
            minecraft.setScreen(minecraft.level == null && table ? null : parent);
        } catch (IOException failure) {
            org.slf4j.LoggerFactory.getLogger("mchjong").error("Cannot save table settings", failure);
            saveFailed = true;
        }
    }

    private final class CameraSlider extends MahjongSlider {
        private final boolean distance;
        CameraSlider(int x, int y, int w, boolean distance) {
            super(x, y, w, 20, Component.empty(), distance
                ? (settings.cameraDistance - TableSettings.MIN_CAMERA_DISTANCE) / (TableSettings.MAX_CAMERA_DISTANCE - TableSettings.MIN_CAMERA_DISTANCE)
                : (settings.cameraHeight - TableSettings.MIN_CAMERA_HEIGHT) / (TableSettings.MAX_CAMERA_HEIGHT - TableSettings.MIN_CAMERA_HEIGHT));
            this.distance = distance;
            updateMessage();
        }
        @Override protected void updateMessage() {
            String key = distance ? "settings.mchjong.camera_distance" : "settings.mchjong.camera_height";
            option(Component.translatable(key + ".label"), Component.literal(String.format(Locale.ROOT, "%.2f", distance ? settings.cameraDistance : settings.cameraHeight)));
            setMessage(Component.translatable(distance ? "settings.mchjong.camera_distance" : "settings.mchjong.camera_height",
                String.format(Locale.ROOT, "%.2f", distance ? settings.cameraDistance : settings.cameraHeight)));
        }
        @Override protected void applyValue() {
            if (distance) settings.cameraDistance = TableSettings.MIN_CAMERA_DISTANCE
                + value * (TableSettings.MAX_CAMERA_DISTANCE - TableSettings.MIN_CAMERA_DISTANCE);
            else settings.cameraHeight = TableSettings.MIN_CAMERA_HEIGHT
                + value * (TableSettings.MAX_CAMERA_HEIGHT - TableSettings.MIN_CAMERA_HEIGHT);
            settings.camera().configure(settings.cameraDistance, settings.cameraHeight);
        }
    }

    private final class VolumeSlider extends MahjongSlider {
        private final boolean voice;
        VolumeSlider(int x, int y, int width, boolean voice) {
            super(x, y, width, 20, Component.empty(), voice ? settings.voiceVolume : settings.effectsVolume);
            this.voice = voice;
            updateMessage();
        }
        @Override protected void updateMessage() {
            option(Component.translatable((voice ? "settings.mchjong.voice_volume" : "settings.mchjong.effects_volume") + ".label"),
                Component.literal(Math.round(value * 100) + "%"));
            setMessage(Component.translatable(voice ? "settings.mchjong.voice_volume" : "settings.mchjong.effects_volume", Math.round(value * 100)));
        }
        @Override protected void applyValue() {
            if (voice) settings.voiceVolume = value;
            else settings.effectsVolume = value;
        }
    }
}
