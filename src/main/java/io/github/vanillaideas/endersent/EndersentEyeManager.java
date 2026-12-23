package io.github.vanillaideas.endersent;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeActionC2S;
import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeLookC2S;
import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeStateS2C;
import io.github.vanillaideas.endersent.EndersentEyePayloads.EyeViewerSyncS2C;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Authoritative server coordinator for the Endersent's Eye artifact:
 * state lifecycle, anti-spam switch interval, cached O(1) inventory verification,
 * staggered tracking of loaded chunks (radius 2-4), and CME-safe session ticks.
 */
public final class EndersentEyeManager {
    public static final int COOLDOWN_TICKS = 60; // 3 seconds
    public static final int MIN_EYE_VIEW_CHUNK_RADIUS = 2;
    public static final int MAX_EYE_VIEW_CHUNK_RADIUS = 4;
    public static final int SWITCH_COOLDOWN_TICKS = 6; // Technical anti-spam interval between state toggles
    private static volatile int configuredViewChunkRadius = 4;

    private static final double LINK_MAX_DISTANCE_SQ = (EndersentEyeEntity.MAX_RANGE_BLOCKS + 1.5) * (EndersentEyeEntity.MAX_RANGE_BLOCKS + 1.5);

    // Accessed strictly on the main server thread.
    private static final Map<UUID, PlayerEyeSession> SESSIONS = new HashMap<>();
    private static final List<PendingSessionReset> PENDING_RESETS = new ArrayList<>(4);
    private static long nextSessionId = 1L;

    private EndersentEyeManager() {}

    public static int getConfiguredViewChunkRadius() {
        return Math.clamp(configuredViewChunkRadius, MIN_EYE_VIEW_CHUNK_RADIUS, MAX_EYE_VIEW_CHUNK_RADIUS);
    }

    public static void setConfiguredViewChunkRadius(int radius) {
        configuredViewChunkRadius = Math.clamp(radius, MIN_EYE_VIEW_CHUNK_RADIUS, MAX_EYE_VIEW_CHUNK_RADIUS);
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(EndersentEyeManager::tickServer);
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (damageTaken > 0.0F && entity instanceof ServerPlayer player) {
                interruptViewingFromDamage(player);
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer player) {
                resetSession(player, true);
            }
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            resetSession(oldPlayer, false);
            resetSession(newPlayer, true);
        });
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> {
            resetSessionInLevel(player, origin);
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> resetSession(handler.player, false)));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> clearAll(server));

        ServerPlayNetworking.registerGlobalReceiver(EyeActionC2S.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            if (payload.action() == EyeActionC2S.ACTION_RECALL) {
                handleRecallRequest(player, payload.sessionId());
            } else if (payload.action() == EyeActionC2S.ACTION_TOGGLE_VIEW) {
                handleToggleViewRequest(player, payload.sessionId());
            } else if (payload.action() == EyeActionC2S.ACTION_SEARCH_ON || payload.action() == EyeActionC2S.ACTION_SEARCH_OFF) {
                PlayerEyeSession session = SESSIONS.get(player.getUUID());
                if (session != null && session.sessionId == payload.sessionId()
                    && resolveEye(player.level(), session) != null
                    && session.eye.getMode() != EndersentEyeEntity.MODE_RETURNING) {
                    session.searching = payload.action() == EyeActionC2S.ACTION_SEARCH_ON;
                    if (!session.searching) clearSearch(player, session);
                    if (session.eye != null) {
                        session.eye.setSearching(session.searching);
                    }
                }
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(EyeLookC2S.TYPE, (payload, context) -> {
            handleLookSync(context.player(), payload.yRot(), payload.xRot(), payload.sessionId());
        });
    }

    public static boolean isViewing(@Nullable ServerPlayer player) {
        if (player == null) {
            return false;
        }
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        return session != null && session.viewing;
    }

    public static boolean hasActiveSession(@Nullable ServerPlayer player) {
        return player != null && SESSIONS.containsKey(player.getUUID());
    }

    public static @Nullable ChunkPos getTrackedEyeChunk(ServerPlayer player) {
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        if (session == null || !session.viewing && !session.searching) {
            return null;
        }
        if (!player.level().dimension().equals(session.dimension)) {
            return null;
        }
        var eye = session.eye;
        return !eye.isRemoved() ? eye.chunkPosition() : null;
    }

    public static int getTrackedEyeChunkRadius(ServerPlayer player) {
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        if (session == null || !session.viewing && !session.searching) {
            return getConfiguredViewChunkRadius();
        }
        return Math.clamp(session.streamedRadius, MIN_EYE_VIEW_CHUNK_RADIUS, getConfiguredViewChunkRadius());
    }

    public static @Nullable Vec3 getTrackedEyePos(ServerPlayer player) {
        if (SESSIONS.isEmpty()) return null;
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        if (session == null || !session.viewing && !session.searching) {
            return null;
        }
        if (!player.level().dimension().equals(session.dimension)) {
            return null;
        }
        var eye = session.eye;
        return !eye.isRemoved() ? eye.position() : null;
    }

    public static boolean tracksSearchTarget(ServerPlayer player, Entity entity) {
        if (SESSIONS.isEmpty()) return false;
        var session = SESSIONS.get(player.getUUID());
        return session != null && session.searching && session.search != null
            && session.eye.level() == entity.level() && session.search.tracks(entity.getId());
    }

    public static boolean handleRightClick(ServerPlayer player, InteractionHand hand, ItemStack stack) {
        if (!IdeasConfig.enabled(Feature.ENDERSENT_EYE)
            || player.isSpectator() || !stack.is(EndersentContent.ENDERSENT_EYE)) {
            return false;
        }
        if (player.getCooldowns().isOnCooldown(stack)) {
            return false;
        }

        PlayerEyeSession existing = SESSIONS.get(player.getUUID());
        long nowTick = currentTick(player);

        if (!EndersentEyeData.isActive(stack)) {
            if (existing != null) {
                resetSession(player, true);
            }
            return launchNewEye(player, hand, stack, nowTick);
        }

        UUID stackToken = EndersentEyeData.getLinkToken(stack);
        if (existing == null || stackToken == null || !existing.linkToken.equals(stackToken)
            || !player.level().dimension().equals(existing.dimension)) {
            EndersentEyeData.clear(stack);
            return false;
        }

        EndersentEyeEntity eye = resolveEye(player.level(), existing);
        if (eye == null || eye.isRemoved()) {
            resetSession(player, true);
            return false;
        }

        byte mode = eye.getMode();
        // One stop per cast. The initial switch cooldown protects completed view transitions.
        if (mode != EndersentEyeEntity.MODE_FLYING && nowTick - existing.lastSwitchTick < SWITCH_COOLDOWN_TICKS) {
            return false;
        }
        if (mode == EndersentEyeEntity.MODE_FLYING || mode == EndersentEyeEntity.MODE_HOVERING) {
            if (!existing.viewing && player.getEyePosition().distanceToSqr(eye.position()) > LINK_MAX_DISTANCE_SQ) return false;
            existing.lastSwitchTick = nowTick;
            if (mode == EndersentEyeEntity.MODE_FLYING) eye.haltInPlace();
            if (existing.viewing) {
                exitViewing(player, existing, eye, EyeStateS2C.REASON_NORMAL);
            } else {
                enterViewing(player, existing, eye, hand);
            }
            return true;
        }
        return false;
    }

    public static void handleToggleViewRequest(ServerPlayer player, long sessionId) {
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        if (session == null) {
            sendStateToOwner(player, false, false, -1, 0L, EyeStateS2C.REASON_RESET, player.getYRot(), player.getXRot());
            return;
        }
        if (sessionId > 0 && sessionId != session.sessionId) {
            if (findHeldHandMatching(player, session.linkToken) != null) {
                sendStateToOwner(player, true, session.viewing, session.entityId, session.sessionId,
                    EyeStateS2C.REASON_NORMAL, session.viewYaw, session.viewPitch);
            }
            return;
        }
        long nowTick = currentTick(player);
        EndersentEyeEntity eye = resolveEye(player.level(), session);
        if (eye == null || eye.isRemoved()) {
            resetSession(player, true);
            return;
        }
        if (session.viewing) {
            if (nowTick - session.lastSwitchTick < SWITCH_COOLDOWN_TICKS) return;
            session.lastSwitchTick = nowTick;
            exitViewing(player, session, eye, EyeStateS2C.REASON_NORMAL);
            return;
        }
        InteractionHand heldHand = findHeldHandMatching(player, session.linkToken);
        if (heldHand != null) {
            handleRightClick(player, heldHand, player.getItemInHand(heldHand));
        }
    }

    public static void handleRecallRequest(ServerPlayer player) {
        handleRecallRequest(player, 0L);
    }

    public static void handleRecallRequest(ServerPlayer player, long sessionId) {
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        if (session == null) {
            return;
        }
        if (sessionId > 0 && sessionId != session.sessionId) {
            return;
        }
        if (!session.viewing && findHeldHandMatching(player, session.linkToken) == null) {
            return;
        }
        EndersentEyeEntity eye = resolveEye(player.level(), session);
        if (eye == null || eye.isRemoved()) {
            resetSession(player, true);
            return;
        }
        if (session.viewing) {
            exitViewing(player, session, eye, EyeStateS2C.REASON_NORMAL);
        }
        if (session.searching) stopSearching(player, session);
        if (player.getEyePosition().distanceToSqr(eye.position()) > LINK_MAX_DISTANCE_SQ
            || !player.level().isPositionEntityTicking(eye.blockPosition())) {
            eye.completeRemoteRecall(player);
        } else {
            eye.beginReturn();
        }
    }

    private static void stopSearching(ServerPlayer player, PlayerEyeSession session) {
        ChunkPos previous = session.trackedEyeChunk;
        session.searching = false;
        clearSearch(player, session);
        if (session.eye != null) {
            session.eye.setSearching(false);
        }
        session.trackedEyeChunk = null;
        refreshChunkTracking(player.level(), player, previous, null);
    }

    private static void clearSearch(ServerPlayer player, PlayerEyeSession session) {
        if (session.search != null) {
            if (player.level().dimension().equals(session.dimension)) session.search.clear(player, session.sessionId);
            session.search = null;
        }
    }

    public static void handleHotbarSlotChange(ServerPlayer player) {
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        if (session != null && session.viewing) {
            EndersentEyeEntity eye = resolveEye(player.level(), session);
            if (eye != null) {
                exitViewing(player, session, eye, EyeStateS2C.REASON_NORMAL);
            } else {
                resetSession(player, true);
            }
        }
    }

    public static void handleLookSync(ServerPlayer player, float yRot, float xRot, long sessionId) {
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        if (session == null || !session.viewing) {
            return;
        }
        if (sessionId > 0 && sessionId != session.sessionId) {
            return;
        }
        if (!Float.isFinite(yRot) || !Float.isFinite(xRot)) {
            return;
        }
        float wrappedYaw = Mth.wrapDegrees(yRot);
        float clampedPitch = Math.clamp(xRot, -90.0F, 90.0F);
        session.viewYaw = wrappedYaw;
        session.viewPitch = clampedPitch;
        EndersentEyeEntity eye = resolveEye(player.level(), session);
        if (eye != null) {
            eye.setViewAngles(wrappedYaw, clampedPitch);
        }
    }

    public static void interruptViewingFromDamage(ServerPlayer player) {
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        if (session == null || !session.viewing) {
            return;
        }
        EndersentEyeEntity eye = resolveEye(player.level(), session);
        exitViewing(player, session, eye, EyeStateS2C.REASON_DAMAGE);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
            SoundEvents.ENDER_EYE_DEATH, SoundSource.PLAYERS, 0.7F, 0.8F);
    }

    public static void validateInventoryStack(ServerPlayer player, ItemStack stack) {
        UUID token = EndersentEyeData.getLinkToken(stack);
        if (token == null) {
            return;
        }
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        if (session == null || !token.equals(session.linkToken) || !player.level().dimension().equals(session.dimension)) {
            EndersentEyeData.clear(stack);
        }
    }

    public static void onEntityLost(@Nullable UUID ownerUuid, @Nullable UUID linkToken) {
        if (ownerUuid == null) {
            return;
        }
        PlayerEyeSession session = SESSIONS.get(ownerUuid);
        if (session != null && (linkToken == null || linkToken.equals(session.linkToken))) {
            session.forceInvalid = true;
        }
    }

    public static void completeReturn(ServerPlayer player, @Nullable UUID linkToken, EndersentEyeEntity eye) {
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        if (session != null && (linkToken == null || linkToken.equals(session.linkToken))) {
            if (session.viewing) {
                exitViewing(player, session, eye, EyeStateS2C.REASON_NORMAL);
            }
            session.trackedEyeChunk = null;
            SESSIONS.remove(player.getUUID());
            sendStateToOwner(player, false, false, -1, session.sessionId, EyeStateS2C.REASON_RESET, player.getYRot(), player.getXRot());
        }
        clearInventoryCopies(player, linkToken);
        player.getCooldowns().addCooldown(new ItemStack(EndersentContent.ENDERSENT_EYE), COOLDOWN_TICKS);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
            SoundEvents.ENDER_EYE_LAUNCH, SoundSource.PLAYERS, 0.65F, 1.45F);
    }

    public static void resetSession(ServerPlayer player, boolean grantShortSafety) {
        PlayerEyeSession session = SESSIONS.remove(player.getUUID());
        if (session == null) {
            clearInventoryCopies(player, null);
            return;
        }
        cleanupRemovedSession(player.level().getServer(), player, session, grantShortSafety);
    }

    private static void cleanupRemovedSession(
        MinecraftServer server,
        @Nullable ServerPlayer player,
        PlayerEyeSession session,
        boolean grantShortSafety
    ) {
        ServerLevel sessionLevel = server.getLevel(session.dimension);
        ChunkPos oldEyeChunk = session.trackedEyeChunk;
        if (sessionLevel != null) {
            session.trackedEyeChunk = null;
            EndersentEyeEntity eye = resolveEye(sessionLevel, session);
            if (eye != null && !eye.isRemoved()) {
                if (oldEyeChunk == null) {
                    oldEyeChunk = eye.chunkPosition();
                }
                sessionLevel.sendParticles(ParticleTypes.REVERSE_PORTAL, eye.getX(), eye.getY(), eye.getZ(), 10, 0.16, 0.16, 0.16, 0.04);
                eye.discard();
            }
        }
        if (player != null) {
            clearSearch(player, session);
            if (session.viewing || session.searching) {
                refreshChunkTracking(player.level(), player, oldEyeChunk, null);
                if (session.viewing) broadcastViewerState(player, false);
            }
            sendStateToOwner(player, false, false, -1, session.sessionId, EyeStateS2C.REASON_RESET, player.getYRot(), player.getXRot());
            clearInventoryCopies(player, session.linkToken);
            if (grantShortSafety) {
                player.getCooldowns().addCooldown(new ItemStack(EndersentContent.ENDERSENT_EYE), 20);
            }
        }
    }

    private static void resetSessionInLevel(ServerPlayer player, ServerLevel origin) {
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        if (session != null && session.dimension.equals(origin.dimension())) {
            resetSession(player, false);
        }
    }

    private static boolean launchNewEye(ServerPlayer player, InteractionHand hand, ItemStack stack, long nowTick) {
        ServerLevel level = player.level();
        UUID token = UUID.randomUUID();
        EndersentEyeEntity eye = EndersentContent.ENDERSENT_EYE_ENTITY.create(level, EntitySpawnReason.SPAWN_ITEM_USE);
        if (eye == null) {
            return false;
        }

        Vec3 look = player.getLookAngle().normalize();
        Vec3 spawnPos = player.getEyePosition();
        eye.configureLaunch(player, token, spawnPos, look);
        if (!level.addFreshEntity(eye)) {
            return false;
        }

        EndersentEyeData.markActive(stack, token);
        int cachedSlot = hand == InteractionHand.OFF_HAND
            ? Inventory.SLOT_OFFHAND
            : player.getInventory().getSelectedSlot();
        long sid = nextSessionId++;
        PlayerEyeSession session = new PlayerEyeSession(
            player.getUUID(), token, sid, eye, level.dimension(),
            player.getYRot(), player.getXRot(), player.getInventory().getSelectedSlot(), cachedSlot, nowTick
        );
        SESSIONS.put(player.getUUID(), session);

        sendStateToOwner(player, true, false, eye.getId(), sid, EyeStateS2C.REASON_NORMAL, player.getYRot(), player.getXRot());
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
            SoundEvents.ENDER_EYE_LAUNCH, SoundSource.PLAYERS, 0.85F, 1.15F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
            SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.35F, 1.4F);
        level.sendParticles(ParticleTypes.PORTAL, spawnPos.x, spawnPos.y, spawnPos.z, 12, 0.15, 0.15, 0.15, 0.1);
        player.swing(hand, SwingAnimation.DEFAULT, false);
        return true;
    }

    private static void enterViewing(ServerPlayer player, PlayerEyeSession session, EndersentEyeEntity eye, InteractionHand hand) {
        if (player.isDeadOrDying() || player.isSpectator()) {
            return;
        }
        if (player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
        session.viewing = true;
        session.heldSlotAtViewStart = player.getInventory().getSelectedSlot();
        session.viewYaw = eye.getViewYaw();
        session.viewPitch = eye.getViewPitch();
        if (!session.searching) session.streamedRadius = MIN_EYE_VIEW_CHUNK_RADIUS;
        session.streamExpandTicker = 0;

        ServerLevel level = player.level();
        ChunkPos eyeChunk = eye.chunkPosition();
        session.trackedEyeChunk = eyeChunk;
        refreshChunkTracking(level, player, null, eyeChunk);

        sendStateToOwner(player, true, true, eye.getId(), session.sessionId, EyeStateS2C.REASON_NORMAL, session.viewYaw, session.viewPitch);
        broadcastViewerState(player, true);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
            SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.45F, 1.55F);
        player.swing(hand, SwingAnimation.DEFAULT, false);
    }

    private static void exitViewing(ServerPlayer player, PlayerEyeSession session, @Nullable EndersentEyeEntity eye, byte reason) {
        if (!session.viewing) {
            return;
        }
        ChunkPos oldEyeChunk = session.trackedEyeChunk != null
            ? session.trackedEyeChunk
            : (eye != null ? eye.chunkPosition() : null);
        session.viewing = false;
        ServerLevel level = player.level();
        if (reason == EyeStateS2C.REASON_RESET || eye == null || eye.getMode() != EndersentEyeEntity.MODE_HOVERING) {
            session.searching = false;
            clearSearch(player, session);
            if (eye != null) {
                eye.setSearching(false);
            }
        }
        if (!session.searching) {
            session.trackedEyeChunk = null;
            refreshChunkTracking(level, player, oldEyeChunk, null);
        }

        int eyeId = eye != null ? eye.getId() : -1;
        sendStateToOwner(player, true, false, eyeId, session.sessionId, reason, player.getYRot(), player.getXRot());
        broadcastViewerState(player, false);
        if (reason == EyeStateS2C.REASON_NORMAL) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.4F, 1.4F);
        }
    }

    private static void tickServer(MinecraftServer server) {
        if (SESSIONS.isEmpty()) {
            return;
        }

        boolean enabled = IdeasConfig.enabled(Feature.ENDERSENT_EYE);
        PENDING_RESETS.clear();
        Iterator<Map.Entry<UUID, PlayerEyeSession>> it = SESSIONS.entrySet().iterator();
        while (it.hasNext()) {
            PlayerEyeSession session = it.next().getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(session.ownerUuid);
            if (!enabled || player == null || player.isRemoved() || !player.isAlive() || session.forceInvalid
                || !player.level().dimension().equals(session.dimension) || !hasLinkedStackInInventoryCached(player, session)) {
                it.remove();
                PENDING_RESETS.add(new PendingSessionReset(player, session));
                continue;
            }

            ServerLevel level = player.level();
            EndersentEyeEntity eye = resolveEye(level, session);
            if (eye == null || eye.isRemoved()) {
                it.remove();
                PENDING_RESETS.add(new PendingSessionReset(player, session));
                continue;
            }

            if (session.viewing && player.containerMenu != player.inventoryMenu) {
                exitViewing(player, session, eye, EyeStateS2C.REASON_NORMAL);
            }
            if (eye.getMode() == EndersentEyeEntity.MODE_RETURNING) {
                if (session.viewing) {
                    exitViewing(player, session, eye, EyeStateS2C.REASON_NORMAL);
                } else if (session.searching) {
                    stopSearching(player, session);
                }
            }
            if (session.viewing && player.getEyePosition().distanceToSqr(eye.position()) > LINK_MAX_DISTANCE_SQ) {
                exitViewing(player, session, eye, session.searching ? EyeStateS2C.REASON_NORMAL : EyeStateS2C.REASON_RESET);
            }

            if (session.searching) {
                if (session.search == null) session.search = new EndersentEyeSearch();
                session.search.tick(player, eye, eye.getViewYaw(), eye.getViewPitch(), session.sessionId);
            }

            if (session.viewing || session.searching) {
                if (session.viewing && player.getInventory().getSelectedSlot() != session.heldSlotAtViewStart
                    && !session.linkToken.equals(EndersentEyeData.getLinkToken(player.getOffhandItem()))) {
                    exitViewing(player, session, eye, EyeStateS2C.REASON_NORMAL);
                    continue;
                }

                // Staggered chunk radius expansion (2 -> 3 -> 4) so chunks stream from camera center outward without tick spikes.
                int targetRadius = Math.clamp(player.requestedViewDistance(), MIN_EYE_VIEW_CHUNK_RADIUS, getConfiguredViewChunkRadius());
                boolean radiusChanged = false;
                if (session.streamedRadius > targetRadius) {
                    session.streamedRadius = targetRadius;
                    radiusChanged = true;
                } else if (session.streamedRadius < targetRadius) {
                    session.streamExpandTicker++;
                    if (session.streamExpandTicker >= 5) {
                        session.streamExpandTicker = 0;
                        session.streamedRadius++;
                        radiusChanged = true;
                    }
                }

                ChunkPos eyeChunk = eye.chunkPosition();
                ChunkPos prevChunk = session.trackedEyeChunk;
                if (!eyeChunk.equals(prevChunk) || radiusChanged) {
                    session.trackedEyeChunk = eyeChunk;
                    refreshChunkTracking(level, player, prevChunk, eyeChunk);
                }
            }
        }

        if (!PENDING_RESETS.isEmpty()) {
            for (int i = 0; i < PENDING_RESETS.size(); i++) {
                PendingSessionReset reset = PENDING_RESETS.get(i);
                cleanupRemovedSession(server, reset.player(), reset.session(), false);
            }
            PENDING_RESETS.clear();
        }
    }

    private static void refreshChunkTracking(
        ServerLevel level,
        ServerPlayer player,
        @Nullable ChunkPos oldEyeChunk,
        @Nullable ChunkPos newEyeChunk
    ) {
        if (level.getChunkSource().chunkMap instanceof EyeChunkMapAccess access) {
            access.vanillaIdeas$refreshEyeTracking(player, oldEyeChunk, newEyeChunk);
        }
    }

    private static @Nullable EndersentEyeEntity resolveEye(ServerLevel level, PlayerEyeSession session) {
        var eye = session.eye;
        return eye.level() == level && !eye.isRemoved() ? eye : null;
    }

    private static @Nullable InteractionHand findHeldHandMatching(ServerPlayer player, UUID token) {
        if (token.equals(EndersentEyeData.getLinkToken(player.getMainHandItem()))) {
            return InteractionHand.MAIN_HAND;
        }
        if (token.equals(EndersentEyeData.getLinkToken(player.getOffhandItem()))) {
            return InteractionHand.OFF_HAND;
        }
        return null;
    }

    private static boolean hasLinkedStackInInventoryCached(ServerPlayer player, PlayerEyeSession session) {
        Inventory inv = player.getInventory();
        int cached = session.cachedInventorySlot;
        if (cached >= 0 && cached < inv.getContainerSize()) {
            ItemStack st = inv.getItem(cached);
            if (!st.isEmpty() && st.is(EndersentContent.ENDERSENT_EYE) && session.linkToken.equals(EndersentEyeData.getLinkToken(st))) {
                return true;
            }
        }
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (i == cached) {
                continue;
            }
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && st.is(EndersentContent.ENDERSENT_EYE) && session.linkToken.equals(EndersentEyeData.getLinkToken(st))) {
                session.cachedInventorySlot = i;
                return true;
            }
        }
        return false;
    }

    public static void clearInventoryCopies(ServerPlayer player, @Nullable UUID onlyToken) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && st.is(EndersentContent.ENDERSENT_EYE) && EndersentEyeData.isActive(st)) {
                if (onlyToken == null || onlyToken.equals(EndersentEyeData.getLinkToken(st))) {
                    EndersentEyeData.clear(st);
                }
            }
        }
        ItemStack carried = player.containerMenu.getCarried();
        if (!carried.isEmpty() && carried.is(EndersentContent.ENDERSENT_EYE) && EndersentEyeData.isActive(carried)) {
            if (onlyToken == null || onlyToken.equals(EndersentEyeData.getLinkToken(carried))) {
                EndersentEyeData.clear(carried);
            }
        }
    }

    private static void sendStateToOwner(
        ServerPlayer player,
        boolean hasSession,
        boolean viewing,
        int eyeId,
        long sessionId,
        byte reason,
        float yaw,
        float pitch
    ) {
        if (ServerPlayNetworking.canSend(player, EyeStateS2C.TYPE)) {
            Vec3 position = viewing && player.level().getEntity(eyeId) instanceof EndersentEyeEntity eye
                ? eye.position() : Vec3.ZERO;
            ServerPlayNetworking.send(player, new EyeStateS2C(hasSession, viewing, eyeId, sessionId, reason, yaw, pitch, position));
        }
    }

    private static void broadcastViewerState(ServerPlayer viewer, boolean viewing) {
        EyeViewerSyncS2C payload = new EyeViewerSyncS2C(viewer.getId(), viewing);
        if (ServerPlayNetworking.canSend(viewer, EyeViewerSyncS2C.TYPE)) {
            ServerPlayNetworking.send(viewer, payload);
        }
        for (ServerPlayer tracker : PlayerLookup.tracking(viewer)) {
            if (ServerPlayNetworking.canSend(tracker, EyeViewerSyncS2C.TYPE)) {
                ServerPlayNetworking.send(tracker, payload);
            }
        }
    }

    public static void closeActiveEyes(MinecraftServer server) {
        if (SESSIONS.isEmpty()) return;
        for (var player : server.getPlayerList().getPlayers()) {
            if (hasActiveSession(player)) resetSession(player, false);
        }
    }

    private static void clearAll(MinecraftServer server) {
        for (PlayerEyeSession session : SESSIONS.values()) {
            ServerLevel level = server.getLevel(session.dimension);
            if (level != null) {
                session.trackedEyeChunk = null;
                EndersentEyeEntity eye = resolveEye(level, session);
                if (eye != null) {
                    eye.discard();
                }
            }
        }
        SESSIONS.clear();
        PENDING_RESETS.clear();
    }

    private static long currentTick(ServerPlayer player) {
        return player.level().getServer().getTickCount();
    }

    public interface EyeChunkMapAccess {
        void vanillaIdeas$refreshEyeEntity(ServerPlayer player, int entityId);

        void vanillaIdeas$refreshEyeTracking(ServerPlayer player, @Nullable ChunkPos oldEyeChunk, @Nullable ChunkPos newEyeChunk);
    }

    public interface EyeTrackedEntityBridge {
        void vanillaIdeas$updatePlayer(ServerPlayer player);
    }

    public static void sanitizeAfterContainerClick(ServerPlayer player) {
        if (SESSIONS.isEmpty()) {
            return;
        }
        PlayerEyeSession session = SESSIONS.get(player.getUUID());
        if (session == null) {
            return;
        }
        if (!hasLinkedStackInInventoryCached(player, session)) {
            resetSession(player, false);
        }
    }

    private record PendingSessionReset(@Nullable ServerPlayer player, PlayerEyeSession session) {}

    private static final class PlayerEyeSession {
        final UUID ownerUuid;
        final UUID linkToken;
        final long sessionId;
        final int entityId;
        final EndersentEyeEntity eye;
        final ResourceKey<Level> dimension;
        boolean viewing;
        boolean searching;
        @Nullable EndersentEyeSearch search;
        float viewYaw;
        float viewPitch;
        int heldSlotAtViewStart;
        int cachedInventorySlot;
        long lastSwitchTick;
        int streamedRadius = MIN_EYE_VIEW_CHUNK_RADIUS;
        int streamExpandTicker;
        @Nullable ChunkPos trackedEyeChunk;
        boolean forceInvalid;

        PlayerEyeSession(
            UUID ownerUuid,
            UUID linkToken,
            long sessionId,
            EndersentEyeEntity eye,
            ResourceKey<Level> dimension,
            float viewYaw,
            float viewPitch,
            int heldSlotAtViewStart,
            int cachedInventorySlot,
            long lastSwitchTick
        ) {
            this.ownerUuid = ownerUuid;
            this.linkToken = linkToken;
            this.sessionId = sessionId;
            this.entityId = eye.getId();
            this.eye = eye;
            this.dimension = dimension;
            this.viewYaw = viewYaw;
            this.viewPitch = viewPitch;
            this.heldSlotAtViewStart = heldSlotAtViewStart;
            this.cachedInventorySlot = cachedInventorySlot;
            this.lastSwitchTick = lastSwitchTick;
        }
    }
}
