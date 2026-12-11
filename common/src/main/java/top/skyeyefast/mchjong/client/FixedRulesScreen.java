package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Read-only match rule summary screen for variants with a fixed rule set. */
final class FixedRulesScreen extends Screen implements TableChildScreen {
    private final ChineseClientDefinition definition;
    private final Screen parent;
    private final BlockPos pos;
    private final String summaryKey;
    private final String helpTitleKey;
    private final String helpPageKey;
    private SettingsLayout layout;
    private List<FormattedCharSequence> lines = List.of();

    FixedRulesScreen(ChineseClientDefinition definition, Screen parent, BlockPos pos, String summaryKey) {
        this(definition, parent, pos, summaryKey, null, null);
    }

    FixedRulesScreen(ChineseClientDefinition definition, Screen parent, BlockPos pos, String summaryKey,
                     String helpTitleKey, String helpPageKey) {
        super(Component.translatable("rules.mchjong.title"));
        this.definition = definition;
        this.parent = parent;
        this.pos = pos.immutable();
        this.summaryKey = summaryKey;
        this.helpTitleKey = helpTitleKey;
        this.helpPageKey = helpPageKey;
    }

    @Override public Screen parent() { return parent; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {}

    private MahjongTableBlockEntity table() {
        return minecraft != null && minecraft.level != null
            && minecraft.level.getBlockEntity(pos) instanceof MahjongTableBlockEntity found ? found : null;
    }

    @Override protected void init() {
        clearWidgets();
        layout = SettingsLayout.of(width, height, 0, 110);
        lines = font.split(Component.translatable(summaryKey), layout.span());
        if (helpTitleKey != null && helpPageKey != null) {
            addRenderableWidget(RuleHelp.setting(this, Component.translatable(helpTitleKey),
                RuleHelp.pageDescription(helpPageKey), helpPageKey,
                layout.left() + layout.span() - 20, layout.paging()));
        }
        addRenderableWidget(MahjongButton.create(Component.translatable("gui.back"), ignored -> onClose())
            .bounds(layout.left(), layout.footer(), layout.span(), 20).build());
    }

    @Override public void tick() {
        var table = table();
        var room = table == null ? null : table.clientRoom();
        if (minecraft.level == null || room == null || room.variant() != definition.variant()) {
            onClose();
        }
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        layout.paint(graphics, font, title);
        for (int i = 0; i < lines.size(); i++) {
            graphics.text(font, lines.get(i), layout.left(), layout.contentTop() + i * 12, MahjongUi.TEXT, false);
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override public void onClose() {
        minecraft.setScreen(minecraft.level == null ? null : definition.afterRules(parent, table()));
    }
}
