package io.github.vanillaideas.mixin.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.vanillaideas.client.EndersentEyeClient;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(KeyboardHandler.class)
abstract class EyeSearchKeyMixin {
    @WrapWithCondition(method = "keyPress", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/KeyMapping;click(Lcom/mojang/blaze3d/platform/InputConstants$Key;)V"))
    private boolean vanillaIdeas$ignoreHeldSearchKey(InputConstants.Key key, @Local(argsOnly = true) int action) {
        Minecraft client = Minecraft.getInstance();
        return action != InputConstants.REPEAT || !client.options.keyShift.matches(key)
            || !EndersentEyeClient.canToggleSearch(client);
    }
}
