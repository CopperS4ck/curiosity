package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.FangCrafting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CraftingMenu.class)
abstract class CraftingMenuMixin {
    // All server-side result updates pass here, including recipe-book placement and shift crafting.
    @WrapOperation(method = "slotChangedCraftingGrid", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/inventory/ResultContainer;setRecipeUsed(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/item/crafting/RecipeHolder;)Z"))
    private static boolean vanillaIdeas$requireDiscovery(ResultContainer output, ServerPlayer player,
                                                        RecipeHolder<?> recipe, Operation<Boolean> vanilla) {
        return (!FangCrafting.isFangRecipe(recipe) || FangCrafting.hasDiscoveredFang(player))
            && vanilla.call(output, player, recipe);
    }
}
