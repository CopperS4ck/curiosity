package io.github.vanillaideas.mixin;

import io.github.vanillaideas.weather.FogWeather;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
abstract class FogWeatherOverrideMixin {
    @Inject(method = "setWeatherParameters", at = @At("HEAD"))
    private void vanillaIdeas$replaceFog(int clear, int rain, boolean raining, boolean thunder, CallbackInfo callback) {
        FogWeather.end(((MinecraftServer) (Object) this).overworld());
    }
}
