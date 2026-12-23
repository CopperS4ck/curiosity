package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.client.ScarletLeashRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntityRenderState.LeashState.class)
abstract class ScarletLeashStateMixin implements ScarletLeashRenderState {
    @Unique private boolean vanillaIdeas$scarlet;

    @Override public boolean vanillaIdeas$isScarlet() { return vanillaIdeas$scarlet; }
    @Override public void vanillaIdeas$setScarlet(boolean scarlet) { vanillaIdeas$scarlet = scarlet; }
}
