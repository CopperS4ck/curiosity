package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.vanillaideas.raider.RaiderEnchantments;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LocalPlayer.class)
abstract class AgilityMovementMixin {
    @ModifyReturnValue(method = "itemUseSpeedMultiplier", at = @At("RETURN"))
    private float vanillaIdeas$agility(float speed) {
        return RaiderEnchantments.agilitySpeed((LocalPlayer) (Object) this, speed);
    }
}
