package io.github.vanillaideas.client;

import com.mojang.serialization.MapCodec;
import io.github.vanillaideas.endersent.EndersentEyeData;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Item model property selecting the purple active Eye texture while linked to a world entity.
 */
public record EndersentEyeActiveProperty(Mode mode) implements ConditionalItemModelProperty {
    public enum Mode { ACTIVE, VIEWING, SEARCH }

    public static final MapCodec<EndersentEyeActiveProperty> CODEC = MapCodec.unit(new EndersentEyeActiveProperty(Mode.ACTIVE));
    public static final MapCodec<EndersentEyeActiveProperty> VIEWING = MapCodec.unit(new EndersentEyeActiveProperty(Mode.VIEWING));
    public static final MapCodec<EndersentEyeActiveProperty> SEARCH = MapCodec.unit(new EndersentEyeActiveProperty(Mode.SEARCH));

    @Override
    public boolean get(
        ItemStack stack,
        @Nullable ClientLevel level,
        @Nullable LivingEntity entity,
        int seed,
        ItemDisplayContext context
    ) {
        if (!EndersentEyeData.isActive(stack)) return false;
        return switch (mode) {
            case ACTIVE -> true;
            case VIEWING -> EndersentEyeClient.isViewingLocalStack(stack);
            case SEARCH -> EndersentEyeClient.usesSearchTexture(stack);
        };
    }

    @Override
    public MapCodec<EndersentEyeActiveProperty> type() {
        return switch (mode) {
            case ACTIVE -> CODEC;
            case VIEWING -> VIEWING;
            case SEARCH -> SEARCH;
        };
    }
}
