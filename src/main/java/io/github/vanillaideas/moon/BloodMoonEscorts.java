package io.github.vanillaideas.moon;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.lead.ScarletLeads;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.phys.Vec3;

final class BloodMoonEscorts {
    private static final AttachmentType<Boolean> SPAWN_ESCORTS =
        AttachmentRegistry.create(VanillaIdeas.id("spawn_scarlet_escorts"));

    private BloodMoonEscorts() {}

    static void register() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Zombie zombie && zombie.getType() == BloodMoonMobs.BLOOD_ZOMBIE
                && zombie.hasAttached(SPAWN_ESCORTS)) {
                zombie.removeAttached(SPAWN_ESCORTS);
                spawnPair(zombie, level);
            }
        });
    }

    static void prepare(Zombie zombie, ServerLevel level) {
        if (BloodMoonSpawns.isSpawning(level) && zombie.getRandom().nextDouble() < BloodMoonConfig.get().escortedZombieChance) {
            zombie.setAttached(SPAWN_ESCORTS, true);
        }
    }

    static boolean isEscorting(Wolf wolf) {
        if (wolf.isTame() || !ScarletLeads.isScarlet(wolf)) return false;
        var holder = wolf.getLeashHolder();
        return holder != null && holder.isAlive() && holder.getType() == BloodMoonMobs.BLOOD_ZOMBIE;
    }

    private static void spawnPair(Zombie zombie, ServerLevel level) {
        if (level.getEntitiesOfClass(Wolf.class, zombie.getBoundingBox().inflate(16), BloodMoonEscorts::isEscorting).size() >= 6) {
            return;
        }
        Wolf first = EntityTypes.WOLF.create(level, EntitySpawnReason.EVENT);
        Wolf second = EntityTypes.WOLF.create(level, EntitySpawnReason.EVENT);
        if (first == null || second == null || !findSpot(level, zombie, first, 0) || !findSpot(level, zombie, second, 4)
            || first.getBoundingBox().intersects(second.getBoundingBox())) return;

        if (!level.addFreshEntity(first)) return;
        if (!level.addFreshEntity(second)) {
            first.discard();
            return;
        }
        attach(first, zombie);
        attach(second, zombie);
    }

    private static boolean findSpot(ServerLevel level, Zombie zombie, Wolf wolf, int fromDirection) {
        var origin = zombie.blockPosition();
        for (int step = 0; step < 4; step++) {
            double angle = (fromDirection + step) * Math.PI / 4.0;
            double x = origin.getX() + 0.5 + Math.cos(angle) * 1.6;
            double z = origin.getZ() + 0.5 + Math.sin(angle) * 1.6;
            for (int dy = 0; dy >= -1; dy--) {
                BlockPos pos = BlockPos.containing(x, origin.getY() + dy, z);
                if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) continue;
                if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)) continue;
                wolf.snapTo(new Vec3(x, pos.getY(), z), zombie.getYRot(), 0);
                if (!level.noCollision(wolf) || !level.getFluidState(pos).isEmpty()) continue;
                wolf.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.EVENT, null);
                return true;
            }
        }
        return false;
    }

    private static void attach(Wolf wolf, Zombie zombie) {
        ScarletLeads.attach(wolf, wolf, zombie);
        wolf.setTarget(zombie.getTarget());
    }
}
