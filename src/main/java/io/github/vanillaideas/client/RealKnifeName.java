package io.github.vanillaideas.client;

import com.mojang.serialization.MapCodec;
import io.github.vanillaideas.VenomFang;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public record RealKnifeName() implements ConditionalItemModelProperty {
    public static final MapCodec<RealKnifeName> CODEC = MapCodec.unit(new RealKnifeName());

    @Override
    public boolean get(ItemStack stack, ClientLevel level, LivingEntity entity, int seed, ItemDisplayContext context) {
        return VenomFang.isRealKnife(stack);
    }

    @Override
    public MapCodec<RealKnifeName> type() {
        return CODEC;
    }
}
