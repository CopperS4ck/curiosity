package io.github.vanillaideas.fletching;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import java.util.List;
import net.minecraft.recipebook.ServerPlaceRecipe;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Prediction;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.inventory.RecipeBookType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.Blocks;

public final class FletchingMenu extends RecipeBookMenu {
    private static final int RESULT = 3;
    private static final int INVENTORY = 4;
    private static final int HOTBAR = INVENTORY + 27;
    private static final int END = INVENTORY + 36;
    private final SimpleContainer ingredients = new SimpleContainer(3) {
        @Override
        public void setChanged() {
            super.setChanged();
            if (!placingRecipe) {
                refreshResult();
            }
        }
    };
    private final SimpleContainer output = new SimpleContainer(1);
    private final ContainerLevelAccess access;
    private RecipeManager cachedRecipeManager;
    private List<FletchingRecipe> shiftRecipes = List.of();
    private boolean placingRecipe;

    public FletchingMenu(int id, Inventory inventory) {
        this(id, inventory, ContainerLevelAccess.NULL);
    }

    public FletchingMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        super(Fletching.MENU, id);
        this.access = access;
        addIngredientSlot(0, 27, 65);
        addIngredientSlot(1, 48, 44);
        addIngredientSlot(2, 69, 23);
        addSlot(new Slot(output, 0, 133, 44, Slot.Section.RESULT) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public boolean mayPickup(Player player) { return stillValid(player); }

            @Override
            public ItemStack remove(int amount) {
                return super.remove(getItem().getCount());
            }

            @Override
            public void onTake(Player player, ItemStack stack) {
                if (player.level() instanceof ServerLevel) {
                    consumeIngredients(player);
                }
            }
        });
        addStandardInventorySlots(inventory, 8, 99);
    }

    private void addIngredientSlot(int index, int x, int y) {
        addSlot(new Slot(ingredients, index, x, y, Slot.Section.INPUT));
    }

    public List<Slot> inputSlots() {
        return List.of(getSlot(0), getSlot(1), getSlot(2));
    }

    public Slot resultSlot() {
        return getSlot(RESULT);
    }

    @Override
    public PostPlaceAction handlePlacement(boolean useMaxItems, boolean allowDroppingItemsToClear,
                                           RecipeHolder<?> recipe, ServerLevel level, Inventory inventory) {
        if (!(recipe.value() instanceof FletchingRecipe)) {
            return PostPlaceAction.NOTHING;
        }
        @SuppressWarnings("unchecked")
        RecipeHolder<FletchingRecipe> typed = (RecipeHolder<FletchingRecipe>) recipe;
        placingRecipe = true;
        try {
            List<Slot> inputs = inputSlots();
            return ServerPlaceRecipe.placeRecipe(
                new ServerPlaceRecipe.CraftingMenuAccess<>() {
                    @Override
                    public void fillCraftSlotsStackedContents(StackedItemContents contents) {
                        FletchingMenu.this.fillCraftSlotsStackedContents(contents);
                    }

                    @Override
                    public void clearCraftingContent() {
                        ingredients.clearContent();
                        output.clearContent();
                    }

                    @Override
                    public boolean recipeMatches(RecipeHolder<FletchingRecipe> candidate) {
                        return candidate.value().matches(
                            new FletchingRecipe.Input(ingredients.getItem(0), ingredients.getItem(1), ingredients.getItem(2)),
                            level
                        );
                    }
                },
                3, 1, inputs, inputs, inventory, typed, useMaxItems, allowDroppingItemsToClear
            );
        } finally {
            placingRecipe = false;
            refreshResult();
        }
    }

    @Override
    public void fillCraftSlotsStackedContents(StackedItemContents stackedContents) {
        for (int i = 0; i < RESULT; i++) {
            stackedContents.accountSimpleStack(ingredients.getItem(i));
        }
    }

    @Override
    public RecipeBookType getRecipeBookType() {
        return RecipeBookType.CRAFTING;
    }

    private void refreshResult() {
        access.execute((level, pos) -> {
            if (!(level instanceof ServerLevel serverLevel)) {
                return;
            }
            var input = new FletchingRecipe.Input(ingredients.getItem(0), ingredients.getItem(1), ingredients.getItem(2));
            ItemStack result = ItemStack.EMPTY;
            if (!input.fletching().isEmpty() && !input.shaft().isEmpty() && !input.tip().isEmpty()) {
                var recipe = serverLevel.getServer().getRecipeManager().getRecipeFor(Fletching.RECIPE_TYPE, input, level);
                result = recipe.map(holder -> holder.value().assemble(input)).orElse(ItemStack.EMPTY);
            }
            output.setItem(0, result.isItemEnabled(level.enabledFeatures()) ? result : ItemStack.EMPTY);
            broadcastChanges();
        });
    }

    private void consumeIngredients(Player player) {
        for (int i = 0; i < RESULT; i++) {
            ItemStack ingredient = ingredients.getItem(i);
            var remainder = ingredient.getItem().getCraftingRemainder();
            ingredient.shrink(1);
            if (remainder != null) {
                player.getInventory().placeItemBackInInventory(remainder.create(), Prediction.SERVER_ONLY);
            }
        }
        ingredients.setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        if (!IdeasConfig.forPlayer(player, Feature.FLETCHING)) return false;
        return stillValid(access, player, Blocks.FLETCHING_TABLE);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        access.execute((level, pos) -> clearContainer(player, ingredients));
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != output && super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        if (!(player.level() instanceof ServerLevel level) || !stillValid(player)) {
            return ItemStack.EMPTY;
        }
        Slot slot = getSlot(slotIndex);
        ItemStack stack = slot.getItem();
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack original = stack.copy();
        if (slotIndex == RESULT) {
            if (!hasRoomForBatch(stack) || !moveItemStackTo(stack, INVENTORY, END, true)) {
                return ItemStack.EMPTY;
            }
            slot.onTake(player, original);
            return original;
        }

        boolean moved;
        if (slotIndex < RESULT) {
            moved = moveItemStackTo(stack, INVENTORY, END, false);
        } else {
            moved = moveToIngredients(level, stack);
            if (!moved) {
                moved = slotIndex < HOTBAR ? moveItemStackTo(stack, HOTBAR, END, false)
                    : moveItemStackTo(stack, INVENTORY, HOTBAR, false);
            }
        }
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY, original);
        } else {
            slot.setChanged();
        }
        return original;
    }

    private boolean moveToIngredients(ServerLevel level, ItemStack stack) {
        RecipeManager recipes = level.getServer().getRecipeManager();
        if (cachedRecipeManager != recipes) {
            shiftRecipes = recipes.getRecipes().stream()
                .map(entry -> entry.value())
                .filter(FletchingRecipe.class::isInstance)
                .map(FletchingRecipe.class::cast)
                .toList();
            cachedRecipeManager = recipes;
        }
        int roles = 0;
        for (FletchingRecipe recipe : shiftRecipes) {
            for (int role = 0; role < RESULT; role++) {
                if (recipe.ingredient(role).test(stack)) {
                    roles |= 1 << role;
                }
            }
        }
        for (int role = 0; role < RESULT; role++) {
            if ((roles & (1 << role)) != 0 && moveItemStackTo(stack, role, role + 1, false)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasRoomForBatch(ItemStack stack) {
        int remaining = stack.getCount();
        for (int i = INVENTORY; i < END && remaining > 0; i++) {
            Slot slot = getSlot(i);
            ItemStack existing = slot.getItem();
            if (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, stack)) {
                remaining -= slot.getMaxStackSize(stack) - existing.getCount();
            }
        }
        return remaining <= 0;
    }
}
