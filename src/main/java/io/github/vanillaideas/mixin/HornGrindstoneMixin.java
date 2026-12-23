package io.github.vanillaideas.mixin;

import io.github.vanillaideas.raider.RaiderContent;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GrindstoneMenu.class)
abstract class HornGrindstoneMixin {
    @Inject(method = "mergeItems", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$skipHornRepair(ItemStack first, ItemStack second, CallbackInfoReturnable<ItemStack> callback) {
        if (first.is(RaiderContent.RAIDERS_HORN)) {
            callback.setReturnValue(ItemStack.EMPTY);
        }
    }
}
