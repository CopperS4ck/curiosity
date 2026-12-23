package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.EyeDetection;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.tr7zw.entityculling.util.NMSCullingHelper", remap = false)
abstract class EyeEntityCullingMixin {
    @Inject(method = "ignoresCulling", at = @At("HEAD"), cancellable = true, require = 0)
    private static void vanillaIdeas$keepEyeTargetAnimating(Entity entity, CallbackInfoReturnable<Boolean> callback) {
        // EntityCulling uses this same check before both cheap ticking and skipping render extraction.
        if (EyeDetection.hasAnyOutline() && EyeDetection.outline(entity) != 0) callback.setReturnValue(true);
    }
}
