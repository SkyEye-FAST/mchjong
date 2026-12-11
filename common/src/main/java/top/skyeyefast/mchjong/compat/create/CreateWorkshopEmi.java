package top.skyeyefast.mchjong.compat.create;

import top.skyeyefast.mchjong.platform.ItemRegistry;
import top.skyeyefast.mchjong.platform.ResourceIds;
import java.util.ArrayList;
import java.util.List;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import top.skyeyefast.mchjong.client.MahjongUi;

@EmiEntrypoint
public final class CreateWorkshopEmi implements EmiPlugin {
    @Override public void register(EmiRegistry registry) {
        if (!ItemRegistry.containsKey(ResourceIds.of("mchjong", "mahjong_printing_plate")) || Minecraft.getInstance().level == null) return;
        var category = new EmiRecipeCategory(ResourceIds.of("mchjong", "create_workshop"), EmiStack.of(CreateCompat.PRINTING_PLATE)) {
            @Override public Component getName() { return Component.translatable("browser.mchjong.create"); }
        };
        registry.addCategory(category);
        var displays = new ArrayList<>(CreateWorkshopDisplays.dynamic());
        var staticRecipes = CreateWorkshopDisplays.staticRecipes(Minecraft.getInstance().level);
        var ids = staticRecipes.stream().map(CreateWorkshopDisplays.Display::id).collect(java.util.stream.Collectors.toSet());
        registry.removeRecipes(recipe -> !(recipe instanceof WorkshopRecipe) && ids.contains(recipe.getId()));
        displays.addAll(staticRecipes);
        for (var display : displays) registry.addRecipe(new WorkshopRecipe(category, display));
    }

    private static EmiIngredient ingredient(List<ItemStack> stacks) {
        return EmiIngredient.of(stacks.stream().map(EmiStack::of).toList());
    }

    private record WorkshopRecipe(EmiRecipeCategory category, CreateWorkshopDisplays.Display display) implements EmiRecipe {
        @Override public EmiRecipeCategory getCategory() { return category; }
        @Override public ResourceLocation getId() { return display.id(); }
        @Override public List<EmiIngredient> getInputs() {
            return display.inputs().stream().map(CreateWorkshopEmi::ingredient).toList();
        }
        @Override public List<EmiStack> getOutputs() { return display.outputs().stream().map(EmiStack::of).toList(); }
        @Override public List<EmiIngredient> getCatalysts() {
            return display.catalysts().stream().<EmiIngredient>map(EmiStack::of).toList();
        }
        @Override public int getDisplayWidth() { return 178; }
        @Override public int getDisplayHeight() { return display.displayHeight(); }
        @Override public boolean supportsRecipeTree() { return false; }
        @Override public void addWidgets(WidgetHolder widgets) {
            int height = getDisplayHeight();
            widgets.addDrawable(0, 0, 178, height, (graphics, mouseX, mouseY, delta) -> {
                var font = Minecraft.getInstance().font;
                MahjongUi.panel(graphics, 0, 0, 178, height);
                MahjongUi.text(graphics, font, display.title(), 4, 5, 170, MahjongUi.TEXT, false);
                if (display.isSequenced()) {
                    if (display.loops() > 1) {
                        MahjongUi.text(graphics, font, Component.translatable("browser.mchjong.create.loops", display.loops()),
                            6, display.loopsY(), 166, MahjongUi.TEXT, false);
                    }
                } else {
                    CreateWorkshopAnimation.render(graphics, display, 0, 0);
                }
                graphics.drawString(font, "→", display.arrowX(), display.arrowY(), MahjongUi.ACCENT, false);
            });
            if (display.isSequenced()) {
                widgets.addSlot(ingredient(display.base()), display.stepX(0), display.stepY(0));
                for (int i = 0; i < display.steps().size(); i++) {
                    var step = display.steps().get(i);
                    int sx = display.stepX(i + 1), sy = display.stepY(i + 1);
                    if (step.hasInput()) widgets.addSlot(ingredient(step.items()), sx, sy)
                        .appendTooltip(step.machine().getHoverName());
                    else widgets.addSlot(EmiStack.of(step.machine()), sx, sy).drawBack(false);
                }
            } else {
                for (int i = 0; i < display.inputs().size(); i++)
                    widgets.addSlot(ingredient(display.inputs().get(i)), 4 + i % 3 * 18, 23 + i / 3 * 18);
            }
            for (int i = 0; i < display.outputs().size(); i++)
                widgets.addSlot(EmiStack.of(display.outputs().get(i)),
                    display.outputBaseX() + i % 2 * 18, display.outputBaseY() + i / 2 * 18).recipeContext(this);
        }
    }
}
