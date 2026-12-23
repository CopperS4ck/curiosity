package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.vanillaideas.weather.Levethite;
import net.minecraft.world.item.alchemy.PotionContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(PotionContents.class)
abstract class LevitationArrowDurationMixin {
    @ModifyVariable(method = "forEachEffect", at = @At("HEAD"), argsOnly = true)
    private float vanillaIdeas$levitationArrowEffect(float scale) {
        return Levethite.arrowDurationScale((PotionContents) (Object) this, scale);
    }

    @ModifyExpressionValue(method = "addToTooltip", at = @At(value = "INVOKE", target = "Ljava/lang/Float;floatValue()F"))
    private float vanillaIdeas$levitationArrowTooltip(float scale) {
        return Levethite.arrowDurationScale((PotionContents) (Object) this, scale);
    }
}
