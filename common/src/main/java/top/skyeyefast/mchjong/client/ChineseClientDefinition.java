package top.skyeyefast.mchjong.client;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.Vec3;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.item.ChineseDeck;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Shared live client entry points for variants using a Chinese table. */
@VariantApi
public interface ChineseClientDefinition extends ClientVariantDefinition {
    interface Snapshot extends ClientTableState.Snapshot {
        ChineseTableControls controls();
        ChineseTableModel model();
        ChineseDeck deck();
        DyeColor cloth();
    }

    /** Decodes the variant body, returning null when it disagrees with the room projection. */
    Snapshot decode(TableViewPayload payload);

    default Snapshot snapshot(MahjongTableBlockEntity table) {
        var state = table == null ? null : table.clientState();
        return state == null || state.variant() != variant() ? null : state.snapshot(Snapshot.class);
    }

    @Override default void receive(TableViewPayload payload) { ChineseClientNetworking.receive(this, payload); }

    @Override default Screen tableScreen(BlockPos pos, boolean immersive) { return new ChineseTableScreen(this, pos, immersive); }
    @Override default Screen lobbyScreen(BlockPos pos) { return new TableLobbyScreen(this, pos); }
    @Override default boolean lobbyShowing(Screen root, BlockPos pos) {
        return root instanceof TableLobbyScreen lobby && lobby.matches(this, pos);
    }

    default Screen resultsScreen(BlockPos pos, boolean immersive) { return new ChineseResultsScreen(this, pos, immersive); }

    default Consumer<Boolean> rulesRefresh(Screen screen, BlockPos pos) {
        var rules = TableChildScreen.find(screen, AbstractRulesScreen.class);
        return rules != null && pos.equals(rules.tablePos()) && rules.variant() == variant() ? rules::receivedView : null;
    }

    default Screen afterRules(Screen parent, MahjongTableBlockEntity table) {
        var room = table == null ? null : table.clientRoom();
        if (room == null) return null;
        var pos = table.getBlockPos();
        boolean wasInLobby = lobbyShowing(TableChildScreen.root(parent), pos);
        if (room.lobby()) return wasInLobby ? parent : lobbyScreen(pos);
        if (!wasInLobby) return parent;
        var snapshot = snapshot(table);
        return snapshot != null && snapshot.controls() != null && snapshot.controls().ended()
            ? resultsScreen(pos, false) : tableScreen(pos, false);
    }

    default ChineseTableScreen worldTableScreen(Screen screen) { return ChineseTableScreen.active(screen, this); }

    @Override default MahjongTableRenderer.WorldRender extractWorldRender(MahjongTableBlockEntity table) {
        var state = snapshot(table);
        if (state == null || state.model() == null || state.deck() == null) return null;
        var room = table.clientRoom();
        var model = state.controls() != null && room != null
            ? ChineseHandOrder.of(table).apply(state.model(), room.tableId(), room.incarnation(), state.controls().handNumber())
            : state.model();
        var animation = TableAnimation.of(table);
        var pieces = animation.scene(model);
        var pos = table.getBlockPos();
        boolean automatic = table.automatic();
        boolean lift = automatic && model.handling().state() == null && !model.wall().slots().isEmpty();
        long now = Util.getMillis();
        boolean openShaft = lift && TableSettings.get().animations && animation.lifting(now);
        boolean hasScorer = table.hasElectronicScorer();
        return (pose, buffers, collector, light) -> {
            var screen = worldTableScreen(Minecraft.getInstance().gui.screen());
            var active = screen != null && screen.tablePos().equals(pos) ? screen : null;
            if (lift) WallLift.renderChinese(model, openShaft, pose, buffers, light);
            ChineseSceneRenderer.render(pieces, state.deck(), pose, buffers, light,
                piece -> active == null ? 0 : active.highlight(piece),
                piece -> active != null && active.selected(piece), animation, now,
                piece -> active == null ? Vec3.ZERO : active.handlingOffset(piece));
            if (hasScorer) TableIndicator.render(model, pos, pose, buffers, collector, light);
            TableDice.renderWorld(model, hasScorer, pose, collector, light);
        };
    }

    static ChineseDeck deck(TableViewPayload payload, ChineseDeck.Composition composition) {
        var deck = payload.deck();
        return deck == null ? null : new ChineseDeck(composition, deck.material(), deck.back(), deck.face(), deck.backPreset());
    }
}
