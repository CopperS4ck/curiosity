package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.vanillaideas.FangCrafting;
import java.util.Optional;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.CrafterBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CrafterBlock.class)
abstract class CrafterBlockMixin {
    // The automatic crafter has no player whose advancement can authorize the recipe.
    @ModifyReturnValue(method = "getPotentialResults", at = @At("RETURN"))
    private static Optional<RecipeHolder<CraftingRecipe>> vanillaIdeas$excludeFang(
        Optional<RecipeHolder<CraftingRecipe>> result) {
        return result.filter(recipe -> !FangCrafting.isFangRecipe(recipe));
    }
}
