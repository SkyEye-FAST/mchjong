package top.skyeyefast.mchjong.compat.create;

import java.util.List;
import com.simibubi.create.AllBlocks;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import top.skyeyefast.mchjong.platform.ItemRegistry;
import top.skyeyefast.mchjong.platform.ResourceIds;
import net.minecraft.world.item.ItemStack;
import top.skyeyefast.mchjong.client.MahjongUi;

@EmiEntrypoint
public final class CreateWorkshopEmi implements EmiPlugin {
    @Override public void register(EmiRegistry registry) {
        if (!ItemRegistry.containsKey(ResourceIds.of("mchjong", "mahjong_printing_plate")) || Minecraft.getInstance().level == null) return;
        var category = new EmiRecipeCategory(ResourceIds.of("mchjong", "create_workshop"),
            EmiStack.of(CreateCompat.PRINTING_PLATE)) {
                @Override public Component getName() { return Component.translatable("browser.mchjong.create"); }
            };
        registry.addCategory(category);
        registry.addWorkstation(category, EmiStack.of(AllBlocks.MECHANICAL_PRESS.get()));
        registry.addWorkstation(category, EmiStack.of(AllBlocks.BASIN.get()));
        for (var display : CreateWorkshopDisplays.workshop()) registry.addRecipe(new WorkshopRecipe(category, display));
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
        @Override public List<EmiStack> getOutputs() {
            return display.outputs().stream().flatMap(List::stream).map(EmiStack::of).toList();
        }
        @Override public List<EmiIngredient> getCatalysts() {
            return List.of(EmiStack.of(AllBlocks.MECHANICAL_PRESS.get()), EmiStack.of(AllBlocks.BASIN.get()));
        }
        @Override public int getDisplayWidth() { return 178; }
        @Override public int getDisplayHeight() { return 80; }
        @Override public boolean supportsRecipeTree() { return false; }

        @Override public void addWidgets(WidgetHolder widgets) {
            widgets.addDrawable(0, 0, 178, 80, (graphics, mouseX, mouseY, delta) -> {
                var font = Minecraft.getInstance().font;
                MahjongUi.panel(graphics, 0, 0, 178, 80);
                MahjongUi.text(graphics, font, display.title(), 4, 5, 170, MahjongUi.TEXT, false);
                CreateWorkshopAnimation.render(graphics, 0, 0);
                graphics.drawString(font, "→", 105, 49, MahjongUi.ACCENT, false);
            });
            for (int i = 0; i < display.inputs().size(); i++)
                widgets.addSlot(ingredient(display.inputs().get(i)), 4 + i % 3 * 18, 23 + i / 3 * 18);
            for (int i = 0; i < display.outputs().size(); i++)
                widgets.addSlot(ingredient(display.outputs().get(i)), 125 + i % 2 * 18, 32 + i / 2 * 18).recipeContext(this);
        }
    }
}
