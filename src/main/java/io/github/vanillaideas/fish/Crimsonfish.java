package io.github.vanillaideas.fish;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import io.github.vanillaideas.VanillaIdeas;
import static io.github.vanillaideas.VanillaIdeas.registerItem;
import io.github.vanillaideas.moon.BloodMoon;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.Difficulty;
import java.util.EnumSet;
import net.minecraft.world.entity.animal.fish.Cod;
import net.minecraft.world.food.Foods;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;


public final class Crimsonfish extends Cod {
    private static final ResourceKey<EntityType<?>> KEY = ResourceKey.create(Registries.ENTITY_TYPE, VanillaIdeas.id("crimsonfish"));
    public static final EntityType<Crimsonfish> TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
        EntityType.Builder.<Crimsonfish>of(Crimsonfish::new, MobCategory.WATER_AMBIENT)
            .sized(0.6F, 0.4F).clientTrackingRange(4).build(KEY));
    public static final Item FISH = registerItem("crimsonfish", properties -> new Item(properties.rarity(Rarity.UNCOMMON).food(Foods.COD)));
    public static final Item BUCKET = registerItem("crimsonfish_bucket", properties -> new MobBucketItem(TYPE, Fluids.WATER,
        SoundEvents.BUCKET_EMPTY_FISH, properties.stacksTo(1).component(DataComponents.BUCKET_ENTITY_DATA, CustomData.EMPTY)));
    public static final Item EGG = registerItem("crimsonfish_spawn_egg", properties -> new SpawnEggItem(properties
        .component(DataComponents.ENTITY_DATA, TypedEntityData.of(TYPE, new CompoundTag()))));

    public Crimsonfish(EntityType<? extends Crimsonfish> type, Level level) {
        super(type, level);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        goalSelector.addGoal(1, new MoonBite());
    }

    @Override
    public ItemStack getBucketItemStack() {
        return BUCKET.getDefaultInstance();
    }

    @Override
    public int getMaxSchoolSize() {
        return 4;
    }

    public static void register() {
        FabricDefaultAttributeRegistry.register(TYPE, Cod.createAttributes()
            .add(Attributes.MAX_HEALTH, 6.0).add(Attributes.MOVEMENT_SPEED, 0.76).add(Attributes.ATTACK_DAMAGE, 3.0));
        SpawnPlacements.register(TYPE, SpawnPlacementTypes.IN_WATER, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            (type, level, reason, pos, random) ->
                (reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION
                    || IdeasConfig.enabled(Feature.CRIMSONFISH)
                    && level.getLevel() instanceof ServerLevel server && BloodMoon.isActive(server))
                    && checkSurfaceWaterAnimalSpawnRules(type, level, reason, pos, random));
        BiomeModifications.addSpawn(BiomeSelectors.tag(BiomeTags.IS_OCEAN).or(BiomeSelectors.tag(BiomeTags.IS_RIVER)),
            MobCategory.WATER_AMBIENT, TYPE, 1, 2, 4);
        LootTableEvents.MODIFY_DROPS.register((entry, context, drops) -> {
            if (IdeasConfig.enabled(Feature.CRIMSONFISH)
                && entry.is(BuiltInLootTables.FISHING_FISH)
                && context.getOptional(LootContextParams.THIS_ENTITY) instanceof FishingHook
                && BloodMoon.isActive(context.getLevel())
                && context.getRandom().nextFloat() < 0.30F) {
                drops.clear();
                drops.add(FISH.getDefaultInstance());
            }
        });
        CrimsonBrewing.register();
    }

    private final class MoonBite extends Goal {
        private static final double RANGE_SQR = 12 * 12;
        private static final double BITE_RANGE_SQR = 1.1 * 1.1;
        private static final double CHASE_SPEED = 1.18;
        private final TargetingConditions conditions = TargetingConditions.forCombat().range(12)
            .selector((entity, level) -> entity.isInWater());
        private Player victim;
        private int nextSearch = -1;
        private int nextPath;
        private int nextBite;
        private int failedPaths;

        MoonBite() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (!(level() instanceof ServerLevel server) || !canHunt(server)) {
                nextSearch = -1;
                return false;
            }
            if (nextSearch < 0) {
                nextSearch = tickCount + getRandom().nextInt(10);
            }
            if (tickCount < nextSearch) {
                return false;
            }
            nextSearch = tickCount + getRandom().nextIntBetweenInclusive(10, 20);
            victim = server.getNearestPlayer(conditions, Crimsonfish.this, getX(), getY(), getZ());
            return victim != null;
        }

        @Override
        public boolean canContinueToUse() {
            return level() instanceof ServerLevel server && canHunt(server)
                && victim != null && victim.isAlive() && victim.isInWater()
                && canAttack(victim) && distanceToSqr(victim) <= RANGE_SQR && failedPaths < 3;
        }

        private boolean canHunt(ServerLevel server) {
            return IdeasConfig.server().passiveAggression
                && isInWater() && server.getDifficulty() != Difficulty.PEACEFUL && BloodMoon.isActive(server);
        }

        @Override
        public void start() {
            failedPaths = 0;
            nextPath = tickCount;
            getNavigation().stop();
        }

        @Override
        public void stop() {
            victim = null;
            getNavigation().stop();
            nextSearch = tickCount + getRandom().nextIntBetweenInclusive(10, 20);
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            if (victim == null || !victim.isInWater() || !isInWater() || !victim.isAlive()) {
                return;
            }
            getLookControl().setLookAt(victim, 30F, 25F);
            if (distanceToSqr(victim) <= BITE_RANGE_SQR && getSensing().hasLineOfSight(victim)) {
                if (!getNavigation().isDone()) {
                    getNavigation().stop();
                }
                if (tickCount >= nextBite && level() instanceof ServerLevel server && canHunt(server)) {
                    nextBite = tickCount + 30;
                    if (doHurtTarget(server, victim)) {
                        var direction = victim.position().subtract(position()).normalize();
                        addDeltaMovement(new net.minecraft.world.phys.Vec3(direction.x * 0.14, 0, direction.z * 0.14));
                        playSound(SoundEvents.PUFFER_FISH_STING, 0.55F, 0.9F + getRandom().nextFloat() * 0.2F);
                    }
                }
            } else if (tickCount >= nextPath) {
                nextPath = tickCount + getRandom().nextIntBetweenInclusive(10, 20);
                failedPaths = getNavigation().moveTo(victim, CHASE_SPEED) ? 0 : failedPaths + 1;
            }
        }
    }

}
