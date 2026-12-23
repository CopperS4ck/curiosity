package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.raider.RaiderContent;
import java.util.ArrayList;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "visuality.registry.ShinyBlockRegistry", remap = false)
abstract class VisualityRubyMixin {
    @Shadow @Final private static ArrayList<BlockBehaviour> BLOCKS;

    @Inject(method = "reload", at = @At("RETURN"), require = 0)
    private static void vanillaIdeas$addRubyOres(CallbackInfo ci) {
        if (!BLOCKS.contains(RaiderContent.RUBY_ORE)) BLOCKS.add(RaiderContent.RUBY_ORE);
        if (!BLOCKS.contains(RaiderContent.RUBY_STONE_ORE)) BLOCKS.add(RaiderContent.RUBY_STONE_ORE);
        if (!BLOCKS.contains(RaiderContent.RUBY_DEEPSLATE_ORE)) BLOCKS.add(RaiderContent.RUBY_DEEPSLATE_ORE);
    }
}
