package io.github.vanillaideas.mixin;

import io.github.vanillaideas.raider.RaiderContent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(RepairItemRecipe.class)
abstract class HornCraftingRepairMixin {
    @Inject(method = "canCombine", at = @At("HEAD"), cancellable = true)
    private static void vanillaIdeas$skipHornRepair(ItemStack first, ItemStack second, CallbackInfoReturnable<Boolean> callback) {
        if (first.is(RaiderContent.RAIDERS_HORN)) {
            callback.setReturnValue(false);
        }
    }
}
