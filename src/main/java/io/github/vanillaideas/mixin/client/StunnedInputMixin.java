package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.bracer.Bracers;
import io.github.vanillaideas.client.EndersentEyeClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
abstract class StunnedInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("TAIL"))
    private void vanillaIdeas$pauseStunnedInput(CallbackInfo callback) {
        var player = Minecraft.getInstance().player;
        if (player != null && Bracers.isStunned(player)) {
            keyPresses = Input.EMPTY;
            moveVector = Vec2.ZERO;
        } else if (EndersentEyeClient.isViewing() && keyPresses.shift()) {
            keyPresses = new Input(keyPresses.forward(), keyPresses.backward(), keyPresses.left(),
                keyPresses.right(), keyPresses.jump(), false, keyPresses.sprint());
        }
    }
}
