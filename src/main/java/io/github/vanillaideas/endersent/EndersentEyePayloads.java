package io.github.vanillaideas.endersent;

import io.github.vanillaideas.VanillaIdeas;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/**
 * Custom C2S/S2C networking payloads for Endersent's Eye state, look sync, and third-person glyph feedback.
 */
public final class EndersentEyePayloads {
    private EndersentEyePayloads() {}

    /** C2S action trigger for primary RMB interaction or LMB recall, tagged with sessionId to drop stale packets. */
    public record EyeActionC2S(byte action, long sessionId) implements CustomPacketPayload {
        public static final byte ACTION_RECALL = 1;
        public static final byte ACTION_TOGGLE_VIEW = 2;
        public static final byte ACTION_SEARCH_ON = 3;
        public static final byte ACTION_SEARCH_OFF = 4;

        public static final Type<EyeActionC2S> TYPE = new Type<>(VanillaIdeas.id("endersent_eye_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EyeActionC2S> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeByte(v.action());
                buf.writeVarLong(v.sessionId());
            },
            buf -> new EyeActionC2S(buf.readByte(), buf.readVarLong())
        );

        @Override
        public Type<EyeActionC2S> type() {
            return TYPE;
        }
    }

    /** C2S remote camera orientation while the player is viewing through the Eye. */
    public record EyeLookC2S(float yRot, float xRot, long sessionId) implements CustomPacketPayload {
        public static final Type<EyeLookC2S> TYPE = new Type<>(VanillaIdeas.id("endersent_eye_look"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EyeLookC2S> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeFloat(v.yRot());
                buf.writeFloat(v.xRot());
                buf.writeVarLong(v.sessionId());
            },
            buf -> new EyeLookC2S(buf.readFloat(), buf.readFloat(), buf.readVarLong())
        );

        @Override
        public Type<EyeLookC2S> type() {
            return TYPE;
        }
    }

    /** S2C authoritative session & viewing camera transition state for the owning client. */
    public record EyeStateS2C(
        boolean hasSession,
        boolean viewing,
        int eyeEntityId,
        long sessionId,
        byte reason,
        float initialYaw,
        float initialPitch,
        Vec3 eyePosition
    ) implements CustomPacketPayload {
        public static final byte REASON_NORMAL = 0;
        public static final byte REASON_DAMAGE = 1;
        public static final byte REASON_RESET = 2;

        public static final Type<EyeStateS2C> TYPE = new Type<>(VanillaIdeas.id("endersent_eye_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EyeStateS2C> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeBoolean(v.hasSession());
                buf.writeBoolean(v.viewing());
                buf.writeVarInt(v.eyeEntityId());
                buf.writeVarLong(v.sessionId());
                buf.writeByte(v.reason());
                buf.writeFloat(v.initialYaw());
                buf.writeFloat(v.initialPitch());
                if (v.viewing()) {
                    buf.writeDouble(v.eyePosition().x);
                    buf.writeDouble(v.eyePosition().y);
                    buf.writeDouble(v.eyePosition().z);
                }
            },
            buf -> {
                boolean hasSession = buf.readBoolean();
                boolean viewing = buf.readBoolean();
                int eyeId = buf.readVarInt();
                long sessionId = buf.readVarLong();
                byte reason = buf.readByte();
                float yaw = buf.readFloat();
                float pitch = buf.readFloat();
                Vec3 position = viewing ? new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()) : Vec3.ZERO;
                return new EyeStateS2C(hasSession, viewing, eyeId, sessionId, reason, yaw, pitch, position);
            }
        );

        @Override
        public Type<EyeStateS2C> type() {
            return TYPE;
        }
    }

    public record EyeTargetsS2C(long sessionId, int[] entityIds) implements CustomPacketPayload {
        static final int MAX_TARGETS = 256;
        public static final Type<EyeTargetsS2C> TYPE = new Type<>(VanillaIdeas.id("endersent_eye_targets"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EyeTargetsS2C> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeVarLong(value.sessionId());
                buf.writeVarIntArray(value.entityIds());
            },
            buf -> new EyeTargetsS2C(buf.readVarLong(), buf.readVarIntArray(MAX_TARGETS)));

        @Override public Type<EyeTargetsS2C> type() { return TYPE; }
    }

    /** S2C broadcast to tracking clients so the real body plays the local eye-glyph animation. */
    public record EyeViewerSyncS2C(int playerEntityId, boolean viewing) implements CustomPacketPayload {
        public static final Type<EyeViewerSyncS2C> TYPE = new Type<>(VanillaIdeas.id("endersent_eye_viewer"));
        public static final StreamCodec<RegistryFriendlyByteBuf, EyeViewerSyncS2C> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeVarInt(v.playerEntityId());
                buf.writeBoolean(v.viewing());
            },
            buf -> new EyeViewerSyncS2C(buf.readVarInt(), buf.readBoolean())
        );

        @Override
        public Type<EyeViewerSyncS2C> type() {
            return TYPE;
        }
    }
}
