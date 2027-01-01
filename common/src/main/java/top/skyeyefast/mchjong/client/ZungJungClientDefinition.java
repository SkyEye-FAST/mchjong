package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.ZungJungCodec;
import top.skyeyefast.mchjong.engine.ZungJungDefinition;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.item.ChineseDeck;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.network.ZungJungTablePayloads;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

final class ZungJungClientDefinition implements ChineseClientDefinition {
    record Snapshot(ZungJungTableControls controls, ChineseTableModel model, ChineseDeck deck, DyeColor cloth, TimeControl timeControl)
        implements ChineseClientDefinition.Snapshot {}

    @Override public MahjongVariant variant() { return ZungJungDefinition.ZUNG_JUNG; }
    @Override public Snapshot decode(TableViewPayload payload) {
        var body = (ZungJungTablePayloads.View) payload.body();
        var view = body.view().isEmpty() ? null : ZungJungCodec.decodeSessionView(body.view());
        var composition = ChineseDeck.Composition.WITHOUT_FLOWERS;
        return new Snapshot(view == null ? null : new ZungJungTableControls(view),
            view == null ? null : ZungJungTableAdapter.model(view.game()), ChineseClientDefinition.deck(payload, composition),
            payload.cloth(), body.timeControl());
    }

    @Override public List<RoomLobby.Option> rulesOptions(Screen parent, MahjongTableBlockEntity table, TableRoomView room) {
        return List.of(new RoomLobby.Option(Component.translatable("rules.mchjong.title"), Component.literal("›"), null, true, null,
            () -> Minecraft.getInstance().gui.setScreen(new FixedRulesScreen(this, parent, table.getBlockPos(),
                "zung_jung.mchjong.rules_summary"))));
    }

    @Override public TileDimensions tileDimensions() { return TileDimensions.LARGE; }
    @Override public MeldLayout meldLayout(Meld meld, int owner, boolean reveal) {
        return MeldLayout.chinese(meld, owner, reveal, tileDimensions());
    }

    @Override public Component replayTitle(ReplayMatch.Header match) { return Component.translatable("zung_jung.mchjong.title"); }
    @Override public Component replayRoundLabel(ReplayMatch match, int index) {
        return ZungJungTablePayloads.roundCaption(index + 1);
    }
    @Override public ReplayPresentation replay(ReplayMatch match, int index) { return ZungJungTableAdapter.replay(match, index); }
    @Override public boolean replayHasNextWallTile(int remaining) { return remaining > 0; }

    @Override public Component pattern(String id) {
        return Component.translatable("zung_jung.mchjong.pattern." + id);
    }
    @Override public Component bestWin(MatchSummary.BestWin best) { return ZungJungTableAdapter.points(best.fanValue()); }
    @Override public String ruleHelpAwardPrefix(String entry) { return entry.startsWith("zung_jung_pattern_") ? "zung_jung.mchjong.pattern." : null; }
}
