package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.vanillaideas.belt.ToolBelts;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Predicate;

/** Allows Container.hasAnyMatching queries on a player's Inventory to include Tool Belt utility items cleanly. */
@Mixin(Container.class)
interface ContainerBeltLookupMixin {
    @ModifyReturnValue(method = "hasAnyMatching", at = @At("RETURN"))
    private boolean vanillaIdeas$checkBeltAnyMatching(boolean original, Predicate<ItemStack> predicate) {
        return original || ((Object) this instanceof Inventory inv && ToolBelts.matchesAnyBeltItem(inv.player, predicate));
    }
}
