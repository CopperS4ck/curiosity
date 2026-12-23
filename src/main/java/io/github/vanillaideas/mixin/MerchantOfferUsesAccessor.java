package io.github.vanillaideas.mixin;

import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MerchantOffer.class)
public interface MerchantOfferUsesAccessor {
    @Accessor("uses")
    void vanillaIdeas$setUses(int uses);
}
