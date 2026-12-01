package top.skyeyefast.mchjong.client;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.McrCodec;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.item.ChineseDeck;
import top.skyeyefast.mchjong.network.McrTablePayloads;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

final class McrClientDefinition implements ChineseClientDefinition {
    record Snapshot(McrTableControls controls, ChineseTableModel model, ChineseDeck deck, DyeColor cloth, TimeControl timeControl)
        implements ChineseClientDefinition.Snapshot {}

    @Override public MahjongVariant variant() { return MahjongVariant.MCR; }
    @Override public Snapshot decode(TableViewPayload payload) {
        var body = (McrTablePayloads.View) payload.body();
        var view = body.view().isEmpty() ? null : McrCodec.decodeSessionView(body.view());
        var composition = ChineseDeck.Composition.WITH_FLOWERS;
        return new Snapshot(view == null ? null : new McrTableControls(view),
            view == null ? null : McrTableAdapter.model(view.game()), ChineseClientDefinition.deck(payload, composition),
            payload.cloth(), body.timeControl());
    }

    @Override public ChineseTableScreen worldTableScreen(Screen screen) {
        return screen instanceof ChineseTableScreen table && table.belongsTo(this) ? table : null;
    }

    @Override public List<RoomLobby.Option> rulesOptions(Screen parent, MahjongTableBlockEntity table, TableRoomView room) {
        return List.of(new RoomLobby.Option(Component.translatable("rules.mchjong.title"), Component.literal("›"), null, true, null,
            () -> Minecraft.getInstance().setScreen(new McrRulesScreen(parent))));
    }

    @Override public TileDimensions tileDimensions() { return TileDimensions.LARGE; }
    @Override public MeldLayout meldLayout(Meld meld, int owner, boolean reveal) {
        return MeldLayout.chinese(meld, owner, reveal, tileDimensions());
    }

    @Override public Component replayTitle(ReplayMatch.Header match) { return Component.translatable("mcr.mchjong.title"); }
    @Override public Component replayRoundLabel(ReplayMatch match, int index) {
        return Component.translatable("mcr.mchjong.indicator_round", Component.translatable("wind.mchjong."
            + new String[]{"east", "south", "west", "north"}[index / 4] + ".short"), index + 1);
    }
    @Override public ReplayPresentation replay(ReplayMatch match, int index) { return McrTableAdapter.replay(match, index); }

    @Override public Component pattern(String id) {
        return Component.translatable("mcr.mchjong.fan." + id);
    }
    @Override public Component bestWin(MatchSummary.BestWin best) { return Component.translatable("mcr.mchjong.total_fan", best.fan()); }
    @Override public String ruleHelpAwardPrefix(String entry) { return entry.startsWith("mcr_fan_") ? "mcr.mchjong.fan." : null; }
}
