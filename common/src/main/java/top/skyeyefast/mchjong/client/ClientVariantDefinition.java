package top.skyeyefast.mchjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.VariantApi;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;
import top.skyeyefast.mchjong.network.TableViewPayload;
import top.skyeyefast.mchjong.world.MahjongTableBlockEntity;

/** Client presentation and screen routing for a registered table variant. */
@VariantApi
public interface ClientVariantDefinition {
    MahjongVariant variant();

    default void receive(TableViewPayload payload) {
        throw new IllegalArgumentException("Unsupported client table view variant: " + payload.variant());
    }

    default String key() { return variant().key(); }
    default Component name() { return Component.translatable("variant.mchjong." + key()); }
    Screen tableScreen(BlockPos pos, boolean immersive);
    Screen lobbyScreen(BlockPos pos);
    boolean lobbyShowing(Screen root, BlockPos pos);
    List<RoomLobby.Option> rulesOptions(Screen parent, MahjongTableBlockEntity table, TableRoomView room);
    default Component presetSubtitle(Screen parent, MahjongTableBlockEntity table) { return Component.empty(); }
    /** The role a seat's player takes under the table's current rules, shown in the lobby instead of the drawn wind, or {@code null} when seats have no roles. */
    default Component seatRole(MahjongTableBlockEntity table, int seat) { return null; }
    default boolean supportsClock() { return true; }

    void renderWorld(MahjongTableBlockEntity table, PoseStack pose, MultiBufferSource buffers, int light);
    TileDimensions tileDimensions();
    MeldLayout meldLayout(Meld meld, int owner, boolean reveal);
    default boolean usesChinesePublicArea() { return true; }
    default int concealedHandSize() { return 13; }
    default TableSettings.Information seatBadge() { return TableSettings.Information.WINDS; }

    Component replayTitle(ReplayMatch.Header match);
    Component replayRoundLabel(ReplayMatch match, int index);
    ReplayPresentation replay(ReplayMatch match, int index);
    default int replayArtwork(int tile) { return Tile.isFlower(tile) ? 37 + tile - 136 : Tile.kind(tile); }
    default boolean replayHasNextWallTile(int remaining) { return true; }
    default boolean hidesOtherReplayHands() { return false; }
    /** Whether the rivers record which discards were just drawn. */
    default boolean recordsDrawnDiscards() { return true; }

    default Component statisticsName(int players) { return name(); }
    default Component selfDraw() { return Component.translatable("sichuan.mchjong.self_draw"); }
    default Component discardWin() { return Component.translatable("sichuan.mchjong.discard_win"); }
    default boolean showsRiichiRate() { return false; }
    Component pattern(String id);
    Component bestWin(MatchSummary.BestWin best);
    String ruleHelpAwardPrefix(String entry);
}
