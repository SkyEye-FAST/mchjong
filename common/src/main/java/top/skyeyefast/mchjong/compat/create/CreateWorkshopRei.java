package top.skyeyefast.mchjong.compat.create;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.Renderer;
import me.shedaniel.rei.api.client.gui.widgets.Widget;
import me.shedaniel.rei.api.client.gui.widgets.Widgets;
import me.shedaniel.rei.api.client.registry.display.DisplayCategory;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.basic.BasicDisplay;
import me.shedaniel.rei.api.common.util.EntryIngredients;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import top.skyeyefast.mchjong.client.MahjongUi;

/** REI view of the shared Create workshop displays. */
public final class CreateWorkshopRei {
    public static final CategoryIdentifier<Display> CATEGORY = CategoryIdentifier.of("mchjong", "create_workshop");
    private static int categoryHeight = 80;

    private CreateWorkshopRei() {}

    public static void registerCategories(me.shedaniel.rei.api.client.registry.category.CategoryRegistry registry) {
        registry.add(category());
        registry.addWorkstations(CATEGORY, EntryStacks.of(com.simibubi.create.AllBlocks.MECHANICAL_PRESS.asItem()),
            EntryStacks.of(com.simibubi.create.AllBlocks.MECHANICAL_MIXER.asItem()),
            EntryStacks.of(com.simibubi.create.AllBlocks.DEPLOYER.asItem()),
            EntryStacks.of(com.simibubi.create.AllBlocks.MECHANICAL_SAW.asItem()));
    }
    public static DisplayCategory<Display> category() { return new Category(); }

    public static List<Display> displays() {
        var examples = new ArrayList<>(CreateWorkshopDisplays.dynamic());
        var level = Minecraft.getInstance().level;
        if (level != null) examples.addAll(CreateWorkshopDisplays.staticRecipes(level));
        categoryHeight = Math.max(80, examples.stream().mapToInt(CreateWorkshopDisplays.Display::displayHeight).max().orElse(80));
        return examples.stream().map(Display::new).toList();
    }

    public static final class Display extends BasicDisplay {
        private final CreateWorkshopDisplays.Display recipe;

        private Display(CreateWorkshopDisplays.Display recipe) {
            super(recipe.inputs().stream().map(EntryIngredients::ofItemStacks).toList(),
                recipe.outputs().stream().map(EntryIngredients::of).toList(), Optional.of(recipe.id()));
            this.recipe = recipe;
        }

        @Override public CategoryIdentifier<?> getCategoryIdentifier() { return CATEGORY; }
    }

    private static final class Category implements DisplayCategory<Display> {
        @Override public CategoryIdentifier<? extends Display> getCategoryIdentifier() { return CATEGORY; }
        @Override public Component getTitle() { return Component.translatable("browser.mchjong.create"); }
        @Override public Renderer getIcon() { return EntryStacks.of(CreateCompat.PRINTING_PLATE); }
        @Override public int getDisplayWidth(Display display) { return 178; }
        @Override public int getDisplayHeight() { return categoryHeight; }

        @Override public List<Widget> setupDisplay(Display display, Rectangle bounds) {
            var recipe = display.recipe;
            var widgets = new ArrayList<Widget>();
            widgets.add(Widgets.createRecipeBase(bounds));
            widgets.add(Widgets.createDrawableWidget((graphics, mouseX, mouseY, delta) -> {
                var font = Minecraft.getInstance().font;
                MahjongUi.panel(graphics, bounds.x, bounds.y, bounds.width, bounds.height);
                MahjongUi.text(graphics, font, recipe.title(),
                    bounds.x + 4, bounds.y + 5, 170, MahjongUi.TEXT, false);
                if (recipe.isSequenced()) {
                    if (recipe.loops() > 1) {
                        MahjongUi.text(graphics, font, Component.translatable("browser.mchjong.create.loops", recipe.loops()),
                            bounds.x + 6, bounds.y + recipe.loopsY(), 166, MahjongUi.TEXT, false);
                    }
                } else {
                    CreateWorkshopAnimation.render(graphics, recipe, bounds.x, bounds.y);
                }
                graphics.drawString(font, "→", bounds.x + recipe.arrowX(), bounds.y + recipe.arrowY(), MahjongUi.ACCENT, false);
            }));
            if (recipe.isSequenced()) {
                widgets.add(Widgets.createSlot(new Point(bounds.x + recipe.stepX(0) + 1, bounds.y + recipe.stepY(0) + 1))
                    .entries(EntryIngredients.ofItemStacks(recipe.base())).markInput());
                for (int i = 0; i < recipe.steps().size(); i++) {
                    var step = recipe.steps().get(i);
                    var point = new Point(bounds.x + recipe.stepX(i + 1) + 1, bounds.y + recipe.stepY(i + 1) + 1);
                    if (step.hasInput()) {
                        var machine = step.machine().getHoverName();
                        widgets.add(Widgets.createSlot(point)
                            .entries(EntryIngredients.ofItemStacks(step.items()).stream()
                                .map(entry -> entry.tooltip(machine)).toList())
                            .markInput());
                    } else widgets.add(Widgets.createSlot(point).entry(EntryStacks.of(step.machine())).disableBackground());
                }
            } else {
                for (int i = 0; i < display.getInputEntries().size(); i++)
                    widgets.add(Widgets.createSlot(new Point(bounds.x + 5 + i % 3 * 18, bounds.y + 24 + i / 3 * 18))
                        .entries(display.getInputEntries().get(i)).markInput());
            }
            for (int i = 0; i < display.getOutputEntries().size(); i++)
                widgets.add(Widgets.createSlot(new Point(bounds.x + recipe.outputBaseX() + 1 + i % 2 * 18,
                    bounds.y + recipe.outputBaseY() + 1 + i / 2 * 18)).entries(display.getOutputEntries().get(i)).markOutput());
            return widgets;
        }
    }
}
