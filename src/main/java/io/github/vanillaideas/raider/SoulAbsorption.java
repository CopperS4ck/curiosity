package io.github.vanillaideas.raider;

import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public record SoulAbsorption(int playerId, Vec3 origin, boolean mainHand) implements CustomPacketPayload {
    public static final Type<SoulAbsorption> TYPE = new Type<>(VanillaIdeas.id("soul_absorption"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SoulAbsorption> CODEC = StreamCodec.of((buf, event) -> {
        buf.writeVarInt(event.playerId());
        buf.writeDouble(event.origin().x);
        buf.writeDouble(event.origin().y);
        buf.writeDouble(event.origin().z);
        buf.writeBoolean(event.mainHand());
    }, buf -> new SoulAbsorption(buf.readVarInt(), new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
        buf.readBoolean()));

    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
    }

    static void send(ServerPlayer player, LivingEntity victim, boolean mainHand) {
        var event = new SoulAbsorption(player.getId(), new Vec3(victim.getX(), victim.getY(0.5), victim.getZ()), mainHand);
        if (ServerPlayNetworking.canSend(player, TYPE)) {
            ServerPlayNetworking.send(player, event);
        }
        for (ServerPlayer observer : PlayerLookup.tracking(player)) {
            if (observer != player && observer.distanceToSqr(victim) <= 48 * 48 && ServerPlayNetworking.canSend(observer, TYPE)) {
                ServerPlayNetworking.send(observer, event);
            }
        }
    }

    @Override
    public Type<SoulAbsorption> type() {
        return TYPE;
    }
}
