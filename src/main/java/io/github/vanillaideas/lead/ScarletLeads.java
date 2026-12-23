package io.github.vanillaideas.lead;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundSetEntityLinkPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.LeadItem;
import net.minecraft.world.level.gamerules.GameRules;

public final class ScarletLeads {
    private static final ResourceKey<Item> KEY = ResourceKey.create(Registries.ITEM, VanillaIdeas.id("scarlet_lead"));
    public static final Item ITEM = Registry.register(BuiltInRegistries.ITEM, KEY, new LeadItem(new Item.Properties().setId(KEY)));
    private static final AttachmentType<Boolean> SCARLET = AttachmentRegistry.<Boolean>builder()
        .persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all())
        .buildAndRegister(VanillaIdeas.id("scarlet_leash"));
    private static final AttachmentType<BlockPos> UNLOADED_HOLDER = AttachmentRegistry.createPersistent(
        VanillaIdeas.id("scarlet_leash_unloaded_holder"), BlockPos.CODEC);
    private static final AttachmentType<Long> MISSING_SINCE = AttachmentRegistry.create(VanillaIdeas.id("scarlet_leash_missing_since"));

    private ScarletLeads() {}

    public static void register() {
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            var stack = player.getItemInHand(hand);
            if (!stack.is(ITEM) || player.isSpectator() || !entity.isAlive() || !(entity instanceof Leashable leash)
                || leash.getLeashData() != null || !leash.canHaveALeashAttachedTo(player)) return InteractionResult.PASS;
            if (level instanceof ServerLevel) {
                attach(entity, leash, player);
                entity.playSound(SoundEvents.LEAD_TIED);
                stack.consume(1, player);
                return InteractionResult.SUCCESS_SERVER;
            }
            return InteractionResult.SUCCESS;
        });
    }

    public static boolean isScarlet(Entity entity) {
        return Boolean.TRUE.equals(entity.getAttached(SCARLET));
    }

    public static void attach(Entity entity, Leashable leash, Entity holder) {
        entity.setAttached(SCARLET, true);
        leash.setLeashedTo(holder, true);
    }

    public static void clear(Entity entity) {
        entity.removeAttached(SCARLET);
        entity.removeAttached(UNLOADED_HOLDER);
        entity.removeAttached(MISSING_SINCE);
    }

    public static <E extends Entity & Leashable> boolean waitForHolder(ServerLevel level, E entity) {
        if (!isScarlet(entity)) return false;
        var link = entity.getLeashData();
        if (link == null) return false;
        Entity holder = link.leashHolder;
        if (holder != null && (holder.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK
            || holder.getRemovalReason() == Entity.RemovalReason.UNLOADED_WITH_PLAYER)) {
            link.leashHolder = null;
            link.delayedLeashInfo = Either.left(holder.getUUID());
            link.angularMomentum = 0;
            entity.setAttached(UNLOADED_HOLDER, holder.blockPosition());
            level.getChunkSource().sendToTrackingPlayers(entity, new ClientboundSetEntityLinkPacket(entity, null));
            return true;
        }

        if (link.delayedLeashInfo == null || link.delayedLeashInfo.left().isEmpty()) return false;
        if ((entity.tickCount + entity.getId()) % 20 != 0) return true;
        var holderId = link.delayedLeashInfo.left().get();
        Entity restored = level.getEntity(holderId);
        if (restored != null && restored.canInteractWithLevel()) {
            entity.setLeashedTo(restored, true);
            entity.removeAttached(UNLOADED_HOLDER);
            entity.removeAttached(MISSING_SINCE);
            return false;
        }

        BlockPos lastPosition = entity.getAttached(UNLOADED_HOLDER);
        var playerInAnotherWorld = level.getServer().getPlayerList().getPlayer(holderId);
        boolean movedDimension = playerInAnotherWorld != null && playerInAnotherWorld.level() != level;
        if (!movedDimension && lastPosition != null && !level.hasChunkAt(lastPosition)) {
            if (entity.hasAttached(MISSING_SINCE)) entity.removeAttached(MISSING_SINCE);
            return true;
        }
        long now = level.getGameTime();
        long missingSince = entity.getAttachedOrCreate(MISSING_SINCE, () -> now);
        if (movedDimension || now - missingSince >= 100) {
            entity.setLeashData(null);
            if (level.getGameRules().get(GameRules.ENTITY_DROPS)) entity.spawnAtLocation(level, ITEM);
            clear(entity);
        }
        return true;
    }
}
