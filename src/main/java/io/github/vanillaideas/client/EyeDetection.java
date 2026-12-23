package io.github.vanillaideas.client;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeTargetsS2C;
import io.github.vanillaideas.endersent.EyeSleepThreats;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

public final class EyeDetection {
    private static final int EYE_OUTLINE = 0xC078FF;
    private static final IntOpenHashSet TARGETS = new IntOpenHashSet();
    private static final IntOpenHashSet SLEEP_THREATS = new IntOpenHashSet();
    private static final Component SLEEP_MESSAGE = Component.translatable("message.vanilla_ideas.eye_sleep");
    private static ClientLevel level;
    private static long targetSession;
    private static boolean hasTargets;
    private static boolean hasOutlines;
    private static int clock;
    private static int sleepUntil;
    private static int messageUntil;

    private EyeDetection() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (level != client.level) reset(client.level);
            clock++;
            if (sleepUntil == clock) {
                SLEEP_THREATS.clear();
                refreshFlags();
            }
            if (targetSession != EndersentEyeClient.searchSession()) {
                TARGETS.clear();
                targetSession = 0;
                refreshFlags();
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset(null));
        ClientPlayNetworking.registerGlobalReceiver(EyeTargetsS2C.TYPE, (payload, context) -> {
            if (payload.sessionId() != EndersentEyeClient.searchSession()) return;
            if (level != context.client().level) reset(context.client().level);
            targetSession = payload.sessionId();
            TARGETS.clear();
            for (int id : payload.entityIds()) TARGETS.add(id);
            refreshFlags();
        });
        ClientPlayNetworking.registerGlobalReceiver(EyeSleepThreats.TYPE, (payload, context) -> {
            if (level != context.client().level) reset(context.client().level);
            SLEEP_THREATS.clear();
            for (int id : payload.entityIds()) SLEEP_THREATS.add(id);
            sleepUntil = clock + 300;
            messageUntil = clock + 60;
            refreshFlags();
        });
        HudElementRegistry.attachElementAfter(VanillaHudElements.OVERLAY_MESSAGE, VanillaIdeas.id("eye_sleep_hint"),
            graphics -> {
                int remaining = messageUntil - clock;
                if (remaining <= 0) return;
                int alpha = Math.min(255, remaining * 26);
                graphics.centeredText(Minecraft.getInstance().font, SLEEP_MESSAGE,
                    graphics.guiWidth() / 2, graphics.guiHeight() - 84, (alpha << 24) | EYE_OUTLINE);
            });
    }

    private static void refreshFlags() {
        hasTargets = targetSession != 0 && !TARGETS.isEmpty();
        hasOutlines = hasTargets || !SLEEP_THREATS.isEmpty();
    }

    private static void reset(ClientLevel current) {
        level = current;
        TARGETS.clear();
        SLEEP_THREATS.clear();
        targetSession = 0;
        hasTargets = false;
        hasOutlines = false;
        clock = sleepUntil = messageUntil = 0;
    }

    public static boolean hasSearchTargets() {
        return hasTargets;
    }

    public static boolean hasAnyOutline() {
        return hasOutlines;
    }

    public static boolean isSearchTarget(Entity entity) {
        return hasTargets && entity.level() == level && targetSession == EndersentEyeClient.searchSession()
            && TARGETS.contains(entity.getId()) && entity.isAlive() && !entity.isInvisible();
    }

    public static int outline(Entity entity) {
        if (!hasOutlines) {
            return 0;
        }
        return isSearchTarget(entity) || entity.level() == level && SLEEP_THREATS.contains(entity.getId())
            ? EYE_OUTLINE : 0;
    }
}
