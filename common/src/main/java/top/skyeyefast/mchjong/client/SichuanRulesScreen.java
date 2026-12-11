package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.SichuanPreset;
import top.skyeyefast.mchjong.engine.SichuanRoomSettings;
import top.skyeyefast.mchjong.engine.SichuanRuleOption;
import top.skyeyefast.mchjong.engine.SichuanRules;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.SichuanTablePayloads;
import top.skyeyefast.mchjong.network.TableRulesPayload;

/** Editable rule screen for Sichuan mahjong tables. */
final class SichuanRulesScreen extends AbstractRulesScreen<SichuanRules> {
    private static final List<Component> CATEGORIES = Arrays.stream(SichuanRuleOption.Group.values())
        .map(group -> (Component) Component.translatable(group.translationKey())).toList();

    private final Map<SichuanRuleOption, String> numbers = new EnumMap<>(SichuanRuleOption.class);
    private SichuanPreset selectedPreset;
    private MahjongButton reset;

    SichuanRulesScreen(Screen parent, BlockPos pos, TableRoomView room, SichuanRoomSettings settings) {
        super(Component.translatable("sichuan.mchjong.rules.title"), parent, pos);
        setBaseline(room, settings.rules());
        selectedPreset = SichuanPreset.match(draft);
    }

    @Override MahjongVariant variant() { return MahjongVariant.SICHUAN; }

    private SichuanRoomSettings settings() { return SichuanClientDefinition.settings(table()); }
    @Override protected SichuanRules confirmedRules() {
        var settings = settings();
        return settings == null ? null : settings.rules();
    }

    @Override protected void onReload() {
        selectedPreset = SichuanPreset.match(draft);
        numbers.clear();
    }

    @Override protected List<Component> categories() { return CATEGORIES; }
    @Override protected int contentHeight(int rowCount) { return 24 + rowCount * 24 + 14; }

    @Override protected Component editReason(TableRoomView room) {
        var reason = baseEditReason(room);
        if (reason != null) return reason;
        var settings = settings();
        return settings == null || !settings.rulesEditable() ? Component.translatable("sichuan.mchjong.rules.locked") : null;
    }

    @Override protected boolean invalid() {
        for (var entry : numbers.entrySet()) {
            try {
                if (!entry.getKey().valid(Integer.parseInt(entry.getValue()))) return true;
            } catch (NumberFormatException failure) {
                return true;
            }
        }
        return false;
    }

    @Override protected List<IntConsumer> buildRows() {
        reset = null;
        var group = SichuanRuleOption.Group.values()[category];
        var rows = new ArrayList<IntConsumer>();
        if (group == SichuanRuleOption.Group.BASIC) {
            rows.add(y -> {
                var matched = SichuanPreset.match(draft);
                var label = Component.translatable("rules.mchjong.preset",
                    Component.translatable(matched == null ? "sichuan.mchjong.rules.custom" : matched.translationKey()));
                addRenderableWidget(MahjongButton.create(label, pressed ->
                    MahjongDropdown.open(this, (MahjongButton) pressed, Component.translatable("rules.mchjong.choose_preset"),
                        Arrays.stream(SichuanPreset.values()).map(value -> (Component) Component.translatable(value.translationKey())).toList(),
                        selectedPreset == null ? -1 : selectedPreset.ordinal(), value -> {
                            var next = SichuanPreset.values()[value];
                            if (next != selectedPreset) {
                                selectedPreset = next;
                                draft = next.config();
                                numbers.clear();
                                rejected = false;
                            }
                        }, value -> editReason(room())))
                    .bounds(layout.bodyLeft(), y, layout.bodyWidth(), 20).build().dropdown());
            });
            rows.add(y -> reset = addRenderableWidget(MahjongButton.create(Component.translatable("rules.mchjong.restore_defaults"), ignored -> {
                if (selectedPreset != null) {
                    draft = selectedPreset.config();
                    numbers.clear();
                    rejected = false;
                    init();
                }
            }).bounds(layout.bodyLeft(), y, layout.bodyWidth(), 20).build()));
            rows.add(y -> addRenderableWidget(MahjongButton.create(Component.translatable("rules.mchjong.templates"), ignored ->
                minecraft.gui.setScreen(new RuleTemplatesScreen<>(this, MahjongVariant.SICHUAN, SichuanRules.class, () -> draft,
                    loaded -> {
                        draft = loaded;
                        selectedPreset = SichuanPreset.match(draft);
                        numbers.clear();
                        rejected = false;
                    },
                    loaded -> editReason(room()))))
                .bounds(layout.bodyLeft(), y, layout.bodyWidth(), 20).build()));
        }
        Arrays.stream(SichuanRuleOption.values())
            .filter(option -> option.group() == group)
            .forEach(option -> rows.add(y -> optionRow(option, y)));
        return rows;
    }

    private void optionRow(SichuanRuleOption option, int y) {
        int left = layout.bodyLeft();
        int span = layout.bodyWidth();
        int contentWidth = span - 24;
        var caption = Component.translatable(option.translationKey());
        var description = Component.translatable(option.descriptionKey());
        addRenderableWidget(settingHelp(this, option, caption, description, left + span - 20, y));
        addLabel(caption, caption.copy().append("\n").append(description), left, y + 6, contentWidth - 64);
        if (option.toggle()) {
            boolean enabled = option.get(draft) != 0;
            bind(addRenderableWidget(MahjongButton.create(Component.translatable(enabled ? "rules.mchjong.yes" : "rules.mchjong.no"), ignored -> {
                draft = option.with(draft, enabled ? 0 : 1);
                rejected = false;
                init();
            }).bounds(left + contentWidth - 56, y, 56, 20).build().selected(enabled)),
                () -> editReason(room()), description);
        } else {
            var field = new MahjongEditBox(font, left + contentWidth - 56, y, 56, 20, caption);
            field.setMaxLength(3);
            field.setFilter(value -> value.matches("[0-9]*"));
            field.setValue(numbers.getOrDefault(option, Integer.toString(option.get(draft))));
            var rangeTip = Component.translatable("rules.mchjong.range", caption, option.min(), option.max(), 1);
            field.setResponder(value -> {
                numbers.put(option, value);
                try {
                    int number = Integer.parseInt(value);
                    if (option.valid(number)) draft = option.with(draft, number);
                } catch (NumberFormatException ignored) {}
                rejected = false;
                updateControls();
            });
            bind(addRenderableWidget(field), () -> editReason(room()), rangeTip);
        }
    }
    @Override protected void updateControls() {
        super.updateControls();
        if (reset != null) {
            var reason = editReason(room());
            reset.active = reason == null && selectedPreset != null;
            if (reason != null) reset.setTooltip(Tooltip.create(reason));
            else reset.clearTooltip();
        }
    }

    @Override protected void sendRules(SichuanRules proposed) {
        minecraft.getConnection().send(PayloadPackets.serverbound(new TableRulesPayload(pos, baseline.tableId(),
            baseline.incarnation(), baseline.decision(), new SichuanTablePayloads.Rules(proposed))));
    }

    private static MahjongButton settingHelp(Screen parent, SichuanRuleOption option, Component label, Component description, int x, int y) {
        String target = switch (option) {
            case FAN_CAP, SELF_DRAW_BONUS -> "manual.mchjong.entry.sichuan_fan.base";
            case MATCH_HANDS -> "manual.mchjong.entry.sichuan_dealer.dealer";
            case SELECT_FIRST_DISCARD -> "manual.mchjong.entry.sichuan_void.void";
            case CONCEALED_KONG_PAYMENT, DISCARD_KONG_PAYMENT, ADDED_KONG_PAYMENT -> "manual.mchjong.entry.sichuan_kongs.kongs";
            case TRANSFER_KONG_ON_SHOOT -> "manual.mchjong.entry.sichuan_kongs.shooting";
            case SEPARATE_KONG_FAN -> "manual.mchjong.entry.sichuan_fan.root";
            case ADDED_KONG_AFTER_KONG_IS_SHOOT -> "manual.mchjong.entry.sichuan_fan.shoot_after_kong";
            case EAST_WEST_LONG_WALL -> "manual.mchjong.entry.sichuan_presets.differences";
            case REFUND_KONG_WHEN_NOT_READY -> "manual.mchjong.entry.sichuan_draws.draws";
            case ACTIVE_FLOWER_PIG_PENALTY -> "manual.mchjong.entry.sichuan_draws.flower_pig";
        };
        return RuleHelp.setting(parent, label, description, target, x, y);
    }
}
