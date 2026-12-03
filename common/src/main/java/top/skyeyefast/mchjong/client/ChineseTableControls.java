package top.skyeyefast.mchjong.client;

import java.util.List;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.engine.TableRoomView;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.VariantApi;

/** Projects a variant's recipient view onto the controls and settlement of a Chinese table. */
@VariantApi
public interface ChineseTableControls {
    /** The index identifies the action in the server-issued decision, before filtering for display. */
    record Button(int index, Component label, List<Integer> tiles, boolean primary) {}
    record Status(Component label, int color) {}

    UUID tableId();
    UUID incarnation();
    long revision();
    long decision();
    int handNumber();
    boolean paused();
    boolean ended();
    TimeControl.Clock clock();
    List<String> effectsSince(ChineseTableControls previous);

    List<Button> buttons(boolean immersive, int selected);
    int tileAction(int tile);
    default void chooseTile(int tile, IntConsumer discard, IntConsumer select) { discard.accept(tileAction(tile)); }

    List<Component> seatLabels();
    Status status();
    default Component narration(Component title, TableRoomView room) { return title; }
    default void renderStatus(GuiGraphicsExtractor graphics, Font font, int width, int height, boolean immersive,
                              List<ScreenRectangle> occupied, TableRoomView room, IntFunction<Component> tileLabel) {
        var status = status();
        if (status != null) TableHud.status(font, graphics, status.label(), status.color(), width, height, immersive, occupied);
    }

    TableResultState result(TableRoomView room);
    boolean finished();
    boolean canConfirm();
    boolean confirmed();
    Component progressText(long ageMillis);

    static Status status(String key, boolean paused, boolean responded) {
        if (paused) return new Status(Component.translatable(key + ".mchjong.paused"), MahjongUi.NEGATIVE);
        if (responded) return new Status(Component.translatable(key + ".mchjong.responded"), MahjongUi.MUTED);
        return null;
    }

    static Component seatWind(int seat, int dealer, Component extra) {
        var wind = Component.translatable("wind.mchjong." + new String[]{"east", "south", "west", "north"}[Math.floorMod(seat - dealer, 4)]);
        return extra == null ? wind : wind.append("\n").append(extra);
    }

    static int settlementSeconds(int ticks, boolean paused, long ageMillis) {
        long elapsed = paused ? 0 : ageMillis / 50;
        return (int) (Math.max(0, ticks - elapsed) + 19) / 20;
    }
}
