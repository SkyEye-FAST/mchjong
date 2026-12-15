package top.skyeyefast.mchjong.compat.create;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.Renderer;
import me.shedaniel.rei.api.client.gui.widgets.Widget;
import me.shedaniel.rei.api.client.gui.widgets.Widgets;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.DisplayCategory;
import me.shedaniel.rei.api.client.registry.display.DisplayRegistry;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.display.basic.BasicDisplay;
import me.shedaniel.rei.api.common.util.EntryIngredients;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;

/** Generic views for the Create recipes no installed REI plugin has registered. */
public final class CreateRecipesRei {
    private CreateRecipesRei() {}

    /** Run after REI has filled recipes from the synced recipe manager. */
    public static void register(DisplayRegistry registry, CategoryRegistry categories) {
        var registered = registry.getAll().values().stream().flatMap(List::stream)
            .flatMap(display -> display.getDisplayLocation().or(() ->
                registry.getDisplayOrigin(display) instanceof Recipe<?> holder ? Optional.of(holder.getId()) : Optional.empty()).stream())
            .collect(Collectors.toSet());
        CreateBrowserRecipes.regular(Minecraft.getInstance().level.getRecipeManager())
            .filter(holder -> !registered.contains(holder.getId()))
            .forEach(holder -> add(registry, categories, holder));
        CreateBrowserRecipes.dynamic().filter(holder -> !registered.contains(holder.getId())).forEach(holder -> {
            var nativeDisplays = registry.tryFillDisplay(holder);
            if (nativeDisplays.isEmpty()) add(registry, categories, holder);
            else nativeDisplays.forEach(display -> registry.add(display, holder));
        });
    }

    private static void add(DisplayRegistry registry, CategoryRegistry categories, Recipe<?> holder) {
        var recipe = CreateBrowserRecipes.display(holder);
        if (recipe == null) return;
        var category = new Category(recipe.category());
        if (categories.tryGet(category.getCategoryIdentifier()).isEmpty()) {
            categories.add(category);
            for (var machine : recipe.category().machines())
                categories.addWorkstations(category.getCategoryIdentifier(), EntryStacks.of(machine));
        }
        registry.add(new Display(holder.getId(), recipe), holder);
    }

    private static final class Display extends BasicDisplay {
        private final CreateBrowserRecipes.Display recipe;

        private Display(ResourceLocation id, CreateBrowserRecipes.Display recipe) {
            super(recipe.inputs().stream().filter(input -> !input.machine())
                    .map(input -> EntryIngredients.ofItemStacks(input.stacks())).toList(),
                recipe.outputs().stream().map(output -> EntryIngredients.of(output.stack())).toList(), Optional.of(id));
            this.recipe = recipe;
        }

        @Override public CategoryIdentifier<?> getCategoryIdentifier() { return CategoryIdentifier.of(recipe.category().id()); }
    }

    private record Category(CreateBrowserRecipes.Category kind) implements DisplayCategory<Display> {
        @Override public CategoryIdentifier<Display> getCategoryIdentifier() { return CategoryIdentifier.of(kind.id()); }
        @Override public Component getTitle() { return kind.title(); }
        @Override public Renderer getIcon() { return EntryStacks.of(kind.icon()); }
        @Override public int getDisplayWidth(Display display) { return CreateBrowserRecipes.WIDTH; }
        @Override public int getDisplayHeight() { return CreateBrowserRecipes.HEIGHT; }

        @Override public List<Widget> setupDisplay(Display display, Rectangle bounds) {
            var recipe = display.recipe;
            var widgets = new ArrayList<Widget>();
            widgets.add(Widgets.createRecipeBase(bounds));
            widgets.add(Widgets.createDrawableWidget((graphics, mouseX, mouseY, delta) -> {
                var font = Minecraft.getInstance().font;
                graphics.drawString(font, "→", bounds.x + 116, bounds.y + 12, 0x808080, false);
                if (recipe.loops() > 1)
                    graphics.drawString(font, recipe.repeat(), bounds.x + 4, bounds.y + 62, 0x808080, false);
            }));
            for (int i = 0; i < recipe.inputs().size(); i++) {
                var input = recipe.inputs().get(i);
                var point = new Point(bounds.x + CreateBrowserRecipes.Display.inputX(i) + 1,
                    bounds.y + CreateBrowserRecipes.Display.inputY(i) + 1);
                var entries = EntryIngredients.ofItemStacks(input.stacks());
                var slot = Widgets.createSlot(point);
                if (input.hint() != null) slot.entries(entries.stream().map(entry -> entry.tooltip(input.hint())).toList());
                else slot.entries(entries);
                if (input.machine()) slot.disableBackground();
                else slot.markInput();
                widgets.add(slot);
            }
            for (int i = 0; i < recipe.outputs().size(); i++) {
                var output = recipe.outputs().get(i);
                var stack = EntryStacks.of(output.stack());
                if (output.chance() < 1) stack.tooltip(output.hint());
                widgets.add(Widgets.createSlot(new Point(bounds.x + CreateBrowserRecipes.Display.outputX(i) + 1,
                    bounds.y + CreateBrowserRecipes.Display.outputY(i) + 1)).entry(stack).markOutput());
            }
            return widgets;
        }
    }
}
