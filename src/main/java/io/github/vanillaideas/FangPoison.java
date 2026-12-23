package io.github.vanillaideas;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

public final class FangPoison {
    private static final ResourceKey<DamageType> DAMAGE =
        ResourceKey.create(Registries.DAMAGE_TYPE, VanillaIdeas.id("fang_poison"));
    private static final int DURATION = 100;

    public interface Dose {
        void vanillaIdeas$setDose(int duration, int damage);
    }

    private FangPoison() {}

    static void apply(LivingEntity target, LivingEntity source, int damage) {
        if (!target.isAlive() || target.hasEffect(MobEffects.POISON)) {
            return;
        }
        MobEffectInstance effect = new MobEffectInstance(MobEffects.POISON, DURATION);
        ((Dose) (Object) effect).vanillaIdeas$setDose(DURATION, damage);
        target.addEffect(effect, source);
    }

    public static void damage(ServerLevel level, LivingEntity target) {
        if (target.getHealth() > 1) {
            var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DAMAGE);
            target.hurtServer(level, new DamageSource(type), Math.min(1, target.getHealth() - 1));
        }
    }
}
