package io.github.vanillaideas.disc;

import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.phys.Vec3;

public record DiscClip(Identifier sound, Vec3 position) implements CustomPacketPayload {
    public static final Type<DiscClip> TYPE = new Type<>(VanillaIdeas.id("disc_clip"));
    private static final StreamCodec<RegistryFriendlyByteBuf, DiscClip> CODEC = StreamCodec.of(
        (buf, clip) -> {
            buf.writeIdentifier(clip.sound());
            Vec3.STREAM_CODEC.encode(buf, clip.position());
        }, buf -> new DiscClip(buf.readIdentifier(), Vec3.STREAM_CODEC.decode(buf)));

    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(TYPE, CODEC);
    }

    static void play(ServerLevel level, ItemStack stack, Vec3 position) {
        var song = JukeboxSong.fromStack(stack);
        if (song.isEmpty()) return;
        var clip = new DiscClip(song.get().value().soundEvent().value().location(), position);
        for (var player : PlayerLookup.around(level, position, 24)) {
            if (ServerPlayNetworking.canSend(player, TYPE)) ServerPlayNetworking.send(player, clip);
        }
    }

    @Override public Type<DiscClip> type() { return TYPE; }
}
