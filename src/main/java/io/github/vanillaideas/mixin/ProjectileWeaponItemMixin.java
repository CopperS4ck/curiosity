package io.github.vanillaideas.mixin;

import io.github.vanillaideas.arrow.ModArrows;
import io.github.vanillaideas.arrow.PouchArrowItem;
import io.github.vanillaideas.quiver.Quivers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ProjectileWeaponItem.class)
abstract class ProjectileWeaponItemMixin {
    @Inject(method = "useAmmo", at = @At("HEAD"), cancellable = true)
    private static void vanillaIdeas$transferPouchAmmo(ItemStack weapon, ItemStack ammo, LivingEntity shooter,
                                                      boolean sideShot, CallbackInfoReturnable<ItemStack> result) {
        if (!(shooter.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (ammo.is(ModArrows.POUCH) && PouchArrowItem.hasItems(ammo)) {
            if (sideShot) {
                ItemStack copy = ammo.copyWithCount(1);
                PouchArrowItem.clear(copy);
                copy.set(DataComponents.INTANGIBLE_PROJECTILE, Unit.INSTANCE);
                result.setReturnValue(copy);
                return;
            }

            // A filled pouch transfers real items even when the shooter has infinite ammo.
            ItemStack fired = ammo.split(1);
            if (ammo.isEmpty() && shooter instanceof Player player) {
                player.getInventory().removeItem(ammo);
            }
            result.setReturnValue(fired);
            return;
        }

        if (shooter instanceof Player player && !ammo.isEmpty()) {
            ItemStack quiver = Quivers.findEquippedQuiver(player);
            if (!quiver.isEmpty() && !vanillaIdeas$isHeldOrInInventoryByRef(player, ammo)) {
                int ammoToUse = !sideShot && !player.hasInfiniteMaterials()
                    ? EnchantmentHelper.processAmmoUse(serverLevel, weapon, ammo, 1)
                    : 0;
                if (ammoToUse <= 0) {
                    ItemStack copy = ammo.copyWithCount(1);
                    copy.set(DataComponents.INTANGIBLE_PROJECTILE, Unit.INSTANCE);
                    result.setReturnValue(copy);
                    return;
                }
                ItemStack consumed = Quivers.consumeMatchingArrow(quiver, ammo, ammoToUse);
                if (!consumed.isEmpty()) {
                    Quivers.commitEquippedQuiver(player, quiver);
                    result.setReturnValue(consumed);
                }
            }
        }
    }

    @Unique
    private static boolean vanillaIdeas$isHeldOrInInventoryByRef(Player player, ItemStack stack) {
        if (player.getMainHandItem() == stack || player.getOffhandItem() == stack) {
            return true;
        }
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i) == stack) {
                return true;
            }
        }
        return false;
    }
}
