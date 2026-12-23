package io.github.vanillaideas.moon;

import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jspecify.annotations.Nullable;

public final class BloodMoonMobs {
    public static final EntityType<Zombie> BLOOD_ZOMBIE = register("blood_zombie", BloodZombie::new, Zombie.createAttributes());
    public static final EntityType<Drowned> BLOOD_DROWNED = register("blood_drowned", BloodDrowned::new, Drowned.createAttributes());

    private BloodMoonMobs() {}

    public static void register() {
        registerEgg("blood_zombie_spawn_egg", BLOOD_ZOMBIE);
        registerEgg("blood_drowned_spawn_egg", BLOOD_DROWNED);
    }

    public static EntityType<?> vanillaType(EntityType<?> type) {
        if (type == BLOOD_ZOMBIE) {
            return EntityTypes.ZOMBIE;
        }
        return type == BLOOD_DROWNED ? EntityTypes.DROWNED : type;
    }

    private static <T extends Zombie> EntityType<T> register(String name, EntityType.EntityFactory<T> factory,
            AttributeSupplier.Builder attributes) {
        var key = ResourceKey.create(Registries.ENTITY_TYPE, VanillaIdeas.id(name));
        var type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.of(factory, MobCategory.MONSTER)
            .sized(0.6F, 1.95F).eyeHeight(1.74F).passengerAttachments(2.0125F).ridingOffset(-0.7F)
            .clientTrackingRange(8).notInPeaceful().build(key));
        FabricDefaultAttributeRegistry.register(type, attributes
            .add(Attributes.MAX_HEALTH, 26.0)
            .add(Attributes.ATTACK_DAMAGE, 3.0 * 1.25)
            .add(Attributes.MOVEMENT_SPEED, 0.23F * 1.10));
        return type;
    }

    private static void registerEgg(String name, EntityType<?> type) {
        var key = ResourceKey.create(Registries.ITEM, VanillaIdeas.id(name));
        Registry.register(BuiltInRegistries.ITEM, key, new SpawnEggItem(new Item.Properties().setId(key).spawns(type)));
    }

    private static float distortedPitch(Mob mob, float basePitch) {
        float scale = mob.isBaby() ? 0.64F : 0.58F;
        float wobble = (mob.getRandom().nextFloat() - 0.5F) * 0.14F;
        return Math.clamp(basePitch * scale + wobble, 0.5F, 1.35F);
    }

    private static void playDistortedVoice(Mob mob, @Nullable SoundEvent sound, float volume, float pitch, Runnable baseCall) {
        baseCall.run();
        if (sound != null && !mob.isSilent()) {
            // Layer a detuned eerie harmonic using the vanilla sound so blood variants sound warped.
            mob.playSound(sound, volume * 0.48F, Math.clamp(pitch * 1.48F, 0.5F, 2.0F));
        }
    }

    private static final class BloodZombie extends Zombie {
        private BloodZombie(EntityType<Zombie> type, Level level) {
            super(type, level);
        }

        @Override
        public @Nullable SpawnGroupData finalizeSpawn(
            ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData group) {
            var result = super.finalizeSpawn(level, difficulty, reason, group);
            BloodMoonEscorts.prepare(this, level.getLevel());
            return result;
        }

        @Override
        protected EntityType<? extends Zombie> convertsToWhenDrowning() {
            return BLOOD_DROWNED;
        }

        @Override
        public float getVoicePitch() {
            return distortedPitch(this, super.getVoicePitch());
        }

        @Override
        public void makeSound(@Nullable SoundEvent sound) {
            playDistortedVoice(this, sound, getSoundVolume(), getVoicePitch(), () -> super.makeSound(sound));
        }
    }

    private static final class BloodDrowned extends Drowned {
        private BloodDrowned(EntityType<Drowned> type, Level level) {
            super(type, level);
        }

        @Override
        public float getVoicePitch() {
            return distortedPitch(this, super.getVoicePitch());
        }

        @Override
        public void makeSound(@Nullable SoundEvent sound) {
            playDistortedVoice(this, sound, getSoundVolume(), getVoicePitch(), () -> super.makeSound(sound));
        }
    }
}
