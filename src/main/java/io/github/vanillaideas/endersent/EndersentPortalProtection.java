package io.github.vanillaideas.endersent;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.pattern.BlockPattern;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.BlockHitResult;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Tracks stronghold End Portal locks bound to specific Endersent guardians.
 * Zero per-tick world scanning: evaluated strictly on portal block interaction or guardian death.
 */
@SuppressWarnings("UnstableApiUsage")
public final class EndersentPortalProtection {
    private static final AttachmentType<List<SanctumLock>> LOCKS = AttachmentRegistry.createPersistent(
        VanillaIdeas.id("endersent_portal_locks"),
        SanctumLock.CODEC.listOf()
    );

    private EndersentPortalProtection() {}

    public static void registerGuardianLock(ServerLevel level, BoundingBox portalRoomBox, BlockPos arenaCenter, UUID guardianId) {
        List<SanctumLock> existing = level.getAttached(LOCKS);
        List<SanctumLock> updated = existing == null ? new ArrayList<>() : new ArrayList<>(existing);
        updated.removeIf(lock -> lock.guardianId().equals(guardianId));
        SanctumLock lock = new SanctumLock(
            portalRoomBox.minX(), portalRoomBox.minY(), portalRoomBox.minZ(),
            portalRoomBox.maxX(), portalRoomBox.maxY(), portalRoomBox.maxZ(),
            arenaCenter, guardianId
        );
        updated.add(lock);
        level.setAttached(LOCKS, List.copyOf(updated));
        suppressPreLitPortalBlocks(level, portalRoomBox);
    }

    /**
     * Clears any pre-generated END_PORTAL blocks inside a guarded PortalRoom regardless of chunk generation order.
     */
    public static void suppressPreLitPortalBlocks(ServerLevel level, BoundingBox portalRoomBox) {
        int portalY = portalRoomBox.minY() + 3;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = portalRoomBox.minX(); x <= portalRoomBox.maxX(); x++) {
            for (int z = portalRoomBox.minZ(); z <= portalRoomBox.maxZ(); z++) {
                cursor.set(x, portalY, z);
                if (level.isLoaded(cursor) && level.getBlockState(cursor).is(Blocks.END_PORTAL)) {
                    level.setBlock(cursor, Blocks.CAVE_AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    public static boolean isPortalPosLocked(ServerLevel level, BlockPos pos) {
        return findLockAt(level, pos) != null;
    }

    public static void onGuardianDefeated(ServerLevel level, UUID guardianId) {
        List<SanctumLock> existing = level.getAttached(LOCKS);
        if (existing == null || existing.isEmpty()) {
            return;
        }
        SanctumLock released = null;
        List<SanctumLock> remaining = new ArrayList<>(existing.size());
        for (SanctumLock lock : existing) {
            if (lock.guardianId().equals(guardianId)) {
                released = lock;
            } else {
                remaining.add(lock);
            }
        }
        if (released == null) {
            return;
        }
        if (remaining.isEmpty()) {
            level.removeAttached(LOCKS);
        } else {
            level.setAttached(LOCKS, List.copyOf(remaining));
        }
        tryIgniteCompletedPortal(level, released);
    }

    /**
     * If all 12 End Portal Frames inside the unlocked portal room already hold Eyes of Ender,
     * activate the End Portal immediately upon the Endersent's defeat.
     */
    private static void tryIgniteCompletedPortal(ServerLevel level, SanctumLock lock) {
        for (int x = lock.minX; x <= lock.maxX; x++) {
            for (int z = lock.minZ; z <= lock.maxZ; z++) {
                for (int y = lock.minY; y <= lock.maxY; y++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.is(Blocks.END_PORTAL_FRAME) && state.getValue(EndPortalFrameBlock.HAS_EYE)) {
                        BlockPattern.BlockPatternMatch match = EndPortalFrameBlock.getOrCreatePortalShape().find(level, pos);
                        if (match != null) {
                            BlockPos topLeft = match.getFrontTopLeft().offset(-3, 0, -3);
                            for (int px = 0; px < 3; px++) {
                                for (int pz = 0; pz < 3; pz++) {
                                    BlockPos portalPos = topLeft.offset(px, 0, pz);
                                    if (!level.getBlockState(portalPos).is(Blocks.END_PORTAL)) {
                                        level.destroyBlock(portalPos, true, null);
                                        level.setBlock(portalPos, Blocks.END_PORTAL.defaultBlockState(), Block.UPDATE_CLIENTS);
                                    }
                                }
                            }
                            level.globalLevelEvent(1038, topLeft.offset(1, 0, 1), 0);
                            return;
                        }
                    }
                }
            }
        }
    }

    public static InteractionResult onUseBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator()) {
            return InteractionResult.PASS;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!state.is(Blocks.END_PORTAL_FRAME)) {
            return InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.PASS;
        }
        SanctumLock lock = findLockAt(serverLevel, pos);
        if (lock == null) {
            return InteractionResult.PASS;
        }

        boolean hasEyeAlready = state.getValue(EndPortalFrameBlock.HAS_EYE);
        boolean holdingEye = player.getItemInHand(hand).is(Items.ENDER_EYE);

        // If clicking an already-filled frame (including when all 12 eyes are placed), or attempting
        // to insert the final 12th eye, deny activation with End feedback and actionbar hint.
        if (hasEyeAlready || (holdingEye && countNearbyFilledFrames(serverLevel, pos) >= 11)) {
            emitLockFeedback(serverLevel, player, pos);
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }

    private static int countNearbyFilledFrames(ServerLevel level, BlockPos center) {
        int filled = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                cursor.set(center.getX() + dx, center.getY(), center.getZ() + dz);
                BlockState bs = level.getBlockState(cursor);
                if (bs.is(Blocks.END_PORTAL_FRAME) && bs.getValue(EndPortalFrameBlock.HAS_EYE)) {
                    filled++;
                }
            }
        }
        return filled;
    }

    private static void emitLockFeedback(ServerLevel level, Player player, BlockPos pos) {
        level.sendParticles(
            ParticleTypes.PORTAL,
            pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
            18, 0.45, 0.35, 0.45, 0.12
        );
        level.playSound(
            null, pos, SoundEvents.ENDER_EYE_DEATH, SoundSource.BLOCKS, 0.85F, 0.72F
        );
        player.sendOverlayMessage(
            Component.translatable("message.vanilla_ideas.endersent.portal_locked").withStyle(ChatFormatting.DARK_PURPLE)
        );
    }

    private static SanctumLock findLockAt(ServerLevel level, BlockPos pos) {
        List<SanctumLock> list = level.getAttached(LOCKS);
        if (list == null || list.isEmpty()) {
            return null;
        }
        for (SanctumLock lock : list) {
            if (lock.contains(pos)) {
                return lock;
            }
        }
        return null;
    }

    public record SanctumLock(
        int minX, int minY, int minZ,
        int maxX, int maxY, int maxZ,
        BlockPos arenaCenter,
        UUID guardianId
    ) {
        static final Codec<SanctumLock> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("min_x").forGetter(SanctumLock::minX),
            Codec.INT.fieldOf("min_y").forGetter(SanctumLock::minY),
            Codec.INT.fieldOf("min_z").forGetter(SanctumLock::minZ),
            Codec.INT.fieldOf("max_x").forGetter(SanctumLock::maxX),
            Codec.INT.fieldOf("max_y").forGetter(SanctumLock::maxY),
            Codec.INT.fieldOf("max_z").forGetter(SanctumLock::maxZ),
            BlockPos.CODEC.fieldOf("arena_center").forGetter(SanctumLock::arenaCenter),
            UUIDUtil.CODEC.fieldOf("guardian_id").forGetter(SanctumLock::guardianId)
        ).apply(instance, SanctumLock::new));

        boolean contains(BlockPos pos) {
            return pos.getX() >= minX - 1 && pos.getX() <= maxX + 1
                && pos.getY() >= minY - 1 && pos.getY() <= maxY + 1
                && pos.getZ() >= minZ - 1 && pos.getZ() <= maxZ + 1;
        }
    }
}
