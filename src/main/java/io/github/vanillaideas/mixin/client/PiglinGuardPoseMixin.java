package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.bracer.BruteParry;
import io.github.vanillaideas.client.BracerLayer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.client.renderer.entity.PiglinRenderer;
import net.minecraft.client.renderer.entity.state.PiglinRenderState;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@SuppressWarnings("UnstableApiUsage")
@Mixin(PiglinRenderer.class)
abstract class PiglinGuardPoseMixin {
    @Unique private static final AttachmentType<BracerLayer.GuardBlend> vanillaIdeas$BLEND =
        AttachmentRegistry.create(VanillaIdeas.id("client_brute_guard_blend"));

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/monster/piglin/AbstractPiglin;Lnet/minecraft/client/renderer/entity/state/PiglinRenderState;F)V",
        at = @At("TAIL"))
    private void vanillaIdeas$extractGuard(AbstractPiglin entity, PiglinRenderState state, float partialTicks,
                                          CallbackInfo callback) {
        float progress = 0.0F;
        if (entity instanceof PiglinBrute brute) {
            boolean guarding = BruteParry.hasGuardSignal(brute);
            BracerLayer.GuardBlend blend = brute.getAttached(vanillaIdeas$BLEND);
            if (blend == null && guarding) {
                blend = new BracerLayer.GuardBlend(brute.tickCount + partialTicks);
                brute.setAttached(vanillaIdeas$BLEND, blend);
            }
            if (blend != null) {
                progress = blend.advance(brute.tickCount + partialTicks, guarding,
                    BruteParry.RAISE_TICKS, BruteParry.RAISE_TICKS);
                if (!guarding && progress == 0.0F) {
                    brute.removeAttached(vanillaIdeas$BLEND);
                }
            }
        }
        state.setData(BracerLayer.BRUTE_GUARD, progress);
    }
}
