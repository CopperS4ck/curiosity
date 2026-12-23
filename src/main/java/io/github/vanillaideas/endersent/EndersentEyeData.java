package io.github.vanillaideas.endersent;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.vanillaideas.VanillaIdeas;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * DataComponent stored on an Endersent's Eye while it has an active linked EndersentEyeEntity.
 * Absence of this component represents the dormant (green/gold) item state.
 */
public record EndersentEyeData(UUID linkToken, byte state) {
    public static final byte STATE_ACTIVE = 1;

    public static final Codec<EndersentEyeData> CODEC = RecordCodecBuilder.create(instance ->
        instance.group(
            UUIDUtil.CODEC.fieldOf("link_token").forGetter(EndersentEyeData::linkToken),
            Codec.BYTE.fieldOf("state").forGetter(EndersentEyeData::state)
        ).apply(instance, EndersentEyeData::new)
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, EndersentEyeData> STREAM_CODEC = StreamCodec.composite(
        UUIDUtil.STREAM_CODEC, EndersentEyeData::linkToken,
        ByteBufCodecs.BYTE, EndersentEyeData::state,
        EndersentEyeData::new
    );

    public static final DataComponentType<EndersentEyeData> TYPE = Registry.register(
        BuiltInRegistries.DATA_COMPONENT_TYPE,
        VanillaIdeas.id("endersent_eye_data"),
        DataComponentType.<EndersentEyeData>builder()
            .persistent(CODEC)
            .networkSynchronized(STREAM_CODEC)
            .build()
    );

    public static boolean isActive(ItemStack stack) {
        EndersentEyeData data = stack.get(TYPE);
        return data != null && data.state() == STATE_ACTIVE;
    }

    public static @Nullable UUID getLinkToken(ItemStack stack) {
        EndersentEyeData data = stack.get(TYPE);
        return data != null ? data.linkToken() : null;
    }

    public static void markActive(ItemStack stack, UUID token) {
        stack.set(TYPE, new EndersentEyeData(token, STATE_ACTIVE));
    }

    public static void clear(ItemStack stack) {
        if (stack.has(TYPE)) {
            stack.remove(TYPE);
        }
    }
}
