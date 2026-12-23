package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.lead.ScarletLeads;
import io.github.vanillaideas.client.ScarletLeashRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
abstract class ScarletLeashExtractMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
        at = @At("TAIL"))
    private void vanillaIdeas$extractScarletLead(Entity entity, EntityRenderState state, float partialTick, CallbackInfo callback) {
        if (state.leashStates != null) {
            boolean scarlet = ScarletLeads.isScarlet(entity);
            for (var leash : state.leashStates) ((ScarletLeashRenderState) leash).vanillaIdeas$setScarlet(scarlet);
        }
    }
}
