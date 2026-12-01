package top.skyeyefast.mchjong.smoke;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import top.skyeyefast.mchjong.compat.patchouli.HandbookExample;
import top.skyeyefast.mchjong.compat.patchouli.HandbookTable;
import vazkii.patchouli.api.IVariable;
import vazkii.patchouli.client.book.BookPage;
import vazkii.patchouli.client.book.gui.BookTextRenderer;
import vazkii.patchouli.client.book.gui.GuiBook;
import vazkii.patchouli.client.book.page.PageTemplate;
import vazkii.patchouli.client.book.page.PageText;
import vazkii.patchouli.client.book.page.abstr.PageWithText;
import vazkii.patchouli.client.book.template.BookTemplate;
import vazkii.patchouli.client.book.template.TemplateComponent;
import vazkii.patchouli.client.book.template.component.ComponentCustom;
import vazkii.patchouli.client.book.template.component.ComponentText;
import vazkii.patchouli.client.book.text.TextLayouter;

/** Reads the layout prepared by Patchouli when it opened the spread. */
final class HandbookLayout {
    record Text(String key, int overflowLines) {}

    // Patchouli's public API opens entries but does not expose their laid-out text.
    private static final Field PAGE_TEXT = field(PageWithText.class, "text");
    private static final Field PAGE_RENDERER = field(PageWithText.class, "textRender");
    private static final Field TEMPLATE = field(PageTemplate.class, "template");
    private static final Field COMPONENTS = field(BookTemplate.class, "components");
    private static final Field VISIBLE = field(TemplateComponent.class, "isVisible");
    private static final Field TEMPLATE_TEXT = field(ComponentText.class, "actualText");
    private static final Field TEMPLATE_RENDERER = field(ComponentText.class, "textRenderer");
    private static final Field CALLBACKS = field(ComponentCustom.class, "callbacks");
    private static final Field LAYOUTER = field(BookTextRenderer.class, "layouter");
    private static final Field LINE_HEIGHT = field(TextLayouter.class, "lineHeight");

    static List<Text> inspect(List<BookPage> pages, int index) {
        BookPage page = pages.get(index);
        List<Text> texts = new ArrayList<>();
        if (index == 0) texts.add(new Text(key(page.parent.getEntry().getName()), 0));
        if (page.sourceObject != null && page.sourceObject.has("title"))
            texts.add(new Text(literalKey(page.sourceObject.get("title").getAsString()), 0));

        if (page instanceof PageWithText body && (body instanceof PageText || body.shouldRenderText())) {
            var text = (IVariable) read(PAGE_TEXT, body);
            texts.add(new Text(key(text.as(Component.class)), overflow(read(PAGE_RENDERER, body))));
        } else if (page instanceof PageTemplate) {
            for (Object component : (List<?>) read(COMPONENTS, read(TEMPLATE, page))) {
                if (!(boolean) read(VISIBLE, component)) continue;
                if (component instanceof ComponentText) {
                    String key = key((Component) read(TEMPLATE_TEXT, component));
                    texts.add(new Text(key, overflow(read(TEMPLATE_RENDERER, component))));
                } else if (component instanceof ComponentCustom) {
                    Object custom = read(CALLBACKS, component);
                    if (custom instanceof HandbookTable table) {
                        texts.add(new Text(page.sourceObject.get("text").getAsString(), table.textOverflowLines(GuiBook.PAGE_HEIGHT)));
                    } else if (custom instanceof HandbookExample example) {
                        texts.add(new Text(page.sourceObject.get("text").getAsString(), example.textOverflowLines(isPairedExample(pages, index))));
                    }
                }
            }
        }
        return texts;
    }

    private static boolean isPairedExample(List<BookPage> pages, int index) {
        int otherIndex = index ^ 1;
        if (otherIndex >= pages.size()) return false;
        var page = pages.get(index).sourceObject;
        var other = pages.get(otherIndex).sourceObject;
        if (other == null) return false;
        for (String field : List.of("type", "text", "tiles", "face")) {
            if (!Objects.equals(page.get(field), other.get(field))) return false;
        }
        return true;
    }

    private static int overflow(Object renderer) {
        var layout = (TextLayouter) read(LAYOUTER, renderer);
        int lineHeight = (int) read(LINE_HEIGHT, layout);
        int bottom = layout.getWords().stream().mapToInt(word -> word.y + lineHeight).max().orElse(0);
        return Math.ceilDiv(Math.max(0, bottom - GuiBook.PAGE_HEIGHT), lineHeight);
    }

    private static String key(Component text) {
        return switch (text.getContents()) {
            case TranslatableContents translated -> translated.getKey();
            case PlainTextContents.LiteralContents literal -> literalKey(literal.text());
            default -> "";
        };
    }

    private static String literalKey(String text) {
        return text.startsWith("manual.mchjong.") ? text : "";
    }

    private static Field field(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot inspect Patchouli layout field " + owner.getSimpleName() + "." + name, failure);
        }
    }

    private static Object read(Field field, Object instance) {
        try {
            return field.get(instance);
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("Cannot read Patchouli layout field " + field, failure);
        }
    }

    private HandbookLayout() {}
}
