package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.vanillaideas.belt.ToolBelts;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Predicate;

/** Allows mods like Zoomify that query Inventory.contains to detect spyglasses, compasses, etc. inside the Tool Belt. */
@Mixin(Inventory.class)
abstract class InventoryBeltLookupMixin {
    @Shadow @Final public Player player;

    @ModifyReturnValue(method = "contains(Lnet/minecraft/world/item/ItemStack;)Z", at = @At("RETURN"))
    private boolean vanillaIdeas$checkBeltStack(boolean found, ItemStack stack) {
        return found || ToolBelts.contains(player, stack);
    }

    @ModifyReturnValue(method = "contains(Lnet/minecraft/tags/TagKey;)Z", at = @At("RETURN"))
    private boolean vanillaIdeas$checkBeltTag(boolean found, TagKey<Item> tag) {
        return found || ToolBelts.contains(player, tag);
    }

    @ModifyReturnValue(method = "contains(Ljava/util/function/Predicate;)Z", at = @At("RETURN"))
    private boolean vanillaIdeas$checkBeltPredicate(boolean found, Predicate<ItemStack> predicate) {
        return found || ToolBelts.matchesAnyBeltItem(player, predicate);
    }
}
