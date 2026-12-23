package io.github.vanillaideas.endersent;

import io.github.vanillaideas.VanillaIdeas;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record EyeSleepThreats(List<Integer> entityIds) implements CustomPacketPayload {
    public static final int LIMIT = 256;
    public static final Type<EyeSleepThreats> TYPE = new Type<>(VanillaIdeas.id("eye_sleep_threats"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EyeSleepThreats> CODEC =
        StreamCodec.composite(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(LIMIT)),
            EyeSleepThreats::entityIds, EyeSleepThreats::new);

    @Override public Type<EyeSleepThreats> type() { return TYPE; }
}
