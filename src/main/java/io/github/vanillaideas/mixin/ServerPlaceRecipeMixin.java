package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.FangCrafting;
import net.minecraft.core.Holder;
import net.minecraft.recipebook.ServerPlaceRecipe;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlaceRecipe.class)
abstract class ServerPlaceRecipeMixin {
    @Unique private Ingredient vanillaIdeas$requiredPotion;

    // Vanilla recipe-book placement identifies items by holder, losing the potion component.
    @Inject(method = "tryPlaceRecipe", at = @At("HEAD"))
    private void vanillaIdeas$readFangIngredient(RecipeHolder<?> recipe, StackedItemContents available,
                                                CallbackInfoReturnable<?> callback) {
        if (FangCrafting.isFangRecipe(recipe)) {
            vanillaIdeas$requiredPotion = recipe.value().placementInfo().ingredients().getFirst();
        }
    }

    @Inject(method = "tryPlaceRecipe", at = @At("RETURN"))
    private void vanillaIdeas$clearFangIngredient(RecipeHolder<?> recipe, StackedItemContents available,
                                                  CallbackInfoReturnable<?> callback) {
        vanillaIdeas$requiredPotion = null;
    }

    @WrapOperation(method = "moveItemToGrid", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/player/Inventory;findSlotMatchingCraftingIngredient(Lnet/minecraft/core/Holder;Lnet/minecraft/world/item/ItemStack;)I"))
    private int vanillaIdeas$findStrongPoison(Inventory inventory, Holder<Item> item, ItemStack existing,
                                            Operation<Integer> vanilla) {
        if (vanillaIdeas$requiredPotion == null || item.value() != Items.POTION) {
            return vanilla.call(inventory, item, existing);
        }
        var slots = inventory.getNonEquipmentItems();
        for (int index = 0; index < slots.size(); index++) {
            ItemStack candidate = slots.get(index);
            if (vanillaIdeas$requiredPotion.test(candidate) && Inventory.isUsableForCrafting(candidate)
                && (existing.isEmpty() || ItemStack.isSameItemSameComponents(existing, candidate))) {
                return index;
            }
        }
        return -1;
    }
}
