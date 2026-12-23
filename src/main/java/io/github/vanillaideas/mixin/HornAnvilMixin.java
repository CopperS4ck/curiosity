package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.raider.RaiderContent;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AnvilMenu.class)
abstract class HornAnvilMixin {
    @WrapOperation(method = "createResult", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/ItemStack;isDamageableItem()Z"))
    private boolean vanillaIdeas$skipHornRepair(ItemStack stack, Operation<Boolean> original) {
        return !stack.is(RaiderContent.RAIDERS_HORN) && original.call(stack);
    }
}
