package io.github.vanillaideas.client;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.endersent.EndersentContent;
import io.github.vanillaideas.endersent.EndersentEyeData;
import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeActionC2S;
import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeLookC2S;
import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeStateS2C;
import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeViewerSyncS2C;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.core.particles.ParticleTypes;
import io.github.vanillaideas.endersent.EndersentEyeEntity;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Client-side controller for Endersent's Eye:
 * edge-triggered RMB/LMB handling, smooth camera blending, 360-degree look sync,
 * edge vignette HUD overlay, and smooth Rudeus-inspired magical eye effect on the player's face.
 */
@Environment(EnvType.CLIENT)
public final class EndersentEyeClient {
    private static final Identifier VIGNETTE_TEX = VanillaIdeas.id("textures/misc/endersent_eye_vignette.png");
    private static final float BLEND_STEP_IN = 1.0F / 8.0F;
    private static final float BLEND_STEP_OUT = 1.0F / 7.0F;
    private static final int MAX_ZOOM_STEP = 7;
    private static final float GLYPH_STEP = 1.0F / 8.0F; // ~0.4s activation & fade-out

    private static final Int2ObjectOpenHashMap<ViewerEffectState> VIEWER_EFFECTS = new Int2ObjectOpenHashMap<>();

    private static boolean hasSession;
    private static boolean viewing;
    private static boolean searchStyle;

    private static int activeEyeEntityId = -1;
    private static long activeSessionId;
    private static float camYaw;
    private static float camPitch;
    private static int zoomStep;
    private static float previousZoom = 1.0F;
    private static float zoom = 1.0F;
    private static @Nullable ClientLevel cameraLevel;
    private static float lastSentYaw;
    private static float lastSentPitch;
    private static int lookSyncCooldown;

    private static boolean waitingUseRelease;
    private static int lastUseActionTick = -100;

    private static float prevBlend;
    private static float blend;
    private static int missingEyeTicks;
    private static @Nullable Vec3 cachedEyePos;
    private static int particleTicker;

    private EndersentEyeClient() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(EyeStateS2C.TYPE, (payload, context) ->
            context.client().execute(() -> handleStateUpdate(context.client(), payload))
        );
        ClientPlayNetworking.registerGlobalReceiver(EyeViewerSyncS2C.TYPE, (payload, context) ->
            context.client().execute(() -> handleViewerSync(context.client(), payload))
        );

        ClientTickEvents.END_CLIENT_TICK.register(EndersentEyeClient::onClientTick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> resetAll());

        HudElementRegistry.attachElementAfter(
            VanillaHudElements.MISC_OVERLAYS,
            VanillaIdeas.id("endersent_eye_vignette"),
            EndersentEyeClient::renderVignette
        );
        HudElementRegistry.replaceElement(
            VanillaHudElements.CROSSHAIR,
            previous -> graphics -> {
                if (!isCameraActive()) {
                    previous.extractRenderState(graphics);
                }
            }
        );
    }

    private static void handleStateUpdate(Minecraft client, EyeStateS2C payload) {
        if (activeSessionId != payload.sessionId() || payload.reason() == EyeStateS2C.REASON_RESET) searchStyle = false;
        hasSession = payload.hasSession();
        activeSessionId = payload.hasSession() ? payload.sessionId() : 0L;

        if (!payload.hasSession()) {
            searchStyle = false;
            viewing = false;
            activeEyeEntityId = -1;
            return;
        }

        cameraLevel = client.level;
        if (payload.eyeEntityId() >= 0) {
            activeEyeEntityId = payload.eyeEntityId();
        }

        if (payload.viewing()) {
            if (!viewing) {
                while (client.options.keyShift.consumeClick()) { /* Drain presses from before viewing. */ }
                zoomStep = 0;
                missingEyeTicks = 0;
            }
            viewing = true;
            cameraLevel = client.level;
            cachedEyePos = payload.eyePosition();
            camYaw = payload.initialYaw();
            camPitch = Math.clamp(payload.initialPitch(), -90.0F, 90.0F);
            lastSentYaw = camYaw;
            lastSentPitch = camPitch;
            lookSyncCooldown = 0;
            if (client.level != null) {
                Entity eye = client.level.getEntity(activeEyeEntityId);
                if (eye instanceof EndersentEyeEntity) {
                    cachedEyePos = eye.position();
                }
            }
        } else {
            viewing = false;
        }
    }

    private static void handleViewerSync(Minecraft client, EyeViewerSyncS2C payload) {
        int id = payload.playerEntityId();
        ViewerEffectState state = VIEWER_EFFECTS.get(id);
        if (payload.viewing()) {
            if (state == null) {
                state = new ViewerEffectState();
                VIEWER_EFFECTS.put(id, state);
            }
            if (!state.active) {
                state.active = true;
                spawnBurstParticles(client, id, true);
            }
        } else if (state != null) {
            if (state.active) {
                state.active = false;
                spawnBurstParticles(client, id, false);
            }
        }
    }

    private static void spawnBurstParticles(Minecraft client, int playerId, boolean converging) {
        ClientLevel level = client.level;
        if (level == null || client.isPaused()) {
            return;
        }
        Entity entity = level.getEntity(playerId);
        if (!(entity instanceof Player player) || player.isInvisible()) {
            return;
        }
        if (player == client.player && !isCameraActive() && client.options.getCameraType().isFirstPerson()) {
            return;
        }
        Vec3 eyeFocus = computeRightEyeAnchor(player);
        var rng = level.getRandom();
        int count = converging ? 5 : 4;
        for (int i = 0; i < count; i++) {
            double ox = (rng.nextDouble() - 0.5) * 0.28;
            double oy = (rng.nextDouble() - 0.5) * 0.22;
            double oz = (rng.nextDouble() - 0.5) * 0.28;
            if (converging) {
                level.addParticle(
                    ParticleTypes.REVERSE_PORTAL,
                    eyeFocus.x + ox, eyeFocus.y + oy, eyeFocus.z + oz,
                    -ox * 0.22, -oy * 0.22, -oz * 0.22
                );
            } else {
                level.addParticle(
                    ParticleTypes.REVERSE_PORTAL,
                    eyeFocus.x, eyeFocus.y, eyeFocus.z,
                    ox * 0.16, oy * 0.14 + 0.015, oz * 0.16
                );
            }
        }
    }

    private static Vec3 computeRightEyeAnchor(Player player) {
        Vec3 forward = player.getLookAngle().normalize();
        Vec3 right = forward.cross(new Vec3(0.0, 1.0, 0.0));
        if (right.lengthSqr() > 1.0E-4) {
            right = right.normalize();
        } else {
            right = Vec3.ZERO;
        }
        return player.getEyePosition().add(forward.scale(0.28)).add(right.scale(0.09));
    }

    private static void onClientTick(Minecraft client) {
        ClientLevel level = client.level;
        LocalPlayer player = client.player;
        if (level == null || player == null || !player.isAlive()) {
            resetAll();
            return;
        }

        if (!client.options.keyUse.isDown()) {
            waitingUseRelease = false;
        }

        if (cameraLevel != null && cameraLevel != level) {
            resetAll();
        }
        // Finish interpolation and spectator glyphs before going idle.
        if (!hasSession && !viewing && activeEyeEntityId == -1 && cachedEyePos == null
            && blend == 0F && prevBlend == 0F && zoom == 1F && previousZoom == 1F
            && VIEWER_EFFECTS.isEmpty()) return;
        boolean searchPressed = false;
        if (hasSession) {
            searchPressed = client.options.keyShift.consumeClick();
            while (client.options.keyShift.consumeClick()) { /* One toggle per input batch. */ }
        }
        if (searchPressed && canToggleSearch(client) && ClientPlayNetworking.canSend(EyeActionC2S.TYPE)) {
            searchStyle = !searchStyle;
            byte action = searchStyle ? EyeActionC2S.ACTION_SEARCH_ON : EyeActionC2S.ACTION_SEARCH_OFF;
            ClientPlayNetworking.send(new EyeActionC2S(action, activeSessionId));
        }
        prevBlend = blend;
        previousZoom = zoom;
        float targetZoom = viewing ? (float) Math.pow(0.78, zoomStep) : 1.0F;
        zoom = Mth.lerp(0.42F, zoom, targetZoom);
        if (!viewing && Math.abs(1F - zoom) < 0.000001F) zoom = 1F;
        if (viewing) {
            blend = Math.min(1.0F, blend + BLEND_STEP_IN);
            Entity eye = level.getEntity(activeEyeEntityId);
            if (eye instanceof EndersentEyeEntity remote && remote.getMode() == EndersentEyeEntity.MODE_HOVERING) {
                missingEyeTicks = 0;
            } else if (++missingEyeTicks > 20) {
                viewing = false;
                searchStyle = false;
            }
            if (viewing && !client.isPaused() && activeSessionId > 0L) {
                if (lookSyncCooldown > 0) {
                    lookSyncCooldown--;
                }
                if (lookSyncCooldown == 0 && (Math.abs(Mth.wrapDegrees(camYaw - lastSentYaw)) > 1.0F || Math.abs(camPitch - lastSentPitch) > 1.0F)) {
                    if (ClientPlayNetworking.canSend(EyeLookC2S.TYPE)) {
                        ClientPlayNetworking.send(new EyeLookC2S(camYaw, camPitch, activeSessionId));
                    }
                    lastSentYaw = camYaw;
                    lastSentPitch = camPitch;
                    lookSyncCooldown = 2;
                }
            }
        } else {
            blend = Math.max(0.0F, blend - BLEND_STEP_OUT);
            if (blend == 0.0F) {
                cachedEyePos = null;
                if (!hasSession) {
                    activeEyeEntityId = -1;
                }
            }
        }

        if (!VIEWER_EFFECTS.isEmpty()) {
            particleTicker++;
            boolean emitAmbient = !client.isPaused() && (particleTicker % 12) == 0;
            ObjectIterator<Int2ObjectMap.Entry<ViewerEffectState>> it = VIEWER_EFFECTS.int2ObjectEntrySet().iterator();
            while (it.hasNext()) {
                var entry = it.next();
                ViewerEffectState st = entry.getValue();
                st.prevIntensity = st.intensity;
                if (st.active) {
                    st.intensity = Math.min(1.0F, st.intensity + GLYPH_STEP);
                    if (emitAmbient) {
                        Entity e = level.getEntity(entry.getIntKey());
                        if (e == null) {
                            st.active = false;
                        } else if (st.intensity > 0.7F && e instanceof Player viewer && !viewer.isRemoved() && !viewer.isInvisible()) {
                            if (viewer != player || !client.options.getCameraType().isFirstPerson() || blend > 0.45F) {
                                Vec3 anchor = computeRightEyeAnchor(viewer);
                                level.addParticle(ParticleTypes.REVERSE_PORTAL, anchor.x, anchor.y, anchor.z, 0.0, 0.008, 0.0);
                            }
                        }
                    }
                } else {
                    st.intensity = Math.max(0.0F, st.intensity - GLYPH_STEP);
                    if (st.intensity <= 0.0F && st.prevIntensity <= 0.0F) {
                        it.remove();
                    }
                }
            }
        }
    }

    private static void renderVignette(GuiGraphicsExtractor graphics) {
        if (blend == 0F && prevBlend == 0F) return;
        float t = getSmoothedBlend(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true));
        if (t <= 0.01F) {
            return;
        }
        int alpha = Math.clamp(Math.round(t * 165.0F), 0, 255);
        int color = ARGB.color(alpha, 255, 255, 255);
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        graphics.blit(GuiPipeline.TEXTURED, VIGNETTE_TEX, 0, 0, 0.0F, 0.0F, width, height, 64, 64, 64, 64, color);
    }

    public static void turnCamera(double yawDelta, double pitchDelta) {
        double sensitivity = 0.15 * Math.max(0.22, zoom);
        camYaw = Mth.wrapDegrees(camYaw + (float) (yawDelta * sensitivity));
        camPitch = Math.clamp(camPitch + (float) (pitchDelta * sensitivity), -90.0F, 90.0F);
    }

    public static void scrollZoom(double amount) {
        zoomStep = Math.clamp(zoomStep + (amount > 0 ? 1 : -1), 0, MAX_ZOOM_STEP);
    }

    public static float getZoom(float partialTick) {
        return Mth.lerp(getSmoothedBlend(partialTick), 1.0F, Mth.lerp(partialTick, previousZoom, zoom));
    }

    public static boolean isViewingLocalStack(ItemStack stack) {
        return viewing && isLocalEyeStack(stack);
    }

    public static boolean usesSearchTexture(ItemStack stack) {
        return searchStyle && isLocalEyeStack(stack);
    }

    private static boolean isLocalEyeStack(ItemStack stack) {
        if (!hasSession || !EndersentEyeData.isActive(stack)) {
            return false;
        }
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return false;
        }
        if (stack == player.getMainHandItem() || stack == player.getOffhandItem()) {
            return true;
        }
        var inv = player.getInventory();
        for (int i = 0, size = inv.getContainerSize(); i < size; i++) {
            if (inv.getItem(i) == stack) {
                return true;
            }
        }
        return false;
    }

    public static boolean canToggleSearch(Minecraft client) {
        return hasSession && client.level != null && client.gui.screen() == null && !client.isPaused()
            && (viewing || client.level.getEntity(activeEyeEntityId) instanceof EndersentEyeEntity eye
                && eye.getMode() == EndersentEyeEntity.MODE_FLYING);
    }

    static long searchSession() { return detecting() ? activeSessionId : 0L; }

    public static boolean detecting() { return hasSession && searchStyle; }

    public static @Nullable Vec3 detectionOrigin(ClientLevel level) {
        return level.getEntity(activeEyeEntityId) instanceof EndersentEyeEntity eye
            && eye.getMode() != EndersentEyeEntity.MODE_RETURNING ? eye.position() : null;
    }

    public static boolean isViewing() {
        return viewing;
    }

    public static boolean hasCameraTarget(ClientLevel level) {
        return cameraLevel == level && cachedEyePos != null;
    }

    public static boolean isCameraActive() {
        return viewing || blend > 0.002F;
    }

    public static boolean shouldSuppressFirstPersonVisuals() {
        return viewing || blend > 0.12F;
    }

    public static boolean shouldHideOrbForViewer(int entityId) {
        if (!viewing || entityId != activeEyeEntityId) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc.options.getCameraType().isFirstPerson() && blend > 0.65F;
    }

    public static float getViewerEffectIntensity(int entityId, float partialTicks) {
        ViewerEffectState st = VIEWER_EFFECTS.get(entityId);
        if (st == null) {
            return 0.0F;
        }
        float linear = Mth.lerp(partialTicks, st.prevIntensity, st.intensity);
        return linear * linear * (3.0F - 2.0F * linear);
    }

    public static float getSmoothedBlend(float partialTicks) {
        float linear = Mth.lerp(partialTicks, prevBlend, blend);
        return linear * linear * (3.0F - 2.0F * linear);
    }

    public static @Nullable Vec3 getInterpolatedEyeTarget(ClientLevel level, float partialTicks) {
        if (cameraLevel != level) {
            return null;
        }
        Entity eye = activeEyeEntityId >= 0 ? level.getEntity(activeEyeEntityId) : null;
        if (viewing && eye instanceof EndersentEyeEntity) {
            Vec3 p = new Vec3(
                Mth.lerp(partialTicks, eye.xo, eye.getX()),
                Mth.lerp(partialTicks, eye.yo, eye.getY()),
                Mth.lerp(partialTicks, eye.zo, eye.getZ())
            );
            cachedEyePos = p;
            return p;
        }
        return cachedEyePos;
    }

    public static float getCameraYaw() {
        return camYaw;
    }

    public static float getCameraPitch() {
        return camPitch;
    }

    public static boolean isHoldingActiveEye(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        return isActiveEye(player.getMainHandItem()) || isActiveEye(player.getOffhandItem());
    }

    private static boolean isHoldingAnyEye(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        return player.getMainHandItem().is(EndersentContent.ENDERSENT_EYE)
            || player.getOffhandItem().is(EndersentContent.ENDERSENT_EYE);
    }

    private static boolean isActiveEye(ItemStack stack) {
        return !stack.isEmpty() && stack.is(EndersentContent.ENDERSENT_EYE) && EndersentEyeData.isActive(stack);
    }

    /** LMB is ONLY intercepted when viewing OR holding an active purple Eye. */
    public static boolean shouldInterceptAttack(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || player.isSpectator()) {
            return false;
        }
        return viewing || isHoldingActiveEye(player);
    }

    public static boolean handleAttackPress(Minecraft client) {
        if (!shouldInterceptAttack(client)) {
            return false;
        }
        if (ClientPlayNetworking.canSend(EyeActionC2S.TYPE)) {
            ClientPlayNetworking.send(new EyeActionC2S(EyeActionC2S.ACTION_RECALL, activeSessionId));
        }
        if (!viewing && client.player != null) {
            InteractionHand hand = isActiveEye(client.player.getMainHandItem())
                ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            client.player.swing(hand, SwingAnimation.DEFAULT, false);
        }
        return true;
    }

    /**
     * Edge-triggered RMB handler:
     * - Blocks continuous re-triggering while holding RMB down.
     * - Handles immediate session toggle while viewing OR holding an active Eye (even before item NBT syncs).
     */
    public static boolean handleUsePress(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || player.isSpectator()) {
            return false;
        }

        boolean holdingActive = isHoldingActiveEye(player);
        boolean sessionControl = viewing || holdingActive || (hasSession && isHoldingAnyEye(player));
        if (sessionControl) {
            if (waitingUseRelease) {
                return true;
            }
            waitingUseRelease = true;

            if (!viewing && holdingActive) {
                ItemStack activeStack = isActiveEye(player.getMainHandItem()) ? player.getMainHandItem() : player.getOffhandItem();
                if (player.getCooldowns().isOnCooldown(activeStack)) {
                    return true;
                }
            }
            if (player.tickCount - lastUseActionTick < 4) {
                return true;
            }
            lastUseActionTick = player.tickCount;

            if (ClientPlayNetworking.canSend(EyeActionC2S.TYPE)) {
                ClientPlayNetworking.send(new EyeActionC2S(EyeActionC2S.ACTION_TOGGLE_VIEW, activeSessionId));
            }
            return true;
        }

        // Dormant green Eye: allow single vanilla launch on fresh click, block hold-repeat.
        if (isHoldingAnyEye(player)) {
            if (waitingUseRelease) {
                return true;
            }
            waitingUseRelease = true;
        }
        return false;
    }

    private static void resetAll() {
        searchStyle = false;
        hasSession = false;
        viewing = false;
        activeEyeEntityId = -1;
        activeSessionId = 0L;
        waitingUseRelease = false;
        lastUseActionTick = -100;
        prevBlend = 0.0F;
        blend = 0.0F;
        cachedEyePos = null;
        missingEyeTicks = 0;
        cameraLevel = null;
        zoomStep = 0;
        zoom = previousZoom = 1.0F;
        VIEWER_EFFECTS.clear();
    }

    private static final class ViewerEffectState {
        float prevIntensity;
        float intensity;
        boolean active;
    }
}
