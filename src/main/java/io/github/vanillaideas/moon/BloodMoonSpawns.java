package io.github.vanillaideas.moon;

import io.github.vanillaideas.VanillaIdeas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.providers.VanillaEnchantmentProviders;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;

@SuppressWarnings("UnstableApiUsage")
public final class BloodMoonSpawns {
    public static final MobSpawnSettings.SpawnerData WOLF_PACK =
        new MobSpawnSettings.SpawnerData(EntityTypes.WOLF, UniformInt.of(2, 4));
    private static final TagKey<Biome> WOLF_BIOMES = TagKey.create(Registries.BIOME, VanillaIdeas.id("blood_moon_wolves"));
    private static final ThreadLocal<ServerLevel> SPAWN_LEVEL = new ThreadLocal<>();
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private BloodMoonSpawns() {}

    public static void spawnWithin(ServerLevel level, Runnable operation) {
        SPAWN_LEVEL.set(level);
        try {
            operation.run();
        } finally {
            SPAWN_LEVEL.remove();
        }
    }

    public static boolean isSpawning(ServerLevel level) {
        return BloodMoon.isActive(level) && level.getDifficulty() != Difficulty.PEACEFUL;
    }

    public static ServerLevel suspendBonus() {
        ServerLevel level = SPAWN_LEVEL.get();
        if (level != null) SPAWN_LEVEL.set(null);
        return level;
    }

    public static void resumeBonus(ServerLevel level) {
        SPAWN_LEVEL.set(level);
    }

    public static int cap(int vanilla, MobCategory category) {
        return category == MobCategory.MONSTER && SPAWN_LEVEL.get() != null
            ? Math.round(vanilla * BloodMoonConfig.get().monsterCap) : vanilla;
    }

    public static int attempts(int vanilla, ServerLevel level, MobCategory category) {
        return category == MobCategory.MONSTER && isSpawning(level) ? Math.round(vanilla * BloodMoonConfig.get().spawnRate) : vanilla;
    }

    public static EntityType<?> variant(ServerLevel level, EntityType<?> original) {
        if ((original == EntityTypes.ZOMBIE || original == EntityTypes.DROWNED) && isSpawning(level)
            && level.getRandom().nextFloat() < 0.15F) {
            return original == EntityTypes.ZOMBIE ? BloodMoonMobs.BLOOD_ZOMBIE : BloodMoonMobs.BLOOD_DROWNED;
        }
        return original;
    }

    public static boolean chooseWolf(ServerLevel level, BlockPos pos) {
        if (!isSpawning(level)) return false;
        float chance = BloodMoonConfig.get().wolfChance;
        return chance > 0 && io.github.vanillaideas.config.IdeasConfig.server().passiveAggression && level.getRandom().nextFloat() < chance && wolfHabitat(level, pos);
    }

    public static boolean wolfHabitat(ServerLevel level, BlockPos pos) {
        return level.getBiome(pos).is(WOLF_BIOMES) && level.getBlockState(pos.below()).is(BlockTags.WOLVES_SPAWNABLE_ON);
    }

    public static MobCategory category(Entity entity, MobCategory original) {
        if (original == MobCategory.UNDERGROUND_WATER_CREATURE && entity instanceof Mob mob && AzureMoon.isSurfaceSquid(mob)) {
            return MobCategory.WATER_CREATURE;
        }
        if (original == MobCategory.CREATURE && entity instanceof Wolf wolf) {
            var level = SPAWN_LEVEL.get();
            if (level != null && isHostile(wolf, level)) {
                return MobCategory.MONSTER;
            }
        }
        return original;
    }

    public static boolean isHostile(Wolf wolf, ServerLevel level) {
        return !wolf.isTame() && (isSpawning(level) || BloodMoonEscorts.isEscorting(wolf));
    }

    public static void refreshWolf(Wolf wolf, ServerLevel level) {
        if (isHostile(wolf, level)) {
            if (!wolf.isAngry()) {
                wolf.setAttached(BloodMoon.WOLF_EVENT, BloodMoon.eventId(level));
                wolf.setPersistentAngerEndTime(Long.MAX_VALUE);
            }
        } else if (wolf.hasAttached(BloodMoon.WOLF_EVENT)) {
            wolf.removeAttached(BloodMoon.WOLF_EVENT);
            if (!wolf.isTame()) {
                wolf.stopBeingAngry();
                wolf.setTarget(null);
            }
        }
    }

    public static void finish(Mob mob, ServerLevel level, MobCategory category, DifficultyInstance difficulty) {
        if (category != MobCategory.MONSTER || !isSpawning(level)) {
            return;
        }
        BloodMoonEffects.roll(mob, level);
        if (mob instanceof Wolf wolf) {
            wolf.setAttached(BloodMoon.WOLF_EVENT, BloodMoon.eventId(level));
            wolf.setPersistentAngerEndTime(Long.MAX_VALUE);
        } else if (mob instanceof Zombie || mob instanceof AbstractSkeleton) {
            var random = mob.getRandom();
            if (random.nextFloat() >= BloodMoonConfig.get().equipmentChance) {
                return;
            }
            int tier = random.nextFloat() < 0.015F ? 5 : switch (random.nextInt(4)) {
                case 0 -> 2;
                case 1 -> 3;
                default -> 4;
            };
            for (var slot : ARMOR) {
                if (mob.getItemBySlot(slot).isEmpty() && (slot == EquipmentSlot.HEAD || random.nextFloat() < 0.45F)) {
                    var item = Mob.getEquipmentForSlot(slot, tier);
                    if (item != null) {
                        equip(mob, slot, new ItemStack(item), level, difficulty);
                    }
                }
            }
            if (mob instanceof Zombie && mob.getMainHandItem().isEmpty() && random.nextFloat() < 0.25F) {
                equip(mob, EquipmentSlot.MAINHAND, new ItemStack(random.nextBoolean() ? Items.IRON_SWORD : Items.IRON_AXE), level, difficulty);
            }
        }
    }

    private static void equip(Mob mob, EquipmentSlot slot, ItemStack stack, ServerLevel level, DifficultyInstance difficulty) {
        if (mob.getRandom().nextFloat() < 0.2F) {
            EnchantmentHelper.enchantItemFromProvider(stack, level.registryAccess(), VanillaEnchantmentProviders.MOB_SPAWN_EQUIPMENT,
                difficulty, mob.getRandom());
        }
        mob.setItemSlot(slot, stack);
    }
}
