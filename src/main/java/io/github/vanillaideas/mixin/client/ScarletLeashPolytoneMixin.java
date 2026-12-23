package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.vanillaideas.client.ScarletLeashRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "net.mehvahdjukaar.polytone.PolytoneRenderTypes", remap = false)
abstract class ScarletLeashPolytoneMixin {
    @WrapOperation(method = "addLeashVertexPair", at = @At(value = "INVOKE",
        target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;setColor(FFFF)Lcom/mojang/blaze3d/vertex/VertexConsumer;"),
        require = 0)
    private static VertexConsumer vanillaIdeas$colorTexturedLeash(VertexConsumer consumer, float red, float green,
            float blue, float alpha, Operation<VertexConsumer> original,
            @Local(argsOnly = true) EntityRenderState.LeashState state,
            @Local(argsOnly = true) int segment, @Local(argsOnly = true) boolean backwards) {
        if (((ScarletLeashRenderState) state).vanillaIdeas$isScarlet()) {
            float shade = segment % 2 == (backwards ? 1 : 0) ? 0.7F : 1.0F;
            return original.call(consumer, shade * (249 / 255.0F), shade * (74 / 255.0F), shade * (90 / 255.0F), alpha);
        }
        return original.call(consumer, red, green, blue, alpha);
    }
}
