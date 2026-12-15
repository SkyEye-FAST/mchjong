package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Scope navigation. Administrator edits use the server's permission-checked world commands. */
public final class TableOptionsScreen extends Screen implements TableChildScreen {
    private static final int ROW_HEIGHT = 20, ROW_STEP = 22;
    private final Screen parent;
    private final net.minecraft.core.BlockPos pos;
    private final KeyedFocus focus = new KeyedFocus();
    private int tab = 1;
    private int page;
    private int pages = 1;
    private long revision = -1;
    private top.skyeyefast.mchjong.world.WorldSettings.Policy policy;
    private SettingsLayout layout;
    /** A row of the current scope: a link, a switch, or a value chosen from a dropdown list when {@code choose} is set. */
    private record Entry(Component label, Component value, Boolean checked, boolean enabled, Component description, Runnable action,
                         List<Component> choices, int selected, java.util.function.IntConsumer choose) {
        Entry(Component label, Component value, Boolean checked, boolean enabled, Runnable action) {
            this(label, value, checked, enabled, null, action, List.of(), -1, null);
        }
        Entry(Component label, boolean enabled, Runnable action) { this(label, Component.literal("›"), null, enabled, action); }
        static Entry toggle(String key, boolean checked, boolean enabled, Runnable action) {
            return new Entry(Component.translatable(key), Component.translatable(checked ? "options.on" : "options.off"), checked, enabled, action);
        }
        /** {@code selected} is -1 when the current value, set by command, is none of the choices. */
        static Entry choice(String key, Component value, List<Component> choices, int selected, boolean enabled,
                            java.util.function.IntConsumer choose) {
            return new Entry(Component.translatable(key + ".label"), value, null, enabled, null, null, choices, selected, choose);
        }
        Component message() {
            return value.getString().equals("›") ? label : Component.translatable("settings.mchjong.toggle", label,
                checked == null ? value : Component.translatable(checked ? "options.on" : "options.off"));
        }
    }

    public TableOptionsScreen(Screen parent, net.minecraft.core.BlockPos pos) {
        super(Component.translatable("settings.mchjong.scopes"));
        this.parent = parent;
        this.pos = pos.immutable();
    }
    @Override public Screen parent() { return parent; }
    public net.minecraft.core.BlockPos tablePos() { return pos; }
    private top.skyeyefast.mchjong.world.MahjongTableBlockEntity table() {
        return minecraft.level != null && minecraft.level.getBlockEntity(pos) instanceof top.skyeyefast.mchjong.world.MahjongTableBlockEntity table ? table : null;
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics) {}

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
        clearWidgets();
        focus.clear();
        var room = table() == null ? null : table().clientRoom();
        var world = table() == null ? null : table().clientWorldPolicy();
        if (room == null || world == null) return;
        revision = room.revision();
        policy = world;
        String[] scopes = {"world", "room", "personal"};
        List<Entry> entries = new ArrayList<>();
        if (tab == 0) {
            boolean edit = canEditWorld();
            entries.add(Entry.toggle("settings.mchjong.invitations_enabled", world.invitationsEnabled(), edit,
                () -> setWorld("invitationsEnabled", !world.invitationsEnabled())));
            entries.add(Entry.toggle("settings.mchjong.invitation_teleport", world.invitationTeleport(), edit,
                () -> setWorld("invitationTeleport", !world.invitationTeleport())));
            var modes = top.skyeyefast.mchjong.engine.SpectatorHandVisibility.values();
            List<Component> modeNames = java.util.Arrays.stream(modes).map(mode -> (Component) Component.translatable(
                "settings.mchjong.spectator_hand_visibility." + mode.name().toLowerCase(java.util.Locale.ROOT))).toList();
            entries.add(Entry.choice("settings.mchjong.spectator_hand_visibility", modeNames.get(world.spectatorHandVisibility().ordinal()),
                modeNames, world.spectatorHandVisibility().ordinal(), edit,
                index -> setWorldValue("spectatorHandVisibility", modes[index].name().toLowerCase(java.util.Locale.ROOT))));
            entries.add(Entry.toggle("settings.mchjong.allow_convenience_hints", world.allowConvenienceHints(), edit,
                () -> setWorld("allowConvenienceHints", !world.allowConvenienceHints())));
            entries.add(Entry.toggle("settings.mchjong.allow_experience_rewards", world.allowExperienceRewards(), edit,
                () -> setWorld("allowExperienceRewards", !world.allowExperienceRewards())));
            entries.add(Entry.toggle("settings.mchjong.deduct_negative_experience", world.deductNegativeExperience(), edit,
                () -> setWorld("deductNegativeExperience", !world.deductNegativeExperience())));
            int[] limits = {0, 500, 1_000, 2_500, 5_000, 10_000, 25_000, 50_000, 100_000};
            entries.add(Entry.choice("settings.mchjong.max_experience_change", Component.literal(Integer.toString(world.maxExperienceChange())),
                java.util.Arrays.stream(limits).mapToObj(limit -> (Component) Component.literal(Integer.toString(limit))).toList(),
                java.util.stream.IntStream.range(0, limits.length).filter(i -> limits[i] == world.maxExperienceChange()).findFirst().orElse(-1),
                edit, index -> setWorldValue("maxExperienceChange", Integer.toString(limits[index]))));
            entries.add(Entry.toggle("settings.mchjong.replays_enabled", world.replaysEnabled(), edit,
                () -> setWorld("replaysEnabled", !world.replaysEnabled())));
            entries.add(Entry.toggle("settings.mchjong.allow_bots", world.allowBots(), edit,
                () -> setWorld("allowBots", !world.allowBots())));
            entries.add(Entry.toggle("settings.mchjong.allow_companion_players", world.allowCompanionPlayers(), edit,
                () -> setWorld("allowCompanionPlayers", !world.allowCompanionPlayers())));
            entries.add(Entry.toggle("settings.mchjong.allow_custom_rules", world.allowCustomRules(), edit,
                () -> setWorld("allowCustomRules", !world.allowCustomRules())));
            var presets = top.skyeyefast.mchjong.engine.RiichiPreset.values();
            var presetNames = new ArrayList<Component>();
            presetNames.add(Component.translatable("settings.mchjong.none"));
            for (var preset : presets) presetNames.add(Component.translatable(preset.translationKey()));
            int forced = world.forcedPreset() == null ? 0 : world.forcedPreset().ordinal() + 1;
            entries.add(Entry.choice("settings.mchjong.forced_preset", presetNames.get(forced), presetNames, forced, edit,
                index -> setWorldValue("forcedPreset", index == 0 ? "none" : presets[index - 1].name().toLowerCase(java.util.Locale.ROOT))));
        } else if (tab == 1) {
            for (var option : RoomLobby.options(this, pos, room))
                entries.add(new Entry(option.label(), option.value(), option.checked(), option.enabled(), option.description(),
                    option.action(), option.choices(), option.selected(), option.choose()));
        } else {
            entries.add(new Entry(Component.translatable("settings.mchjong.title"), true,
                () -> minecraft.gui.setScreen(new TableSettingsScreen(this))));
            entries.add(new Entry(Component.translatable("settings.mchjong.personal_presets"), true,
                () -> minecraft.gui.setScreen(new PersonalPresetsScreen(this))));
            entries.add(new Entry(Component.translatable("controls.keybinds"), true,
                () -> minecraft.gui.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(this, minecraft.options))));
        }
        layout = SettingsLayout.of(width, height, scopes.length * 24, entries.size() * ROW_STEP);
        int span = layout.bodyWidth(), left = layout.bodyLeft();
        for (int i = 0; i < scopes.length; i++) {
            int index = i;
            addKeyedWidget("scope:" + index, MahjongButton.create(Component.translatable("settings.mchjong.scope." + scopes[i]), ignored -> {
                tab = index; page = 0; rebuildWidgets();
            }).bounds(layout.left(), layout.contentTop() + i * 24, layout.rail(), 22).build().navigation().selected(tab == i));
        }
        int listTop = layout.contentTop();
        int rows = MahjongUi.fittingRows(layout.footer() - listTop, ROW_HEIGHT, ROW_STEP);
        if (entries.size() > rows)
            rows = MahjongUi.fittingRows(layout.paging() - listTop, ROW_HEIGHT, ROW_STEP);
        pages = Math.max(1, (entries.size() + rows - 1) / rows);
        page = Math.clamp(page, 0, pages - 1);
        for (int row = 0; row < rows && page * rows + row < entries.size(); row++) {
            var entry = entries.get(page * rows + row);
            var button = MahjongButton.create(entry.message(), pressed -> {
                    if (entry.choose() == null) entry.action().run();
                    else MahjongDropdown.open(this, (MahjongButton) pressed, entry.label(), entry.choices(), entry.selected(),
                        entry.choose(), index -> null);
                })
                .bounds(left, listTop + row * ROW_STEP, span, ROW_HEIGHT).build().option(entry.label(), entry.value());
            if (entry.choose() != null) button.dropdown();
            if (entry.checked() != null) button.checked(entry.checked());
            button.active = entry.enabled();
            Component help = tab == 0 && !canEditWorld() ? Component.translatable("settings.mchjong.world_locked")
                : entry.label().getString().equals(Component.translatable("settings.mchjong.convenience_hints").getString())
                    ? entry.message().copy().append("\n").append(Component.translatable("settings.mchjong.convenience_hints_help"))
                    : tab == 0 && entry.label().getString().equals(Component.translatable("settings.mchjong.spectator_hand_visibility.label").getString())
                        ? entry.message().copy().append("\n").append(Component.translatable("settings.mchjong.spectator_hand_visibility.help"))
                        : entry.description() == null ? null : entry.message().copy().append("\n").append(entry.description());
            if (help != null) button.setTooltip(Tooltip.create(help));
            var label = entry.label().getContents();
            addKeyedWidget("entry:" + tab + ":" + (label instanceof net.minecraft.network.chat.contents.TranslatableContents translated
                ? translated.getKey() : entry.label().getString()), button);
        }
        if (pages > 1) {
            var previous = addKeyedWidget("previous", MahjongButton.create(Component.literal("<"), ignored -> { page--; rebuildWidgets(); })
                .bounds(left, layout.paging(), 30, 20).build().navigation());
            previous.active = page > 0;
            var next = addKeyedWidget("next", MahjongButton.create(Component.literal(">"), ignored -> { page++; rebuildWidgets(); })
                .bounds(left + span - 30, layout.paging(), 30, 20).build().navigation());
            next.active = page + 1 < pages;
        }
        addKeyedWidget("done", MahjongButton.create(Component.translatable("gui.done"), ignored -> onClose())
            .bounds(left + span - Math.min(120, span), layout.footer(), Math.min(120, span), 20).build().primary());
    }

    private boolean canEditWorld() {
        if (minecraft.getConnection() == null) return false;
        var connection = minecraft.getConnection();
        var parsed = connection.commandSuggestions().parse("mchjong world", connection.getSuggestionsProvider()).parseResults();
        return !parsed.getReader().canRead() && parsed.getContext().getNodes().size() == 2;
    }

    private void setWorld(String setting, boolean enabled) {
        setWorldValue(setting, Boolean.toString(enabled));
    }

    private void setWorldValue(String setting, String value) {
        if (canEditWorld()) minecraft.getConnection().sendCommand("mchjong world " + setting + " " + value);
    }

    @Override public void tick() {
        var room = table() == null ? null : table().clientRoom();
        if (room == null) { onClose(); return; }
        if (revision != room.revision() || !java.util.Objects.equals(policy, table().clientWorldPolicy())) rebuildWidgets();
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics) {
        if (layout == null) return;
        layout.paint(graphics, font, title);
        if (pages > 1) graphics.centeredText(font, (page + 1) + " / " + pages,
            layout.bodyLeft() + layout.bodyWidth() / 2, layout.paging() + 6, MahjongUi.MUTED);
        super.extractRenderState(graphics);
    }
    @Override public void onClose() { minecraft.gui.setScreen(minecraft.level == null ? null : parent); }
}
