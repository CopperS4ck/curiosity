package io.github.vanillaideas.client;

import io.github.vanillaideas.fletching.Fletching;
import io.github.vanillaideas.fletching.FletchingMenu;
import io.github.vanillaideas.mixin.client.GhostSlotsAccessor;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.client.gui.screens.recipebook.GhostSlots;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;

public final class FletchingRecipeBookComponent extends RecipeBookComponent<FletchingMenu> {
    private static final WidgetSprites FILTER_BUTTON_SPRITES = new WidgetSprites(
        Identifier.withDefaultNamespace("recipe_book/filter_enabled"),
        Identifier.withDefaultNamespace("recipe_book/filter_disabled"),
        Identifier.withDefaultNamespace("recipe_book/filter_enabled_highlighted"),
        Identifier.withDefaultNamespace("recipe_book/filter_disabled_highlighted")
    );
    private static final Component ONLY_CRAFTABLES_TOOLTIP = Component.translatable("gui.recipebook.toggleRecipes.craftable");
    private static final List<TabInfo> TABS = List.of(new TabInfo(Items.ARROW, Fletching.BOOK_CATEGORY));
    private GhostSlotsAccessor preview;

    public FletchingRecipeBookComponent(FletchingMenu menu) {
        super(menu, TABS);
    }

    @Override
    protected boolean isCraftingSlot(Slot slot) {
        return slot.index <= 3;
    }

    private static boolean isFletchingDisplay(RecipeDisplay display) {
        return display instanceof ShapedCraftingRecipeDisplay shaped
            && shaped.width() == 3 && shaped.height() == 3
            && shaped.craftingStation() instanceof SlotDisplay.ItemSlotDisplay station
            && station.item().value() == Items.FLETCHING_TABLE;
    }

    @Override
    protected void fillGhostRecipe(GhostSlots ghostSlots, RecipeDisplay recipe, ContextMap context) {
        var accessor = (GhostSlotsAccessor) ghostSlots;
        preview = accessor;
        accessor.vanillaIdeas$setResult(menu.resultSlot(), context, recipe.result());
        if (recipe instanceof ShapedCraftingRecipeDisplay shaped && shaped.ingredients().size() == 9) {
            // Shaped display places the 3 diagonal slots at bottom-left (6), center (4), top-right (2).
            List<Slot> inputs = menu.inputSlots();
            accessor.vanillaIdeas$setInput(inputs.get(0), context, shaped.ingredients().get(6));
            accessor.vanillaIdeas$setInput(inputs.get(1), context, shaped.ingredients().get(4));
            accessor.vanillaIdeas$setInput(inputs.get(2), context, shaped.ingredients().get(2));
        }
    }

    boolean hasPreview(Slot slot) {
        return preview != null && preview.vanillaIdeas$ingredients().containsKey(slot);
    }

    @Override
    public void extractGhostRecipe(GuiGraphicsExtractor graphics, int x, int y, boolean biggerResultSlot) {
        if (preview != null) {
            preview.vanillaIdeas$ingredients().keySet().removeIf(Slot::hasItem);
        }
        super.extractGhostRecipe(graphics, x, y, biggerResultSlot);
    }

    @Override
    protected WidgetSprites getFilterButtonTextures() {
        return FILTER_BUTTON_SPRITES;
    }

    @Override
    protected Component getRecipeFilterName() {
        return ONLY_CRAFTABLES_TOOLTIP;
    }

    @Override
    protected void selectMatchingRecipes(RecipeCollection collection, StackedItemContents stackedContents) {
        collection.selectRecipes(stackedContents, FletchingRecipeBookComponent::isFletchingDisplay);
    }
}
