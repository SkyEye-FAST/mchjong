package top.skyeyefast.mchjong.compat.create;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.Renderer;
import me.shedaniel.rei.api.client.gui.widgets.Widget;
import me.shedaniel.rei.api.client.gui.widgets.Widgets;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayCategory;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.basic.BasicDisplay;
import me.shedaniel.rei.api.common.util.EntryIngredients;
import me.shedaniel.rei.api.common.util.EntryStacks;
import com.simibubi.create.AllBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.client.MahjongUi;

/** REI view of the tile-printing workshop display. */
public final class CreateWorkshopRei {
    public static final CategoryIdentifier<Display> CATEGORY = CategoryIdentifier.of("mchjong", "create_workshop");

    private CreateWorkshopRei() {}

    public static void registerCategories(CategoryRegistry registry) {
        registry.add(new Category());
        registry.addWorkstations(CATEGORY, EntryStacks.of(AllBlocks.MECHANICAL_PRESS.get()), EntryStacks.of(AllBlocks.BASIN.get()));
    }

    public static List<Display> displays() {
        return CreateWorkshopDisplays.workshop().stream().map(Display::new).toList();
    }

    public static final class Display extends BasicDisplay {
        private final CreateWorkshopDisplays.Display recipe;

        private Display(CreateWorkshopDisplays.Display recipe) {
            super(recipe.inputs().stream().map(EntryIngredients::ofItemStacks).toList(),
                recipe.outputs().stream().map(EntryIngredients::ofItemStacks).toList(), Optional.of(recipe.id()));
            this.recipe = recipe;
        }

        @Override public CategoryIdentifier<?> getCategoryIdentifier() { return CATEGORY; }
    }

    private static final class Category implements DisplayCategory<Display> {
        @Override public CategoryIdentifier<? extends Display> getCategoryIdentifier() { return CATEGORY; }
        @Override public Component getTitle() { return Component.translatable("browser.mchjong.create"); }
        @Override public Renderer getIcon() { return EntryStacks.of(CreateCompat.PRINTING_PLATE); }
        @Override public int getDisplayWidth(Display display) { return 178; }
        @Override public int getDisplayHeight() { return 80; }

        @Override public List<Widget> setupDisplay(Display display, Rectangle bounds) {
            var recipe = display.recipe;
            var widgets = new ArrayList<Widget>();
            widgets.add(Widgets.createRecipeBase(bounds));
            widgets.add(Widgets.createDrawableWidget((graphics, mouseX, mouseY, delta) -> {
                var font = Minecraft.getInstance().font;
                MahjongUi.panel(graphics, bounds.x, bounds.y, bounds.width, bounds.height);
                MahjongUi.text(graphics, font, recipe.title(),
                    bounds.x + 4, bounds.y + 5, 170, MahjongUi.TEXT, false);
                CreateWorkshopAnimation.render(graphics, bounds.x, bounds.y);
                graphics.drawString(font, "→", bounds.x + 105, bounds.y + 49, MahjongUi.ACCENT, false);
            }));
            for (int i = 0; i < display.getInputEntries().size(); i++)
                widgets.add(Widgets.createSlot(new Point(bounds.x + 5 + i % 3 * 18, bounds.y + 24 + i / 3 * 18))
                    .entries(display.getInputEntries().get(i)).markInput());
            for (int i = 0; i < display.getOutputEntries().size(); i++)
                widgets.add(Widgets.createSlot(new Point(bounds.x + 126 + i % 2 * 18, bounds.y + 33 + i / 2 * 18))
                    .entries(display.getOutputEntries().get(i)).markOutput());
            return widgets;
        }
    }
}
