package top.skyeyefast.mchjong.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TaiwanGameState;
import top.skyeyefast.mchjong.engine.TaiwanPreset;
import top.skyeyefast.mchjong.engine.TaiwanRules;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.TableRulesPayload;
import top.skyeyefast.mchjong.network.TaiwanTablePayloads;

/** Rule and payment draft retained throughout category and child-page navigation for Taiwanese mahjong. */
final class TaiwanRulesScreen extends AbstractRulesScreen<TaiwanGameState.Rules> {
    private static final String[] PAYMENT_KEYS = {"base", "per_tai", "dealer", "repeat"};
    private static final List<Component> CATEGORIES = List.of(
        Component.translatable("rules.mchjong.group.basic"),
        Component.translatable("taiwan.mchjong.payment_rules"));

    private final String[] paymentText = new String[4];
    private MahjongButton reset;

    TaiwanRulesScreen(Screen parent, BlockPos pos) {
        super(Component.translatable("taiwan.mchjong.rules.title"), parent, pos);
        loadConfirmed();
    }
    @Override MahjongVariant variant() { return MahjongVariant.TAIWAN; }

    @Override protected TaiwanGameState.Rules confirmedRules() {
        var settings = TaiwanClientDefinition.settings(table());
        return settings == null ? null : settings.rules();
    }

    @Override protected void onReload() { Arrays.fill(paymentText, null); }
    @Override protected List<Component> categories() { return CATEGORIES; }

    private TaiwanPreset currentPreset() {
        return Arrays.stream(TaiwanPreset.values())
            .filter(p -> TaiwanGameState.Rules.of(p.rules()).name().equals(draft.name()))
            .findFirst().orElse(null);
    }

    private static Component presetName(TaiwanPreset preset) {
        return Component.translatable("taiwan.mchjong.preset." + preset.name().toLowerCase(Locale.ROOT));
    }

    private Component editReason(TableRoomView room, boolean custom) {
        var reason = baseEditReason(room);
        if (reason != null) return reason;
        var settings = TaiwanClientDefinition.settings(table());
        return custom && (settings == null || !settings.rulesEditable())
            ? Component.translatable("rules.mchjong.custom_locked") : null;
    }

    @Override protected boolean invalid() { return readPayment() == null; }

    @Override protected boolean canApply(TableRoomView room) {
        var settings = TaiwanClientDefinition.settings(table());
        boolean allowed = settings != null && (settings.rulesEditable()
            || Arrays.stream(TaiwanPreset.values()).anyMatch(p -> draft.equals(TaiwanGameState.Rules.of(p.rules()))));
        return allowed && !invalid();
    }
    @Override protected Section buildContent() {
        reset = null;
        var rows = new ArrayList<IntConsumer>();
        if (category == 0) {
            for (int row = 0; row < 4; row++) {
                int index = row;
                rows.add(y -> basicRow(index, y));
            }
        } else {
            rows.add(y -> addKeyedWidget("yaku_selection", MahjongButton.create(ClientYakuSets.selectionLabel(draft.yakuSelection()), ignored ->
                minecraft.gui.setScreen(new YakuSelectionScreen(this, draft.yakuSelection(), set -> {
                    draft = draft.withYakuSelection(set);
                    rejected = false;
                }, () -> editReason(room(), true) == null, false)))
                .bounds(layout.bodyLeft(), y, layout.bodyWidth(), 20).build()));
            for (int i = 0; i < PAYMENT_KEYS.length; i++) {
                int index = i;
                rows.add(y -> paymentRow(index, y));
            }
        }
        return new Section(rows);
    }

    private void basicRow(int row, int y) {
        int left = layout.bodyLeft();
        int span = layout.bodyWidth();
        var current = currentPreset();
        if (row == 0) {
            Component name = current == null ? Component.translatable("rules.mchjong.custom") : presetName(current);
            if (current != null && !draft.equals(TaiwanGameState.Rules.of(current.rules()))) {
                name = Component.translatable("rules.mchjong.custom_preset", name);
            }
            addKeyedWidget("preset", MahjongButton.create(Component.translatable("rules.mchjong.preset", name), pressed ->
                MahjongDropdown.open(this, (MahjongButton) pressed, Component.translatable("rules.mchjong.choose_preset"),
                    Arrays.stream(TaiwanPreset.values()).map(TaiwanRulesScreen::presetName).toList(),
                    current == null ? -1 : current.ordinal(), index -> {
                        var next = TaiwanPreset.values()[index];
                        if (next != currentPreset()) {
                            draft = TaiwanGameState.Rules.of(next.rules());
                            Arrays.fill(paymentText, null);
                            rejected = false;
                        }
                    }, index -> editReason(room(), false)))
                .bounds(left, y, span, 20).build().dropdown());
        } else if (row == 1) {
            var name = Component.translatable("taiwan.mchjong.reserve." + draft.reserve().name().toLowerCase(Locale.ROOT));
            bind(addKeyedWidget("reserve", MahjongButton.create(name, pressed -> {
                var reserves = TaiwanRules.Reserve.values();
                MahjongDropdown.open(this, (MahjongButton) pressed, Component.translatable("taiwan.mchjong.reserve.title"),
                    Arrays.stream(reserves).map(r -> (Component) Component.translatable(
                        "taiwan.mchjong.reserve." + r.name().toLowerCase(Locale.ROOT))).toList(),
                    draft.reserve().ordinal(), index -> {
                        replace(draft.payment(), reserves[index]);
                        rejected = false;
                    }, index -> editReason(room(), true));
            }).bounds(left, y, span - 24, 20).build().dropdown()), () -> editReason(room(), true), null);
            addKeyedWidget("help:reserve", RuleHelp.setting(this, name, RuleHelp.pageDescription("manual.mchjong.entry.taiwan_tiles.reserve"),
                "manual.mchjong.entry.taiwan_tiles.reserve", left + span - 20, y));
        } else if (row == 2) {
            reset = addKeyedWidget("restore_defaults", MahjongButton.create(Component.translatable("rules.mchjong.restore_defaults"), ignored -> {
                if (current != null) {
                    draft = TaiwanGameState.Rules.of(current.rules());
                    Arrays.fill(paymentText, null);
                    rejected = false;
                    rebuildWidgets();
                }
            }).bounds(left, y, span - 24, 20).build());
            addKeyedWidget("help:preset", RuleHelp.setting(this, Component.translatable("rules.mchjong.choose_preset"),
                RuleHelp.pageDescription("manual.mchjong.entry.taiwan_payments.presets"),
                "manual.mchjong.entry.taiwan_payments.presets", left + span - 20, y));
        } else {
            addKeyedWidget("templates", MahjongButton.create(Component.translatable("rules.mchjong.templates"), ignored ->
                minecraft.gui.setScreen(new RuleTemplatesScreen<>(this, MahjongVariant.TAIWAN, TaiwanGameState.Rules.class, () -> draft,
                    loaded -> {
                        draft = loaded;
                        Arrays.fill(paymentText, null);
                        rejected = false;
                    },
                    loaded -> {
                        boolean custom = Arrays.stream(TaiwanPreset.values())
                            .noneMatch(p -> loaded.equals(TaiwanGameState.Rules.of(p.rules())));
                        return editReason(room(), custom);
                    })))
                .bounds(left, y, span, 20).build());
        }
    }

    private long paymentValue(int index) {
        return switch (index) {
            case 0 -> draft.payment().base();
            case 1 -> draft.payment().perTai();
            case 2 -> draft.payment().dealerTai();
            default -> draft.payment().repeatTai();
        };
    }

    private void paymentRow(int index, int y) {
        int left = layout.bodyLeft();
        int span = layout.bodyWidth();
        int fieldWidth = Math.min(84, (span - 24) / 2);
        var name = Component.translatable("taiwan.mchjong.payment." + PAYMENT_KEYS[index]);
        addLabel(name, null, left, y + 6, span - fieldWidth - 28);
        var field = new MahjongEditBox(font, left + span - 24 - fieldWidth, y, fieldWidth, 20, name);
        field.setMaxLength(7);
        field.setFilter(text -> text.matches("[0-9]{0,7}"));
        field.setValue(paymentText[index] == null ? Long.toString(paymentValue(index)) : paymentText[index]);
        field.setResponder(text -> {
            paymentText[index] = text;
            var payment = readPayment();
            if (payment != null) replace(payment, draft.reserve());
            rejected = false;
            updateControls();
        });
        bind(addKeyedWidget("payment:" + PAYMENT_KEYS[index], field), () -> editReason(room(), true), null);
        addKeyedWidget("help:payment:" + PAYMENT_KEYS[index], RuleHelp.setting(this, name,
            Component.translatable("taiwan.mchjong.payment." + PAYMENT_KEYS[index] + ".description"),
            index < 2 ? "manual.mchjong.entry.taiwan_payments.amount" : "manual.mchjong.entry.taiwan_payments.dealer",
            left + span - 20, y));
    }

    private TaiwanRules.Payment readPayment() {
        try {
            long[] values = new long[4];
            for (int i = 0; i < 4; i++) {
                values[i] = paymentText[i] == null ? paymentValue(i) : Long.parseLong(paymentText[i]);
            }
            return new TaiwanRules.Payment(values[0], values[1], Math.toIntExact(values[2]), Math.toIntExact(values[3]));
        } catch (IllegalArgumentException | ArithmeticException invalid) {
            return null;
        }
    }

    private void replace(TaiwanRules.Payment payment, TaiwanRules.Reserve reserve) {
        draft = new TaiwanGameState.Rules(draft.name(), draft.values(), draft.exclusions(), draft.sources(), draft.flowers(),
            draft.flowerSets(), draft.pinfu(), draft.replacements(), draft.taiLimit(), reserve, payment, draft.yakuSelection());
    }
    @Override protected void updateControls() {
        super.updateControls();
        if (reset != null) {
            var reason = editReason(room(), false);
            reset.active = reason == null && currentPreset() != null;
            if (reason != null) reset.setTooltip(Tooltip.create(reason));
            else reset.clearTooltip();
        }
    }

    @Override protected void sendRules(TaiwanGameState.Rules proposed) {
        minecraft.getConnection().send(PayloadPackets.serverbound(new TableRulesPayload(pos, baseline.tableId(),
            baseline.incarnation(), baseline.decision(), new TaiwanTablePayloads.Rules(proposed))));
    }
}
