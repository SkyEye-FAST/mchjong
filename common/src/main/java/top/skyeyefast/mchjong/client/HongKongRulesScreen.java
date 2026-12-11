package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.HongKongRules;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.network.HongKongTablePayloads;
import top.skyeyefast.mchjong.network.PayloadPackets;
import top.skyeyefast.mchjong.network.TableRulesPayload;

/** Editable rule screen for Hong Kong mahjong tables. */
final class HongKongRulesScreen extends AbstractRulesScreen<HongKongRules> {
    private final HongKongClientDefinition definition;
    private MahjongButton flowers;

    HongKongRulesScreen(HongKongClientDefinition definition, Screen parent, BlockPos pos) {
        super(Component.translatable("hong_kong.mchjong.rules.title"), parent, pos);
        this.definition = definition;
        loadConfirmed();
    }

    @Override MahjongVariant variant() { return definition.variant(); }

    @Override protected HongKongRules confirmedRules() {
        return definition.snapshot(table()) instanceof HongKongClientDefinition.Snapshot snapshot ? snapshot.rules() : null;
    }

    @Override protected List<Component> categories() { return List.of(); }
    @Override protected int contentHeight(int rowCount) { return 64; }

    @Override protected List<IntConsumer> buildRows() {
        return List.of(
            y -> {
                flowers = bind(addRenderableWidget(MahjongButton.create(flowerLabel(), ignored -> {
                    draft = new HongKongRules(!draft.flowers());
                    rejected = false;
                    flowers.setMessage(flowerLabel());
                    flowers.selected(draft.flowers());
                    updateControls();
                }).bounds(layout.bodyLeft(), y, layout.bodyWidth(), 20).build().selected(draft.flowers())),
                    () -> editReason(room()), null);
            },
            y -> addRenderableWidget(MahjongButton.create(Component.translatable("rules.mchjong.templates"), ignored ->
                minecraft.gui.setScreen(new RuleTemplatesScreen<>(this, definition.variant(), HongKongRules.class, () -> draft,
                    loaded -> {
                        draft = loaded;
                        rejected = false;
                    },
                    loaded -> editReason(room()))))
                .bounds(layout.bodyLeft(), y, layout.bodyWidth(), 20).build())
        );
    }

    @Override protected void sendRules(HongKongRules proposed) {
        minecraft.getConnection().send(PayloadPackets.serverbound(new TableRulesPayload(pos, baseline.tableId(),
            baseline.incarnation(), baseline.decision(), new HongKongTablePayloads.Rules(proposed.flowers()))));
    }

    private Component flowerLabel() {
        return Component.translatable("settings.mchjong.toggle", Component.translatable("hong_kong.mchjong.rules.flowers"),
            Component.translatable(draft.flowers() ? "options.on" : "options.off"));
    }
}
