package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RedFives;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.RiichiRoomSettings;
import top.skyeyefast.mchjong.engine.RiichiRuleOption;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.RoomSeating;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.RiichiTablePayloads;
import top.skyeyefast.mchjong.network.TableRulesPayload;
import top.skyeyefast.mchjong.world.WorldSettings;

/** Rule draft retained across categories and child screens for Riichi mahjong tables. */
final class RiichiRulesScreen extends AbstractRulesScreen<RiichiRules> {
    private enum Category {
        BASIC, POINTS, SCORING, FLOW, CALLS, PAYMENTS, WASHIZU;

        String key() { return "rules.mchjong.group." + name().toLowerCase(Locale.ROOT); }

        boolean contains(RiichiRuleOption option) {
            boolean basic = option == RiichiRuleOption.KUITAN || option == RiichiRuleOption.RED_FIVES
                || option == RiichiRuleOption.MIN_HAN || option == RiichiRuleOption.MATCH_LENGTH;
            if (basic) return this == BASIC;
            return switch (option.group()) {
                case POINTS, UMA -> this == POINTS;
                case SCORING -> this == SCORING;
                case FLOW -> this == FLOW;
                case CALLS -> this == CALLS;
                case PAYMENTS -> this == PAYMENTS;
                case WASHIZU -> this == WASHIZU;
            };
        }
    }

    private final Map<RiichiRuleOption, String> numbers = new EnumMap<>(RiichiRuleOption.class);

    RiichiRulesScreen(Screen parent, BlockPos pos, TableRoomView room, RiichiRoomSettings settings) {
        super(text("rules.mchjong.title"), parent, pos);
        setBaseline(room, settings.rules());
    }

    private static Component text(String key, Object... args) { return Component.translatable(key, args); }

    @Override MahjongVariant variant() { return MahjongVariant.RIICHI; }

    @Override protected RiichiRules confirmedRules() {
        var settings = RiichiClientDefinition.settings(table());
        return settings == null ? null : settings.rules();
    }

    @Override protected void onReload() { numbers.clear(); }

    private List<Category> visibleCategories() {
        return Arrays.stream(Category.values())
            .filter(group -> draft == null ? group != Category.WASHIZU
                : Arrays.stream(RiichiRuleOption.values()).anyMatch(option -> group.contains(option) && option.visible(draft)))
            .toList();
    }

    @Override protected List<Component> categories() {
        return visibleCategories().stream().map(value -> (Component) Component.translatable(value.key())).toList();
    }

    private WorldSettings.Policy worldPolicy() {
        var table = table();
        return table == null ? null : table.clientWorldPolicy();
    }

    private boolean canSupplyReds(boolean sanma, RedFives reds) {
        var table = table();
        return table != null && (table.clientRedOptions() & 1 << ((sanma ? 3 : 0) + reds.ordinal())) != 0;
    }

    private boolean canSupplyRules(RiichiRules proposal) {
        return proposal.preset() == RiichiPreset.WASHIZU || canSupplyReds(proposal.sanma(), proposal.redFives());
    }

    private Component customReason(TableRoomView room) {
        var reason = editReason(room);
        return reason != null ? reason : worldPolicy() == null || !worldPolicy().allowCustomRules()
            ? text("rules.mchjong.custom_locked") : null;
    }

    private Component optionReason(RiichiRuleOption option) {
        var room = room();
        return draft.preset().adjustable(option) ? editReason(room) : customReason(room);
    }

    private Component countReason(int count) {
        var room = room();
        var reason = editReason(room);
        if (reason != null) return reason;
        if (count == draft.players()) return null;
        if (room.seating() != RoomSeating.Stage.GATHERING) return text("rules.mchjong.count_stage_locked");
        if (count == 3 && room.seats().size() == 4 && room.seats().get(3).participant().id() != null) {
            return text("rules.mchjong.count_occupied");
        }
        return null;
    }

    private RiichiRules suppliable(RiichiRules rules) {
        if (canSupplyRules(rules)) return rules;
        var preset = rules.preset();
        for (var reds : new RedFives[]{preset.defaultRedFives(), RedFives.THREE, RedFives.FOUR, RedFives.NONE}) {
            if (preset.allows(reds) && canSupplyReds(rules.sanma(), reds)) {
                return rules.with(RiichiRuleOption.RED_FIVES, reds.ordinal());
            }
        }
        return rules;
    }

    /** The draft switched to another preset, with a red-five setting the table can supply when the carried one is not. */
    private RiichiRules proposal(RiichiPreset preset) {
        return preset == draft.preset() ? draft : suppliable(draft.withPreset(preset));
    }

    private Component rulesReason(RiichiRules proposal) {
        var reason = countReason(proposal.players());
        if (reason != null) return reason;
        var world = worldPolicy();
        if (world == null || world.forcedPreset() != null && world.forcedPreset() != proposal.preset()) {
            return text("rules.mchjong.forced_preset");
        }
        return canSupplyRules(proposal) ? null : text("rules.mchjong.insufficient_reds");
    }

    private Component presetReason(RiichiPreset preset) {
        return rulesReason(proposal(preset));
    }

    @Override protected boolean invalid() {
        for (var entry : numbers.entrySet()) {
            if (!entry.getKey().visible(draft)) continue;
            try {
                if (!entry.getKey().valid(Integer.parseInt(entry.getValue()))) return true;
            } catch (NumberFormatException failure) {
                return true;
            }
        }
        return false;
    }

    private boolean allowedByWorld() {
        var world = worldPolicy();
        return world != null && (world.forcedPreset() == null || world.forcedPreset() == draft.preset())
            && (world.allowCustomRules() || !draft.custom());
    }

    @Override protected boolean canApply(TableRoomView room) {
        return allowedByWorld() && !invalid() && rulesReason(draft) == null;
    }

    @Override protected Component extraNotice(TableRoomView room) {
        if (!allowedByWorld()) return text("rules.mchjong.custom_locked");
        if (!canSupplyRules(draft)) return text("rules.mchjong.insufficient_reds");
        return null;
    }

    private Component presetName() {
        var name = text(draft.preset().presetKey());
        return draft.custom() ? text("rules.mchjong.custom_preset", name) : name;
    }

    private void choosePreset(MahjongButton anchor, int count) {
        var presets = Arrays.stream(RiichiPreset.values()).filter(p -> p.players() == count).toList();
        MahjongDropdown.open(this, anchor, text("rules.mchjong.choose_preset"),
            presets.stream().map(p -> text(p.presetKey())).toList(), presets.indexOf(draft.preset()),
            index -> selectPreset(presets.get(index)), index -> presetReason(presets.get(index)));
    }

    private void selectPreset(RiichiPreset preset) {
        if (preset == draft.preset() || presetReason(preset) != null) return;
        draft = proposal(preset);
        numbers.keySet().removeIf(option -> !preset.adjustable(option));
        rejected = false;
    }

    private void chooseCount(MahjongButton anchor, int count) {
        if (count == draft.players() || countReason(count) != null) return;
        var corresponding = Arrays.stream(RiichiPreset.values()).filter(p -> p.players() == count
            && p.presetKey().equals(draft.preset().presetKey())).findFirst();
        if (corresponding.isPresent() && presetReason(corresponding.get()) == null) {
            selectPreset(corresponding.get());
            rebuildWidgets();
        } else {
            choosePreset(anchor, count);
        }
    }

    private Component countAvailability(int count) {
        var reason = countReason(count);
        if (reason != null || count == draft.players()) return reason;
        var presets = Arrays.stream(RiichiPreset.values()).filter(p -> p.players() == count).toList();
        var family = presets.stream().filter(p -> p.presetKey().equals(draft.preset().presetKey())).findFirst();
        if (family.isPresent() && presetReason(family.get()) == null) return null;
        return presets.stream().anyMatch(p -> presetReason(p) == null) ? null : presetReason(family.orElse(presets.getFirst()));
    }

    @Override protected Section buildContent() {
        var visible = visibleCategories();
        if (category >= visible.size()) category = 0;
        var group = visible.get(category);
        var rows = new ArrayList<IntConsumer>();
        var checks = new ArrayList<CheckItem>();
        var trailing = new ArrayList<IntConsumer>();
        if (group == Category.BASIC) {
            rows.add(this::playerRow);
            rows.add(y -> {
                var label = text("rules.mchjong.preset", presetName());
                var button = addKeyedWidget("preset", MahjongButton.create(label, pressed -> choosePreset((MahjongButton) pressed, draft.players()))
                    .bounds(layout.bodyLeft(), y, layout.bodyWidth(), 20).build().dropdown());
                bind(button, () -> null, text("rules.mchjong.preset_help"));
            });
        }
        if (group == Category.SCORING) {
            rows.add(y -> addKeyedWidget("yaku_selection", MahjongButton.create(ClientYakuSets.selectionLabel(draft.yakuSelection()), ignored ->
                minecraft.gui.setScreen(new YakuSelectionScreen(this, draft.yakuSelection(), set -> {
                    draft = draft.withYakuSelection(set);
                    rejected = false;
                }, () -> customReason(room()) == null, !draft.sanma())))
                .bounds(layout.bodyLeft(), y, layout.bodyWidth(), 20).build()));
        }
        for (var option : RiichiRuleOption.values()) {
            if (!group.contains(option) || !option.visible(draft)) continue;
            if (option.toggle()) checks.add(optionCheck(option));
            else if (option.group() == RiichiRuleOption.Group.UMA) trailing.add(y -> optionRow(option, y));
            else rows.add(y -> optionRow(option, y));
        }
        if (group == Category.BASIC) {
            trailing.add(y -> {
                var reset = addKeyedWidget("restore_defaults", MahjongButton.create(text("rules.mchjong.restore_defaults"), ignored -> {
                    draft = suppliable(draft.preset().config());
                    numbers.clear();
                    rejected = false;
                    rebuildWidgets();
                }).bounds(layout.bodyLeft(), y, layout.bodyWidth(), 20).build());
                bind(reset, () -> {
                    var reason = editReason(room());
                    return reason != null ? reason : rulesReason(suppliable(draft.preset().config()));
                }, null);
            });
            trailing.add(y -> addKeyedWidget("templates", MahjongButton.create(text("rules.mchjong.templates"), ignored ->
                minecraft.gui.setScreen(new RuleTemplatesScreen<>(this, MahjongVariant.RIICHI, RiichiRules.class, () -> draft,
                    loaded -> {
                        draft = loaded;
                        numbers.clear();
                        rejected = false;
                    },
                    loaded -> {
                        var rulesProblem = rulesReason(loaded);
                        if (rulesProblem != null) return rulesProblem;
                        return loaded.custom() ? customReason(room()) : editReason(room());
                    })))
                .bounds(layout.bodyLeft(), y, layout.bodyWidth(), 20).build()));
        }
        return new Section(rows, checks, trailing);
    }

    private void playerRow(int y) {
        int left = layout.bodyLeft();
        int span = layout.bodyWidth();
        int caption = span / 3;
        int cell = (span - caption - 4) / 2;
        addLabel(text("rules.mchjong.players"), text("rules.mchjong.players"), left, y + 6, caption - 4);
        for (int i = 0; i < 2; i++) {
            int count = 4 - i;
            var button = addKeyedWidget("players:" + count, MahjongButton.create(text("ui.mchjong.players." + count),
                pressed -> chooseCount((MahjongButton) pressed, count))
                .bounds(left + caption + i * (cell + 4), y, cell, 20).build().selected(count == draft.players()));
            bind(button, () -> countAvailability(count), null);
        }
    }

    private static Component optionLabel(RiichiRuleOption option) {
        return option.floatingPlayers() < 0 ? Component.translatable(option.translationKey(), option.placementRank())
            : Component.translatable(option.translationKey(), option.floatingPlayers(), option.placementRank());
    }

    private static Component optionDescription(RiichiRuleOption option) {
        return option.floatingPlayers() < 0 ? Component.translatable(option.descriptionKey(), option.placementRank())
            : Component.translatable(option.descriptionKey(), option.floatingPlayers(), option.placementRank());
    }

    private CheckItem optionCheck(RiichiRuleOption option) {
        var label = optionLabel(option);
        var description = optionDescription(option);
        return new CheckItem("option:" + option.name(), label, draft.enabled(option),
            () -> optionReason(option), description, () -> {
                draft = draft.with(option, (draft.get(option) + 1) % (option.max() + 1));
                rejected = false;
            }, (x, y) -> RuleHelp.checkSetting(this, option, label, description, x, y));
    }

    private void optionRow(RiichiRuleOption option, int y) {
        int left = layout.bodyLeft();
        int span = layout.bodyWidth();
        int optionSpan = span - 24;
        var label = optionLabel(option);
        var description = optionDescription(option);
        if (option == RiichiRuleOption.RED_FIVES) {
            int caption = Math.min(92, optionSpan / 4);
            int choiceWidth = (optionSpan - caption - 8) / 3;
            addLabel(label, description, left, y + 6, caption - 4);
            for (var reds : RedFives.values()) {
                var captionText = Component.translatable(reds.translationKey());
                var choice = addKeyedWidget("option:" + option.name() + ":" + reds.name(), MahjongButton.create(captionText, ignored -> {
                    if (draft.preset() == RiichiPreset.WASHIZU || canSupplyReds(draft.sanma(), reds)) {
                        draft = draft.with(option, reds.ordinal());
                        rejected = false;
                        rebuildWidgets();
                    }
                }).bounds(left + caption + reds.ordinal() * (choiceWidth + 4), y, choiceWidth, 20)
                    .build().selected(draft.redFives() == reds));
                bind(choice, () -> optionReason(option) != null ? optionReason(option)
                    : draft.preset() == RiichiPreset.WASHIZU || canSupplyReds(draft.sanma(), reds) ? null
                        : text("rules.mchjong.insufficient_reds"),
                    text("rules.mchjong.red_composition", draft.sanma() ? 0 : reds.count(0), reds.count(1), reds.count(2)));
            }
        } else if (!option.choices().isEmpty()) {
            var choices = option.choices();
            int caption = Math.min(92, optionSpan / 4);
            int choiceWidth = (optionSpan - caption - (choices.size() - 1) * 4) / choices.size();
            addLabel(label, description, left, y + 6, caption - 4);
            for (int index = 0; index < choices.size(); index++) {
                int value = choices.get(index);
                var captionText = Component.translatable(option.translationKey() + "." + value);
                bind(addKeyedWidget("option:" + option.name() + ":" + value, MahjongButton.create(captionText, ignored -> {
                    draft = draft.with(option, value);
                    rejected = false;
                    rebuildWidgets();
                }).bounds(left + caption + index * (choiceWidth + 4), y, choiceWidth, 20)
                    .tooltip(Tooltip.create(Component.translatable("settings.mchjong.toggle", label, captionText)))
                    .build().selected(draft.get(option) == value)), () -> optionReason(option), description);
            }
        } else {
            int captionWidth = Math.max(36, optionSpan / 2);
            addLabel(label, description, left, y + 6, captionWidth - 4);
            var field = new MahjongEditBox(font, left + captionWidth, y, optionSpan - captionWidth, 20, label);
            field.setMaxLength(8);
            field.setFilter(value -> value.matches("-?[0-9]*"));
            field.setValue(numbers.getOrDefault(option, Integer.toString(draft.get(option))));
            var rangeTip = text("rules.mchjong.range", label, option.min(), option.max(), option.step());
            field.setTooltip(Tooltip.create(rangeTip));
            field.setResponder(value -> {
                numbers.put(option, value);
                try {
                    int number = Integer.parseInt(value);
                    if (option.valid(number)) draft = draft.with(option, number);
                } catch (NumberFormatException ignored) { /* Incomplete edits stay in the draft field. */ }
                rejected = false;
            });
            bind(addKeyedWidget("option:" + option.name(), field), () -> optionReason(option), rangeTip);
        }
        addKeyedWidget("help:option:" + option.name(), RuleHelp.setting(this, option, label, description, left + span - 20, y));
    }

    @Override protected void sendRules(RiichiRules proposed) {
        minecraft.getConnection().send(PayloadPackets.serverbound(
            new TableRulesPayload(pos, baseline.tableId(), baseline.incarnation(), baseline.decision(),
                new RiichiTablePayloads.Rules(proposed))));
    }
}
