package top.skyeyefast.mchjong.compat.create;

import java.util.EnumMap;
import java.util.List;
import java.util.stream.Stream;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.BasicEmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

/** Create has no native EMI categories on this loader; JEMI takes precedence when present. */
@EmiEntrypoint
public final class CreateRecipesEmi implements EmiPlugin {
    @Override public void register(EmiRegistry registry) {
        var mods = ModList.get();
        if (!mods.isLoaded("create") || mods.isLoaded("jei") || Minecraft.getInstance().level == null) return;
        var categories = new EnumMap<CreateBrowserRecipes.Category, EmiRecipeCategory>(CreateBrowserRecipes.Category.class);
        Stream.concat(CreateBrowserRecipes.dynamic(), CreateBrowserRecipes.regular(registry.getRecipeManager()))
            .forEach(holder -> register(registry, categories, holder));
    }

    private static void register(EmiRegistry registry, EnumMap<CreateBrowserRecipes.Category, EmiRecipeCategory> categories,
                                 net.minecraft.world.item.crafting.Recipe<?> holder) {
        var display = CreateBrowserRecipes.display(holder);
        if (display == null) return;
        var category = categories.computeIfAbsent(display.category(), kind -> {
            var nativeCategory = new EmiRecipeCategory(kind.id(), EmiStack.of(kind.icon())) {
                @Override public Component getName() { return kind.title(); }
            };
            registry.addCategory(nativeCategory);
            kind.machines().forEach(machine -> registry.addWorkstation(nativeCategory, EmiStack.of(machine)));
            return nativeCategory;
        });
        registry.addRecipe(new Recipe(category, holder.getId(), display));
    }

    private static final class Recipe extends BasicEmiRecipe {
        private final CreateBrowserRecipes.Display display;
        private final List<EmiIngredient> slots;

        private Recipe(EmiRecipeCategory category, ResourceLocation id, CreateBrowserRecipes.Display display) {
            super(category, id, CreateBrowserRecipes.WIDTH, CreateBrowserRecipes.HEIGHT);
            this.display = display;
            this.slots = display.inputs().stream()
                .map(input -> EmiIngredient.of(input.stacks().stream().map(EmiStack::of).toList())).toList();
            for (int i = 0; i < slots.size(); i++) {
                var input = display.inputs().get(i);
                if (input.consumed()) inputs.add(slots.get(i));
                else catalysts.add(slots.get(i));
            }
            outputs = display.outputs().stream().map(output -> EmiStack.of(output.stack()).setChance(output.chance())).toList();
        }

        @Override public boolean supportsRecipeTree() { return false; }

        @Override public void addWidgets(WidgetHolder widgets) {
            widgets.addDrawable(0, 0, width, height, (graphics, mouseX, mouseY, delta) -> {
                var font = Minecraft.getInstance().font;
                graphics.drawString(font, "→", 116, 12, 0x808080, false);
                if (display.loops() > 1)
                    graphics.drawString(font, display.repeat(), 4, 62, 0x808080, false);
            });
            for (int i = 0; i < slots.size(); i++) {
                var input = display.inputs().get(i);
                var slot = widgets.addSlot(slots.get(i), CreateBrowserRecipes.Display.inputX(i), CreateBrowserRecipes.Display.inputY(i))
                    .drawBack(!input.machine()).catalyst(!input.consumed());
                if (input.hint() != null) slot.appendTooltip(input.hint());
            }
            for (int i = 0; i < outputs.size(); i++)
                widgets.addSlot(outputs.get(i), CreateBrowserRecipes.Display.outputX(i), CreateBrowserRecipes.Display.outputY(i))
                    .recipeContext(this);
        }
    }
}
