package top.skyeyefast.mchjong.client;

import static org.junit.jupiter.api.Assertions.*;
import java.util.stream.IntStream;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class ScrollingButtonListTest {
    @Test void lastTileNeedsNoTrailingGapAndPeekScrollsIntoView() {
        var buttons = IntStream.range(0, 6).mapToObj(index ->
            new MahjongButton(0, 0, 84, 20, Component.literal("Rule " + index), ignored -> {})).toList();
        int[] saved = {0};
        var exact = new ScrollingButtonList(16, 44, 84, 102, 26, 22, buttons, 0, value -> saved[0] = value);
        assertEquals(4, buttons.stream().filter(MahjongButton::isVisible).count());
        assertEquals(exact.getY() + exact.getHeight(), buttons.get(3).getY() + buttons.get(3).getHeight());

        var peek = new ScrollingButtonList(16, 44, 84, 110, 26, 22, buttons, 0, value -> saved[0] = value);
        var leftButton = new MouseButtonInfo(0, 0);
        assertFalse(peek.mouseClicked(new MouseButtonEvent(30, 44 + 110, leftButton), false));
        assertTrue(peek.mouseClicked(new MouseButtonEvent(30, 44 + 108, leftButton), false));
        assertEquals(1, saved[0]);
        assertTrue(buttons.get(4).isVisible());
    }

    @Test void additionalRulesStayReachableWithoutShrinkingOrOverlappingTheBody() {
        var buttons = IntStream.range(0, 18).mapToObj(index ->
            new MahjongButton(0, 0, 84, 20, Component.literal("Rule " + index), ignored -> {})).toList();
        int[] saved = {0};
        var list = new ScrollingButtonList(16, 44, 84, 132, 26, 22, buttons, 0, value -> saved[0] = value);
        assertEquals(5, buttons.stream().filter(MahjongButton::isVisible).count());
        assertFalse(list.mouseScrolled(110, 50, 0, -1));
        assertTrue(list.mouseScrolled(30, 50, 0, -100));
        assertTrue(buttons.getLast().isVisible());
        assertFalse(buttons.getFirst().isVisible());
        assertEquals(13, saved[0]);
        for (var button : buttons) {
            assertEquals(84 - ScrollingButtonList.SCROLLBAR, button.getWidth());
            if (button.isVisible()) {
                assertTrue(button.getY() >= list.getY() && button.getY() + button.getHeight() <= list.getY() + list.getHeight());
                assertFalse(button.getRectangle().containsPoint(110, button.getY() + 4));
            }
        }
        list.reveal(0);
        assertTrue(buttons.getFirst().isVisible());
        assertEquals(0, saved[0]);
        assertFalse(list.mouseClicked(new MouseButtonEvent(30, 50, new MouseButtonInfo(0, 0)), false));
        assertTrue(list.mouseClicked(new MouseButtonEvent(97, 50, new MouseButtonInfo(0, 0)), false));
        assertTrue(list.mouseDragged(new MouseButtonEvent(97, 200, new MouseButtonInfo(0, 0)), 0, 150));
        assertTrue(buttons.getLast().isVisible());
        var rebuilt = new ScrollingButtonList(16, 44, 84, 132, 26, 22, buttons, saved[0], value -> saved[0] = value);
        assertTrue(buttons.getLast().isVisible());
        rebuilt.reveal(6);
        assertTrue(buttons.get(6).isVisible());
    }
}
