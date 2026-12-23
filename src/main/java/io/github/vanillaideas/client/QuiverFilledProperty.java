package io.github.vanillaideas.client;

import com.mojang.serialization.MapCodec;
import io.github.vanillaideas.quiver.Quivers;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Selects the filled quiver sprite when >= 1 arrow is stored inside. */
@Environment(EnvType.CLIENT)
public record QuiverFilledProperty() implements ConditionalItemModelProperty {
    public static final MapCodec<QuiverFilledProperty> CODEC = MapCodec.unit(new QuiverFilledProperty());

    @Override
    public boolean get(ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity entity,
                       int seed, ItemDisplayContext context) {
        return Quivers.hasItems(stack);
    }

    @Override
    public MapCodec<QuiverFilledProperty> type() {
        return CODEC;
    }
}
