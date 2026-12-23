package io.github.vanillaideas.client;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import io.github.vanillaideas.raider.RaiderContent;
import io.github.vanillaideas.raider.RaiderSummons;
import io.github.vanillaideas.raider.RaiderSummons.CastFangs;
import io.github.vanillaideas.raider.SoulAbsorption;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.level.ParticleStatus;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class SoulAmuletClient {
    private static final List<SoulTrail> TRAILS = new ArrayList<>();
    private static ItemStack held;
    private static LocalPlayer caster;
    private static int ticks;
    private static boolean fired;
    private static LocalPlayer rescuedPlayer;
    private static int rescueTicks;

    private SoulAmuletClient() {}

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(SoulAbsorption.TYPE, (event, context) -> {
            ClientLevel level = context.client().level;
            if (level != null && TRAILS.size() < 64) {
                TRAILS.add(new SoulTrail(level, event));
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(io.github.vanillaideas.raider.SoulTotemRescue.RescuePayload.TYPE, (payload, context) -> {
            var client = context.client();
            if (client.level != null && client.player != null) {
                var p = client.player;
                rescuedPlayer = p;
                rescueTicks = 40;
                p.displayItemActivation(new net.minecraft.world.item.ItemStack(io.github.vanillaideas.raider.RaiderContent.SOUL_AMULET));
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            TRAILS.clear();
            rescuedPlayer = null;
            rescueTicks = 0;
            endHold(CastFangs.CANCEL);
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (held != null) {
                tickHold(client);
            }
            if (rescueTicks > 0) {
                if (client.player != rescuedPlayer || !rescuedPlayer.isAlive()) {
                    rescuedPlayer = null;
                    rescueTicks = 0;
                } else if (!client.isPaused()) {
                    if ((rescueTicks & 1) == 0) {
                        var random = rescuedPlayer.getRandom();
                        rescuedPlayer.level().addParticle(ParticleTypes.SOUL,
                            rescuedPlayer.getX() + (random.nextDouble() - 0.5) * 0.8,
                            rescuedPlayer.getY(0.25 + 0.6 * random.nextDouble()),
                            rescuedPlayer.getZ() + (random.nextDouble() - 0.5) * 0.8,
                            0, 0.04, 0);
                    }
                    if (--rescueTicks == 0) {
                        rescuedPlayer = null;
                    }
                }
            }
            if (!TRAILS.isEmpty()) {
                var camera = client.gameRenderer.mainCamera().position();
                var particles = client.options.particles().get();
                TRAILS.removeIf(trail -> trail.advance(client.level, camera, particles));
            }
        });
    }

    public static boolean start(Minecraft client) {
        LocalPlayer player = client.player;
        if (!controlsAttack(client)) {
            return false;
        }
        if (held == null && RaiderSummons.canUseAmulet(player, player.getMainHandItem())) {
            caster = player;
            held = player.getMainHandItem();
            ticks = 0;
            fired = false;
            ClientPlayNetworking.send(new CastFangs(CastFangs.PRESS));
        }
        return true;
    }

    public static boolean controlsAttack(Minecraft client) {
        LocalPlayer player = client.player;
        return player != null && IdeasConfig.forPlayer(player, Feature.SOUL_ABILITIES) && !player.isSpectator() && player.getMainHandItem().is(RaiderContent.SOUL_AMULET)
            && ClientPlayNetworking.canSend(CastFangs.TYPE);
    }

    private static void tickHold(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || player != caster || player.getMainHandItem() != held || client.gui.screen() != null
            || !player.isAlive() || !fired && !RaiderSummons.canUseAmulet(player, held)) {
            endHold(CastFangs.CANCEL);
        } else if (!client.options.keyAttack.isDown()) {
            endHold(CastFangs.RELEASE);
        } else if (!fired) {
            ticks++;
            if (ticks % 5 == 0 && ticks <= 20) {
                Vec3 p = hand(player, true);
                player.level().addParticle(ParticleTypes.SOUL, p.x, p.y, p.z, 0, 0.012, 0);
            }
            if (ticks == 21 || ticks == 24) {
                ClientPlayNetworking.send(new CastFangs(CastFangs.CIRCLE));
                fired = ticks == 24;
            }
        }
    }

    private static void endHold(byte action) {
        if (!fired && ClientPlayNetworking.canSend(CastFangs.TYPE)) {
            ClientPlayNetworking.send(new CastFangs(action));
        }
        held = null;
        caster = null;
    }

    private static Vec3 hand(Player player, boolean main) {
        double yaw = Math.toRadians(player.getYRot());
        double side = (player.getMainArm() == HumanoidArm.RIGHT) == main ? -0.32 : 0.32;
        return new Vec3(player.getX() + side * Math.cos(yaw) - 0.30 * Math.sin(yaw),
            player.getEyeY() - 0.36, player.getZ() + side * Math.sin(yaw) + 0.30 * Math.cos(yaw));
    }

    private static final class SoulTrail {
        private final ClientLevel level;
        private final SoulAbsorption event;
        private int age;

        SoulTrail(ClientLevel level, SoulAbsorption event) {
            this.level = level;
            this.event = event;
        }

        boolean advance(ClientLevel current, Vec3 camera, ParticleStatus particles) {
            if (level != current || !(level.getEntity(event.playerId()) instanceof Player player)) {
                return true;
            }
            double distance = Math.min(player.distanceToSqr(camera), event.origin().distanceToSqr(camera));
            if (distance > 48.0 * 48.0) {
                return true;
            }
            Vec3 goal = hand(player, event.mainHand());
            if (age == 0 && !event.mainHand()) {
                Vec3 origin = event.origin();
                level.playLocalSound(origin.x, origin.y, origin.z, SoundEvents.SOUL_ESCAPE.value(),
                    SoundSource.PLAYERS, 0.65F, 1.0F, false);
            }
            if (age == 13) {
                if (event.mainHand()) {
                    level.playLocalSound(goal.x, goal.y, goal.z, SoundEvents.SOUL_ESCAPE.value(),
                        SoundSource.PLAYERS, 0.65F, 1.18F, false);
                }
                return true;
            }
            boolean fullTrail = particles == ParticleStatus.ALL && distance <= 24.0 * 24.0;
            if (age % 4 != 3 && (fullTrail || (age & 1) == 0)) {
                double t = age / 12.0;
                Vec3 point = event.origin().lerp(goal, t).add(0, Math.sin(t * Math.PI) * 0.34, 0);
                Vec3 velocity = goal.subtract(point).scale(0.028);
                level.addParticle(ParticleTypes.SOUL, point.x, point.y, point.z, velocity.x, velocity.y, velocity.z);
            }
            age++;
            return false;
        }
    }
}
