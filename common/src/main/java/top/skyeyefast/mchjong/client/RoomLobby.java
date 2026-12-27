package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.ExternalBot;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.PlayerPresence;
import top.skyeyefast.mchjong.engine.RoomAction;
import top.skyeyefast.mchjong.engine.RoomSeating;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.network.TableSessionControlPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** One preparation flow for every rule, with independent variant navigation and a single next step. */
public final class RoomLobby {
    /**
     * The view of the last lobby shown. Changing the variant replaces the lobby screen, and the next lobby of the same
     * table continues from this view.
     */
    private record View(BlockPos pos, int tab, int variantScroll) {}
    private static View lastView;

    private final Screen parent;
    private final BlockPos pos;
    private final Runnable rebuild;
    private final MahjongDropdown dropdown;
    private final Map<Integer, MahjongButton> botButtons = new HashMap<>();
    private int tab;
    private int page;
    private int optionPages = 1;
    private MahjongButton previousOptionPage, nextOptionPage;
    private int variantScroll;
    private MahjongVariant selectedVariant;
    private TableRoomView builtRoom;
    private List<ExternalBot> builtBots = List.of();
    private boolean pending;
    private Layout layout;
    private ScrollingButtonList variantList;

    /**
     * A room settings row. A non-null {@code choose} makes it a dropdown instead of running {@code action}.
     *
     * @param choices the dropdown labels in display order, or an empty list for a link or switch
     * @param selected the index to check, or -1 to show no check mark
     * @param choose receives the zero-based index when the player activates an enabled choice, including the current
     *     choice if selected again; null for a link or switch
     */
    @VariantApi
    public record Option(Component label, Component value, Boolean checked, boolean enabled, Component description, Runnable action,
                         List<Component> choices, int selected, IntConsumer choose) {
        public Option(Component label, Component value, Boolean checked, boolean enabled, Component description, Runnable action) {
            this(label, value, checked, enabled, description, action, List.of(), -1, null);
        }

        /**
         * Creates a dropdown row whose value is the label at {@code selected}, which must be a valid index into
         * {@code choices}. The callback receives the index the player activates in the open dropdown.
         */
        public static Option choice(Component label, List<Component> choices, int selected, boolean enabled, Component description,
                                    IntConsumer choose) {
            var labels = List.copyOf(choices);
            return new Option(label, labels.get(selected), null, enabled, description, null, labels, selected, Objects.requireNonNull(choose));
        }

        Component message() {
            return value.getString().equals("›") ? label : Component.translatable("settings.mchjong.toggle", label,
                checked == null ? value : Component.translatable(checked ? "options.on" : "options.off"));
        }
        MahjongButton button(int x, int y, int width, MahjongButton.OnPress press) {
            var button = MahjongButton.create(message(), press).bounds(x, y, width, Layout.OPTION_HEIGHT).build().option(label, value);
            if (choose != null) button.dropdown();
            if (checked != null) button.checked(checked);
            if (description != null) button.setTooltip(Tooltip.create(message().copy().append("\n").append(description)));
            button.active = enabled;
            return button;
        }
    }

    /**
     * The lobby fills the window with one wooden panel: title and toolbar on top, the rules and the links in the left
     * column, the roster or the match settings on the right, and the primary action at the bottom right.
     */
    private record Layout(int width, int height) {
        static final int GAP = 4, LINK = 22;
        static final int OPTION_HEIGHT = 20, OPTION_STEP = OPTION_HEIGHT + 2;
        int left() { return MahjongUi.PANEL_CONTENT_MARGIN; }
        int right() { return width - left(); }
        int top() { return MahjongUi.PANEL_CONTENT_MARGIN; }
        int bottom() { return height - top(); }
        int contentTop() { return top() + 31; }
        /** Top of the footer buttons. */
        int footer() { return bottom() - 24; }
        int sidebarWidth() { return Math.clamp((right() - left()) * 4 / 15, 96, 150); }
        /** The links sit at the bottom of the left column inside a groove; the rule list takes the space above them. */
        int linksTop() { return bottom() - 4 * LINK - 2; }
        int bodyLeft() { return left() + sidebarWidth() + 10; }
        int bodyWidth() { return right() - bodyLeft(); }
        int bodyBottom() { return footer() - 6; }
        int optionNavigation() { return bodyBottom() - OPTION_HEIGHT; }
        int optionRows(int count) {
            int unpaged = optionsBefore(bodyBottom());
            return count <= unpaged ? unpaged : optionsBefore(optionNavigation() - GAP);
        }
        private int optionsBefore(int bottom) {
            return MahjongUi.fittingRows(bottom - contentTop(), OPTION_HEIGHT, OPTION_STEP);
        }
        int rowHeight(int seats) {
            return Math.clamp((bodyBottom() - contentTop() - (seats - 1) * GAP) / Math.max(1, seats), 20, 42);
        }
        int rowTop(int seats, int seat) { return contentTop() + seat * (rowHeight(seats) + GAP); }
    }

    private static final String[] WINDS = {"east", "south", "west", "north"};

    /** When the roster was last shown, for its staggered entrance. */
    private long opened = net.minecraft.util.Util.getMillis();
    /** Width of the three equal toolbar buttons at the top right, which the title must not overlap. */
    private int toolbarWidth = 58;

    RoomLobby(Screen parent, BlockPos pos, Runnable rebuild) {
        this.parent = parent;
        this.pos = pos;
        this.rebuild = rebuild;
        dropdown = new MahjongDropdown(parent, Component.translatable("room.mchjong.choose_bot"), () -> {});
        if (lastView != null && lastView.pos().equals(pos)) {
            tab = lastView.tab();
            variantScroll = lastView.variantScroll();
        }
    }

    private void remember() { lastView = new View(pos, tab, variantScroll); }

    boolean receivedView() {
        pending = false;
        // Periodic snapshots can repeat the same room. Do not interrupt a choice unless its source changed.
        if (dropdown.visible && current(builtRoom)) return false;
        dropdown.dismiss();
        return true;
    }

    private boolean current(TableRoomView room) {
        var table = table();
        return table != null && room.equals(table.clientRoom()) && builtBots.equals(RoomMembers.externalBots(table));
    }

    MahjongDropdown dropdown() { return dropdown; }

    int clearBotControls() {
        dropdown.dismiss();
        int focusedSeat = -1;
        for (var entry : botButtons.entrySet()) {
            if (entry.getValue() == parent.getFocused()) {
                focusedSeat = entry.getKey();
                parent.clearFocus();
                break;
            }
        }
        botButtons.clear();
        return focusedSeat;
    }

    boolean mouseClicked(MouseButtonEvent event, boolean doubleClick, BooleanSupplier lobbyClick) {
        if (dropdown.mouseClicked(event, doubleClick)) return true;
        var oldPrevious = previousOptionPage;
        var oldNext = nextOptionPage;
        boolean handled = lobbyClick.getAsBoolean();
        // Vanilla focuses the clicked button after its callback opens a menu or rebuilds the controls.
        if (dropdown.visible) parent.setFocused(dropdown);
        else if (handled && parent.getFocused() != null) {
            if (parent.getFocused() == oldPrevious && oldPrevious != previousOptionPage) restoreOptionPageFocus(true);
            else if (parent.getFocused() == oldNext && oldNext != nextOptionPage) restoreOptionPageFocus(false);
        }
        return handled;
    }

    boolean scrollVariants(double x, double y, double horizontal, double vertical) {
        return variantList != null && variantList.mouseScrolled(x, y, horizontal, vertical);
    }

    private void restoreOptionPageFocus(boolean previous) {
        var preferred = previous ? previousOptionPage : nextOptionPage;
        var fallback = previous ? nextOptionPage : previousOptionPage;
        parent.setFocused(preferred != null && preferred.active ? preferred : fallback != null && fallback.active ? fallback : null);
    }

    private MahjongTableBlockEntity table() {
        var client = Minecraft.getInstance();
        return client.level != null && client.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table ? table : null;
    }

    List<AbstractWidget> build(TableRoomView room, int width, int height) {
        int focusedBotSeat = clearBotControls();
        var focused = parent.getFocused();
        boolean focusedPreviousPage = focused != null && focused == previousOptionPage;
        boolean focusedNextPage = focused != null && focused == nextOptionPage;
        previousOptionPage = nextOptionPage = null;
        layout = new Layout(width, height);
        optionPages = 1;
        if (builtRoom == null || builtRoom.revision() != room.revision()) pending = false;
        builtRoom = room;
        builtBots = RoomMembers.externalBots(table());
        var buttons = new ArrayList<AbstractWidget>();
        var client = Minecraft.getInstance();
        if (room.exitVote() != null) {
            if (focusedPreviousPage || focusedNextPage) parent.clearFocus();
            return new ArrayList<>(TableExitControls.voteButtons(pos, room, width, height));
        }
        int top = layout.top(), left = layout.left(), side = layout.sidebarWidth();
        Component[] tools = {Component.translatable("settings.mchjong.scopes"), Component.translatable("action.mchjong.leave_room"),
            Component.translatable("room.mchjong.dissolve")};
        int widest = 0;
        for (var tool : tools) widest = Math.max(widest, client.font.width(tool) + 20);
        toolbarWidth = Math.clamp(widest, 56, Math.max(56, (layout.right() - left) / 6));
        int toolbarLeft = layout.right() - 3 * toolbarWidth - 10;
        buttons.add(RoomLobbyControls.button(tools[0], toolbarLeft, top, toolbarWidth, 22,
            () -> client.setScreen(new TableOptionsScreen(parent, pos))));
        int leave = RoomLobbyControls.find(room, RoomAction.Type.LEAVE_ROOM, List.of());
        var leaveButton = RoomLobbyControls.button(tools[1], toolbarLeft + toolbarWidth + 5, top, toolbarWidth, 22, () -> send(room, leave))
            .shortCaption(Component.translatable("action.mchjong.leave_room.short")).danger();
        leaveButton.active = leave >= 0 && !pending;
        buttons.add(leaveButton);
        var close = RoomLobbyControls.button(tools[2], toolbarLeft + 2 * toolbarWidth + 10, top, toolbarWidth, 22,
            () -> TableExitControls.request(parent, pos, room)).shortCaption(Component.translatable("room.mchjong.dissolve.short")).danger();
        close.active = host(room) && !pending;
        buttons.add(close);

        // Left column: the rules stand as tiles, the chosen one face up; the links below are rows of one list.
        var variants = new ArrayList<MahjongButton>();
        var definitions = ClientVariantDefinitions.available();
        for (var definition : definitions) {
            var button = RoomLobbyControls.variantButton(pos, room, definition, 0, 0, side,
                () -> { pending = true; rebuild.run(); }).navigation();
            button.active &= !pending;
            variants.add(button);
        }
        variantList = new ScrollingButtonList(left, layout.contentTop(), side, layout.linksTop() - 8 - layout.contentTop(), 26, 22,
            variants, variantScroll, value -> { variantScroll = value; remember(); });
        if (selectedVariant != room.variant()) variantList.reveal(definitions.indexOf(ClientVariantDefinitions.get(room.variant())));
        selectedVariant = room.variant();
        // Minecraft 26.1.2 sends clicks to the first hovered child, so buttons precede the scrollbar area.
        buttons.addAll(variants);
        buttons.add(variantList);
        int linkX = left + 1, linkY = layout.linksTop() + 1, linkWidth = side - 2, other = 1 - tab;
        var more = Component.literal("›");
        buttons.add(RoomLobbyControls.button(Component.translatable(other == 0 ? "room.mchjong.participants" : "lobby.mchjong.match_settings"),
            linkX, linkY, linkWidth, Layout.LINK, () -> {
                tab = other;
                this.page = 0;
                if (tab == 0) opened = net.minecraft.util.Util.getMillis();
                remember();
                rebuild.run();
            })
            .option(Component.translatable(other == 0 ? "room.mchjong.participants" : "lobby.mchjong.match_settings"), more));
        var invite = RoomLobbyControls.button(Component.translatable("ui.mchjong.invite"), linkX, linkY + Layout.LINK, linkWidth, Layout.LINK,
            () -> client.setScreen(new TableInviteScreen(parent, pos))).option(Component.translatable("ui.mchjong.invite"), more);
        invite.active = room.viewerSeat() >= 0 && room.lobby() && table().clientWorldPolicy().invitationsEnabled();
        buttons.add(invite);
        var replays = RoomLobbyControls.button(Component.translatable("replay.mchjong.title"), linkX, linkY + 2 * Layout.LINK, linkWidth, Layout.LINK,
            () -> ClientReplays.list(0, "", false)).option(Component.translatable("replay.mchjong.title"), more);
        replays.active = table() != null && table().clientWorldPolicy().replaysEnabled();
        buttons.add(replays);
        buttons.add(RoomLobbyControls.button(Component.translatable("profile.mchjong.title"), linkX, linkY + 3 * Layout.LINK, linkWidth, Layout.LINK,
            () -> ClientStatistics.profile("")).option(Component.translatable("profile.mchjong.title"), more));
        int body = layout.bodyLeft(), span = layout.bodyWidth();
        if (tab == 0) buildRoster(buttons, room);
        else {
            var options = options(parent, pos, room);
            int rows = layout.optionRows(options.size());
            optionPages = Math.max(1, Math.ceilDiv(options.size(), rows));
            page = Math.clamp(page, 0, optionPages - 1);
            for (int row = 0; row < rows && page * rows + row < options.size(); row++) {
                var option = options.get(page * rows + row);
                var button = option.button(body, layout.contentTop() + row * Layout.OPTION_STEP, span, anchor -> {
                    if (option.choose() == null) option.action().run();
                    else if (!dropdown.dismiss() && !pending && current(room)) {
                        dropdown.setMessage(option.label());
                        dropdown.open((MahjongButton) anchor, option.choices(), option.selected(), index -> {
                            if (current(room)) option.choose().accept(index);
                        }, index -> null, layout.left(), layout.top(), layout.bottom());
                    }
                });
                button.active &= !pending;
                buttons.add(button);
            }
            if (optionPages > 1) {
                previousOptionPage = RoomLobbyControls.button(Component.literal("‹"), body, layout.optionNavigation(), 24,
                    Layout.OPTION_HEIGHT, () -> { page--; rebuild.run(); });
                previousOptionPage.active = page > 0;
                buttons.add(previousOptionPage);
                nextOptionPage = RoomLobbyControls.button(Component.literal("›"), body + span - 24, layout.optionNavigation(), 24,
                    Layout.OPTION_HEIGHT, () -> { page++; rebuild.run(); });
                nextOptionPage.active = page + 1 < optionPages;
                buttons.add(nextOptionPage);
            }
        }
        buildStage(buttons, room);
        if (botButtons.containsKey(focusedBotSeat)) parent.setFocused(botButtons.get(focusedBotSeat));
        else if (focusedPreviousPage || focusedNextPage) restoreOptionPageFocus(focusedPreviousPage);
        return buttons;
    }

    private float rosterEnter(int seat) {
        return UiMotion.progress(UiMotion.stagger(opened, seat, UiMotion.STAGGER), UiMotion.SLIDE);
    }

    private int rosterBottom(TableRoomView room) {
        int count = room.seats().size();
        int rowsBottom = count == 0 ? layout.bodyBottom() : layout.rowTop(count, count - 1) + layout.rowHeight(count);
        return Math.min(layout.bottom(), Math.max(layout.bodyBottom(), rowsBottom));
    }

    /** A seat control that slides, fades and clips together with its roster row during entrance. */
    private final class RosterButton extends MahjongButton {
        private final int seat;

        RosterButton(int seat, int x, int y, int width, int height, Component message, OnPress action) {
            super(x, y, width, height, message, action);
            this.seat = seat;
        }

        @Override protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            float enter = rosterEnter(seat);
            if (enter >= 1 || layout == null || builtRoom == null) {
                setAlpha(1);
                super.extractContents(graphics, mouseX, mouseY, partialTick);
                return;
            }
            isHovered = false;
            float alpha = UiMotion.alpha(enter);
            if (alpha <= 0.03f) return;
            float offset = UiMotion.slideOffset(enter, 24);
            MahjongUi.scissor(graphics, layout.bodyLeft(), layout.contentTop(), layout.right(), rosterBottom(builtRoom));
            graphics.pose().pushMatrix();
            if (offset > 0) graphics.pose().translate(offset, 0);
            setAlpha(alpha);
            try {
                super.extractContents(graphics, mouseX, mouseY, partialTick);
            } finally {
                setAlpha(1);
                graphics.pose().popMatrix();
                graphics.disableScissor();
            }
        }

        @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            return rosterEnter(seat) >= 1 && super.mouseClicked(event, doubleClick);
        }
    }

    private void buildRoster(List<AbstractWidget> buttons, TableRoomView room) {
        int count = room.seats().size(), rowHeight = layout.rowHeight(count);
        int height = Math.min(22, rowHeight - 6);
        for (int seat = 0; seat < count; seat++) {
            int y = layout.rowTop(count, seat) + (rowHeight - height) / 2;
            int right = layout.right() - 10;
            var participant = room.seats().get(seat).participant();
            var choices = botChoices(room, seat);
            if (!choices.isEmpty() && (participant.id() == null || participant.bot() || room.seats().get(seat).presence() == PlayerPresence.DISCONNECTED)) {
                var label = choices.size() > 1 ? participant.bot() ? botName(room, seat) : Component.translatable("room.mchjong.add_bot")
                    : choices.getFirst().label();
                int botWidth = botWidth();
                var button = new RosterButton(seat, right - botWidth, y, botWidth, height, label, anchor -> {
                    if (choices.size() == 1) send(room, choices.getFirst().action());
                    else chooseBot(room, choices, (MahjongButton) anchor);
                });
                if (choices.size() > 1) button.dropdown();
                button.active = !pending;
                botButtons.put(seat, button);
                buttons.add(button);
            } else if (seat != room.host() && host(room) && participant.id() != null && !participant.bot()) {
                int transfer = RoomLobbyControls.find(room, RoomAction.Type.TRANSFER_HOST, List.of(seat));
                var transferLabel = Component.translatable("room.mchjong.transfer");
                int transferWidth = RoomLobbyControls.buttonWidth(transferLabel, BOT_WIDTH);
                var button = new RosterButton(seat, right - controlsWidth(room, seat), y, transferWidth, height, transferLabel,
                    ignored -> send(room, transfer));
                button.setTooltip(Tooltip.create(Component.translatable("room.mchjong.transfer_host", participant.name())));
                button.active = transfer >= 0 && !pending;
                buttons.add(button);
                int kick = RoomLobbyControls.find(room, RoomAction.Type.KICK, List.of(seat));
                if (kick >= 0) {
                    var removeLabel = Component.translatable("room.mchjong.kick");
                    int removeWidth = RoomLobbyControls.buttonWidth(removeLabel, BOT_WIDTH);
                    var remove = new RosterButton(seat, right - removeWidth, y, removeWidth, height, removeLabel,
                        ignored -> send(room, kick)).danger();
                    remove.setTooltip(Tooltip.create(Component.translatable("room.mchjong.kick_player", participant.name())));
                    remove.active = !pending;
                    buttons.add(remove);
                }
            }
        }
    }

    private static final int BOT_WIDTH = 72;

    /** Every bot button is as wide as the add-bot label and its dropdown triangle, so the buttons line up. */
    private static int botWidth() {
        return RoomLobbyControls.buttonWidth(Component.translatable("room.mchjong.add_bot"), BOT_WIDTH - 16) + 16;
    }

    private int controlsWidth(TableRoomView room, int seat) {
        var state = room.seats().get(seat);
        var player = state.participant();
        if (!botChoices(room, seat).isEmpty() && (player.id() == null || player.bot() || state.presence() == PlayerPresence.DISCONNECTED)) return botWidth();
        if (!host(room) || player.id() == null || player.bot() || seat == room.host()) return 0;
        int width = RoomLobbyControls.buttonWidth(Component.translatable("room.mchjong.transfer"), BOT_WIDTH);
        if (RoomLobbyControls.find(room, RoomAction.Type.KICK, List.of(seat)) >= 0)
            width += 4 + RoomLobbyControls.buttonWidth(Component.translatable("room.mchjong.kick"), BOT_WIDTH);
        return width;
    }

    private void buildStage(List<AbstractWidget> buttons, TableRoomView room) {
        int x = layout.bodyLeft(), y = layout.footer(), span = layout.bodyWidth();
        if (room.seating() == RoomSeating.Stage.DRAWING) {
            int cell = (span - (room.seats().size() - 1) * 4) / room.seats().size();
            for (int slot = 0; slot < room.seats().size(); slot++) {
                int action = RoomLobbyControls.find(room, RoomAction.Type.DRAW_WIND, List.of(slot));
                var button = RoomLobbyControls.button(Component.translatable("room.mchjong.wind_tile", slot + 1), x + slot * (cell + 4), y, cell, 24,
                    () -> send(room, action)).primary();
                button.active = action >= 0 && !pending; buttons.add(button);
            }
            return;
        }
        int action = RoomLobbyControls.find(room, room.seating() == RoomSeating.Stage.GATHERING ? RoomAction.Type.BEGIN_SEATING : RoomAction.Type.READY, List.of());
        String key;
        int fill = room.seating() == RoomSeating.Stage.GATHERING ? RoomLobbyControls.find(room, RoomAction.Type.FILL_BOTS, List.of()) : -1;
        if (room.seating() == RoomSeating.Stage.GATHERING) {
            key = action >= 0 ? room.manual() ? "room.mchjong.start_manual" : "room.mchjong.start_auto"
                : !room.equipmentProblems().isEmpty() ? room.equipmentProblems().getFirst().translationKey()
                : host(room) ? "lobby.mchjong.wait_players" : "room.mchjong.wait_host";
        } else {
            boolean ready = room.viewerSeat() >= 0 && room.seats().get(room.viewerSeat()).participant().ready();
            key = action >= 0 ? ready ? "action.mchjong.unready" : "action.mchjong.ready"
                : !room.equipmentProblems().isEmpty() ? room.equipmentProblems().getFirst().translationKey() : "room.mchjong.take_seats";
        }
        // The primary action sits at the bottom right, with filling the empty seats beside it when that is possible.
        var font = Minecraft.getInstance().font;
        int count = fill >= 0 ? 2 : 1;
        int buttonWidth = Math.min((span - 4) / count, Math.max(170, Math.max(font.width(Component.translatable(key)),
            fill >= 0 ? font.width(Component.translatable("action.mchjong.fill_bots")) : 0) + 40));
        x = layout.right() - count * buttonWidth - (count - 1) * 4;
        if (fill >= 0) {
            var button = RoomLobbyControls.button(Component.translatable("action.mchjong.fill_bots"), x, y, buttonWidth, 24, () -> send(room, fill));
            if (action < 0) button.primary();
            button.active = !pending; buttons.add(button);
            x += buttonWidth + 4;
        }
        span = buttonWidth;
        int index = action;
        boolean help = !room.equipmentProblems().isEmpty();
        var primary = RoomLobbyControls.button(Component.translatable(key), x, y, span, 24, () -> {
            if (help) Minecraft.getInstance().setScreen(new TableHelpScreen(parent, Component.translatable("room.mchjong.equipment.title"),
                () -> table() == null ? List.of() : table().clientRoom().equipmentProblems().stream().map(p -> (Component) Component.translatable(p.translationKey())
                    .append("\n").append(Component.translatable(p.translationKey() + ".description"))).toList()));
            else send(room, index);
        }).primary();
        if (help) {
            var details = Component.empty();
            for (var problem : room.equipmentProblems()) {
                if (!details.getString().isEmpty()) details.append("\n");
                details.append(Component.translatable(problem.translationKey()));
            }
            primary.setTooltip(Tooltip.create(details));
        }
        primary.active = (help || action >= 0) && !pending;
        buttons.add(primary);
    }

    private void send(TableRoomView room, int action) {
        dropdown.dismiss();
        if (pending || action < 0) return;
        pending = true;
        RoomLobbyControls.send(pos, room, action);
        rebuild.run();
    }

    private record BotChoice(Component label, int action) {}

    private List<BotChoice> botChoices(TableRoomView room, int seat) {
        var external = RoomMembers.externalBots(table());
        var difficulties = top.skyeyefast.mchjong.engine.BotDifficulty.values();
        var choices = new ArrayList<BotChoice>();
        for (int index = 0; index < room.actions().size(); index++) {
            var action = room.actions().get(index);
            if (action.type() != RoomAction.Type.SET_BOT && action.type() != RoomAction.Type.REMOVE_BOT
                || action.arguments().getFirst() != seat) continue;
            if (action.type() == RoomAction.Type.SET_BOT) {
                int choice = action.arguments().get(1);
                choices.add(new BotChoice(choice < difficulties.length ? Component.translatable(difficulties[choice].translationKey())
                    : Component.literal(external.get(choice - difficulties.length).name()), index));
            } else if (action.type() == RoomAction.Type.REMOVE_BOT)
                choices.add(new BotChoice(Component.translatable("action.mchjong.remove_bot"), index));
        }
        return choices;
    }

    private void chooseBot(TableRoomView room, List<BotChoice> choices, MahjongButton anchor) {
        if (dropdown.dismiss() || pending || !current(room)) return;
        dropdown.setMessage(Component.translatable("room.mchjong.choose_bot"));
        dropdown.open(anchor, choices.stream().map(BotChoice::label).toList(), -1, index -> {
            if (current(room)) send(room, choices.get(index).action());
            else dropdown.dismiss();
        }, index -> null, layout.left(), layout.top(), layout.bottom());
    }

    private Component botName(TableRoomView room, int seat) {
        return RoomMembers.botName(room, RoomMembers.externalBots(table()), seat);
    }

    @VariantApi
    public static boolean host(TableRoomView room) { return room.viewerSeat() >= 0 && room.viewerSeat() == room.host() && room.exitVote() == null; }

    static List<Option> options(Screen parent, BlockPos pos, TableRoomView room) {
        var client = Minecraft.getInstance();
        var options = new ArrayList<Option>();
        if (client.level == null || !(client.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity table)) return options;
        var state = table.clientState();
        var definition = ClientVariantDefinitions.get(room.variant());
        options.addAll(definition.rulesOptions(parent, table, room));
        if (!room.lobby()) options.add(new Option(Component.translatable("room.mchjong.participants"), Component.literal("›"), null, true, null,
            () -> client.setScreen(new TableParticipantsScreen(parent, pos))));
        if (definition.supportsClock()) {
            var time = state.snapshot().timeControl();
            options.add(new Option(Component.translatable("ui.mchjong.clock_settings"), Component.translatable("lobby.mchjong.clock_summary", time.moveSeconds(), time.reserveSeconds()), null, host(room) && room.lobby(), null,
                () -> client.setScreen(new TableClockScreen(parent, pos, time))));
            if (room.manual()) {
                boolean enabled = room.manualTimeout();
                options.add(new Option(Component.translatable("settings.mchjong.manual_timeout"), Component.empty(), enabled, host(room) && room.lobby(),
                    Component.translatable("settings.mchjong.manual_timeout.description"),
                    () -> TableExitControls.send(pos, room, TableSessionControlPayload.Operation.MANUAL_TIMEOUT, room.decision(), !enabled)));
            }
        }
        if (room.supportsConvenienceHints()) options.add(new Option(Component.translatable("settings.mchjong.convenience_hints"), Component.empty(), room.convenienceHints(), host(room) && room.lobby() && room.allowConvenienceHints(), null,
            () -> TableExitControls.send(pos, room, TableSessionControlPayload.Operation.CONVENIENCE_HINTS, room.decision(), !room.convenienceHints())));
        return options;
    }

    void extractRenderState(GuiGraphicsExtractor graphics, TableRoomView room, int width, int height, int mouseX, int mouseY,
                            float partialTick, Renderable widgets) {
        // The menu captures hover as well as clicks, and is drawn after the lobby's controls.
        int lobbyX = dropdown.visible ? -1 : mouseX, lobbyY = dropdown.visible ? -1 : mouseY;
        paint(graphics, room, width, height, lobbyX, lobbyY);
        widgets.extractRenderState(graphics, lobbyX, lobbyY, partialTick);
        dropdown.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    private void paint(GuiGraphicsExtractor graphics, TableRoomView room, int width, int height, int mouseX, int mouseY) {
        if (layout == null) return;
        var font = Minecraft.getInstance().font;
        var l = layout;
        graphics.fill(0, 0, width, height, MahjongUi.BACKDROP);
        MahjongUi.backdrop(graphics, width, height, width);
        var title = Component.translatable("lobby.mchjong.stage." + room.seating().name().toLowerCase(java.util.Locale.ROOT));
        int titleSpan = l.right() - 3 * toolbarWidth - 20 - l.left();
        int titleWidth = MahjongUi.big(null, font, title, 0, 0, MahjongUi.TEXT, 2, -1);
        var subtitle = subtitle(room);
        if (titleWidth + 10 + font.width(subtitle) <= titleSpan) {
            MahjongUi.big(graphics, font, title, l.left(), l.top() + 2, MahjongUi.TEXT, 2, -1);
            graphics.text(font, subtitle, l.left() + titleWidth + 10, l.top() + 9, MahjongUi.MUTED, true);
        } else {
            MahjongUi.text(graphics, font, title, l.left(), l.top() + 2, titleSpan, MahjongUi.TEXT, false, true);
            MahjongUi.text(graphics, font, subtitle, l.left(), l.top() + 13, titleSpan, MahjongUi.MUTED, false, true);
        }
        MahjongUi.groove(graphics, l.left(), l.linksTop(), l.sidebarWidth(), 4 * Layout.LINK + 2);
        if (tab == 0) {
            int count = room.seats().size(), rowHeight = l.rowHeight(count);
            var table = table();
            var definition = ClientVariantDefinitions.get(room.variant());
            var bots = RoomMembers.externalBots(table);
            MahjongUi.scissor(graphics, l.bodyLeft(), l.contentTop(), l.right(), rosterBottom(room));
            for (int seat = 0; seat < count; seat++) {
                var state = room.seats().get(seat); var player = state.participant();
                var role = table == null ? null : definition.seatRole(table, seat);
                int x = l.bodyLeft(), y = l.rowTop(count, seat), rowWidth = l.bodyWidth();
                float enter = rosterEnter(seat), alpha = UiMotion.alpha(enter);
                if (alpha <= 0.03f) continue;
                float offset = UiMotion.slideOffset(enter, 24);
                graphics.pose().pushMatrix();
                if (offset > 0) graphics.pose().translate(offset, 0);
                boolean viewer = seat == room.viewerSeat(), empty = player.id() == null;
                if (viewer) MahjongUi.ownGroove(graphics, x, y, rowWidth, rowHeight, alpha);
                else MahjongUi.groove(graphics, x, y, rowWidth, rowHeight, alpha);
                boolean tall = rowHeight >= 30;
                int textX = x + 8;
                if (role == null) {
                    if (state.wind() >= 0) {
                        var wind = Component.translatable("wind.mchjong." + WINDS[state.wind()] + ".short");
                        int scale = tall ? 2 : 1;
                        MahjongUi.big(graphics, font, wind, textX + 10, y + (rowHeight - 8 * scale) / 2,
                            MahjongUi.fade(state.wind() == 0 ? MahjongUi.SEAL : MahjongUi.TEXT, alpha), scale, 0);
                    }
                    textX += 28;
                }
                int textRight = x + rowWidth - 10 - controlsWidth(room, seat) - 8;
                int face = Math.clamp(rowHeight - 12, 8, 30);
                int faceY = y + (rowHeight - face) / 2;
                if (!empty) {
                    PlayerPortrait.draw(graphics, player, textX, faceY, face, alpha);
                }
                textX += face + 10;
                var name = RoomMembers.name(room, seat);
                boolean away = !empty && state.presence() == PlayerPresence.DISCONNECTED;
                int nameY = tall ? y + rowHeight / 2 - 11 : y + (rowHeight - 8) / 2;
                int nameWidth = Math.min(textRight - textX, font.width(name));
                MahjongUi.text(graphics, font, name, textX, nameY, nameWidth,
                    MahjongUi.fade(empty ? MahjongUi.MUTED : MahjongUi.TEXT, alpha), false, true);
                int wordX = tall ? textX : textX + nameWidth + 10, wordY = tall ? y + rowHeight / 2 + 3 : nameY;
                if (role != null) {
                    int roleWidth = Math.max(0, Math.min(textRight - wordX, font.width(role)));
                    if (roleWidth > 0) {
                        MahjongUi.text(graphics, font, role, wordX, wordY, roleWidth, MahjongUi.fade(MahjongUi.TEXT, alpha), false, true);
                        wordX += roleWidth + 10;
                    }
                }
                if (!empty) {
                    // Status words stand on their own in their colors: host, kind or presence, then readiness.
                    if (seat == room.host()) wordX = word(graphics, font, Component.translatable("room.mchjong.host.short"), wordX, wordY, textRight, MahjongUi.fade(MahjongUi.ACCENT, alpha));
                    Component kind = player.entityBot() ? Component.translatable("room.mchjong.maid")
                        : player.bot() ? Component.literal(Component.translatable("ui.mchjong.bot", "").getString().strip()) : RoomMembers.presence(state.presence());
                    wordX = word(graphics, font, kind, wordX, wordY, textRight, MahjongUi.fade(away ? MahjongUi.NEGATIVE : MahjongUi.MUTED, alpha));
                    // A computer player's difficulty is already the caption of its button when the viewer can change it.
                    if (player.bot() && controlsWidth(room, seat) == 0)
                        wordX = word(graphics, font, RoomMembers.botName(room, bots, seat), wordX, wordY, textRight, MahjongUi.fade(MahjongUi.MUTED, alpha));
                    if (player.ready()) word(graphics, font, Component.translatable("ui.mchjong.ready"), wordX, wordY, textRight, MahjongUi.fade(MahjongUi.POSITIVE, alpha));
                }
                var status = RoomMembers.status(room, bots, seat, role);
                var hover = name.copy();
                if (!empty) hover.append("\n").append(status);
                else if (role != null) hover.append("\n").append(role);
                if (player.id() != null && state.wind() >= 0) {
                    var position = top.skyeyefast.mchjong.world.TableGeometry.stool(pos, state.wind());
                    hover.append("\n").append(role != null
                        ? Component.translatable("room.mchjong.role_position", role, position.getX(), position.getY(), position.getZ())
                        : Component.translatable("room.mchjong.position", RoomMembers.wind(state.wind()), position.getX(), position.getY(), position.getZ()));
                }
                var service = table == null ? null : table.clientBotService();
                String error = service == null || seat >= service.seatErrors().size() ? null : service.seatErrors().get(seat);
                if (error != null) {
                    MahjongUi.text(graphics, font, Component.literal("!"), textRight + 2, y + (rowHeight - 8) / 2, 8, MahjongUi.fade(MahjongUi.NEGATIVE, alpha), false, true);
                    hover.append("\n").append(Component.translatable("bot.mchjong.service." + error));
                }
                graphics.pose().popMatrix();
                if ((!empty || role != null) && mouseX >= x + offset && mouseX < Math.min(l.right(), textRight + offset) && mouseY >= y && mouseY < y + rowHeight)
                    graphics.setTooltipForNextFrame(font, hover, mouseX, mouseY);
            }
            graphics.disableScissor();
        } else if (optionPages > 1) {
            graphics.centeredText(font, (page + 1) + " / " + optionPages, l.bodyLeft() + l.bodyWidth() / 2,
                l.optionNavigation() + (Layout.OPTION_HEIGHT - font.lineHeight) / 2, MahjongUi.MUTED);
        }
        TableExitControls.renderVote(graphics, font, room, width, height);
    }

    /**
     * The rules preset beside the title, with the player count for Riichi, for example "雀魂（四人麻将）". The rule
     * family itself is already the chosen tile of the rule list.
     */
    private Component subtitle(TableRoomView room) {
        var table = table();
        if (table == null) return Component.empty();
        return ClientVariantDefinitions.get(room.variant()).presetSubtitle(parent, table);
    }

    /** Draws a status word when it fits before {@code right} and returns where the next word starts. */
    private static int word(GuiGraphicsExtractor graphics, net.minecraft.client.gui.Font font, Component label, int x, int y, int right, int color) {
        if (label.getString().isEmpty() || x + font.width(label) > right) return x;
        graphics.text(font, label, x, y, color, true);
        return x + font.width(label) + 10;
    }
}
