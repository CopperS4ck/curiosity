package io.github.vanillaideas.moon;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.mixin.BloodMoonEffectAccess;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.endersent.EndersentEntity;
import io.github.vanillaideas.raider.RaiderContent;
import java.util.Set;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.animal.wolf.Wolf;

@SuppressWarnings("UnstableApiUsage")
public final class BloodMoonEffects {
    private static final int SPEED = 1;
    private static final int INVISIBILITY = 2;
    private static final int RAGE = 4;
    private static final AttachmentType<Long> RAGE_ROLLED = AttachmentRegistry.createPersistent(
        VanillaIdeas.id("blood_moon_rage_rolled"), Codec.LONG);
    private static final AttachmentType<Grant> GRANT = AttachmentRegistry.createPersistent(VanillaIdeas.id("blood_moon_effects"),
        RecordCodecBuilder.create(builder -> builder.group(
            Codec.LONG.fieldOf("event").forGetter(Grant::event),
            Codec.intRange(1, 7).fieldOf("mask").forGetter(Grant::mask)
        ).apply(builder, Grant::new)));
    private static final AttachmentType<Set<Mob>> LOADED = AttachmentRegistry.create(
        VanillaIdeas.id("blood_moon_effect_mobs"), builder -> builder.initializer(ConcurrentHashMap::newKeySet));

    private BloodMoonEffects() {}

    private static final AttachmentType<Long> SURPLUS = AttachmentRegistry.createPersistent(
        VanillaIdeas.id("blood_moon_surplus"), Codec.LONG);
    private static final AttachmentType<ObjectLinkedOpenHashSet<Mob>> QUEUE = AttachmentRegistry.create(
        VanillaIdeas.id("blood_moon_surplus_queue"), builder -> builder.initializer(ObjectLinkedOpenHashSet::new));

    public static void markSurplus(ServerLevel level, Mob mob) {
        long event = BloodMoon.eventId(level);
        if (event == 0 || mob.isRemoved()) return;
        mob.setAttached(SURPLUS, event);
        level.getAttachedOrCreate(QUEUE).add(mob);
    }

    private static void cleanSurplus(ServerLevel level) {
        if (level.getGameTime() % 5 != 0) return;
        var queue = level.getAttached(QUEUE);
        if (queue == null || queue.isEmpty()) return;
        long current = BloodMoon.eventId(level);
        for (int i = Math.min(4, queue.size()); i > 0; i--) {
            Mob mob = queue.removeFirst();
            if (mob.isRemoved() || mob.level() != level || !mob.isAlive()) continue;
            Long event = mob.getAttached(SURPLUS);
            if (event == null) continue;
            if (mob.hasCustomName() || mob.isPersistenceRequired() || mob.isLeashed()
                    || mob instanceof TamableAnimal animal && animal.isTame()) {
                mob.removeAttached(SURPLUS);
            } else if (event == current || mob.isPassenger() || mob.isVehicle()
                    || mob.requiresCustomPersistence() || !hidden(level, mob)) {
                queue.add(mob);
            } else {
                mob.discard();
            }
        }
    }

    private static boolean hidden(ServerLevel level, Mob mob) {
        double nearest = Double.MAX_VALUE;
        for (var player : level.players()) {
            double distance = player.distanceToSqr(mob);
            if (distance <= 48 * 48 || distance <= 128 * 128 && player.hasLineOfSight(mob)) return false;
            nearest = Math.min(nearest, distance);
        }
        return mob.removeWhenFarAway(nearest);
    }

    static void register() {
        ServerTickEvents.END_LEVEL_TICK.register(BloodMoonEffects::cleanSurplus);
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof Mob mob) {
                if (mob.hasAttached(SURPLUS)) level.getAttachedOrCreate(QUEUE).add(mob);
                long event = BloodMoon.eventId(level);
                var grant = mob.getAttached(GRANT);
                if (grant != null) {
                    if (grant.event() == event) {
                        level.getAttachedOrCreate(LOADED).add(mob);
                        if (BloodMoonConfig.get().rageChance == 0F) removeRage(mob, level);
                    } else {
                        clear(mob, grant);
                    }
                }
                rollRage(mob, level, event, BloodMoonConfig.get().rageChance);
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof Mob mob && mob.hasAttached(SURPLUS)) {
                var queue = level.getAttached(QUEUE);
                if (queue != null) queue.remove(mob);
            }
            if (entity instanceof Mob mob && mob.hasAttached(GRANT)) {
                untrack(level, mob);
            }
        });
        ServerLivingEntityEvents.MOB_CONVERSION.register((original, replacement, params) -> {
            var rolled = original.getAttached(RAGE_ROLLED);
            if (rolled != null) replacement.setAttached(RAGE_ROLLED, rolled);
            var grant = original.getAttached(GRANT);
            if (grant != null && replacement.level() instanceof ServerLevel level) {
                transfer(original, replacement, grant, MobEffects.SPEED, SPEED);
                transfer(original, replacement, grant, MobEffects.INVISIBILITY, INVISIBILITY);
                transfer(original, replacement, grant, RaiderContent.RAGE_EFFECT, RAGE);
                if ((eligible(replacement) || (grant.mask() & RAGE) != 0 && eligibleForRage(replacement))
                    && grant.event() == BloodMoon.eventId(level)) {
                    replacement.setAttached(GRANT, grant);
                    level.getAttachedOrCreate(LOADED).add(replacement);
                } else {
                    clear(replacement, grant);
                }
            }
        });
    }

    static void roll(Mob mob, ServerLevel level) {
        if (!eligible(mob)) {
            return;
        }
        var random = mob.getRandom();
        int mask = 0;
        if (random.nextFloat() < 0.20F && apply(mob, MobEffects.SPEED, SPEED)) {
            mask |= SPEED;
        }
        if (random.nextFloat() < 0.05F && apply(mob, MobEffects.INVISIBILITY, INVISIBILITY)) {
            mask |= INVISIBILITY;
        }
        if (mask != 0) {
            grant(mob, level, BloodMoon.eventId(level), mask);
        }
    }

    static void startRage(ServerLevel level, long event) {
        float chance = BloodMoonConfig.get().rageChance;
        if (chance == 0F) return;
        for (var entity : level.getAllEntities()) {
            if (entity instanceof Mob mob) rollRage(mob, level, event, chance);
        }
    }

    private static void rollRage(Mob mob, ServerLevel level, long event, float chance) {
        if (event == 0L || chance == 0F || !eligibleForRage(mob)) return;
        if (mob.getAttachedOrElse(RAGE_ROLLED, 0L) == event) return;
        mob.setAttached(RAGE_ROLLED, event);
        if (level.getRandom().nextFloat() < chance && apply(mob, RaiderContent.RAGE_EFFECT, RAGE)) {
            grant(mob, level, event, RAGE);
        }
    }

    private static void grant(Mob mob, ServerLevel level, long event, int mask) {
        var existing = mob.getAttached(GRANT);
        if (existing != null && existing.event() == event) mask |= existing.mask();
        mob.setAttached(GRANT, new Grant(event, mask));
        level.getAttachedOrCreate(LOADED).add(mob);
    }

    private static boolean eligibleForRage(Mob mob) {
        return !(mob instanceof EndersentEntity) && (eligible(mob)
            || IdeasConfig.server().passiveAggression && mob instanceof net.minecraft.world.entity.animal.Animal
                && !(mob instanceof TamableAnimal tamable && tamable.isTame())
                && !mob.is(ConventionalEntityTypeTags.BOSSES));
    }

    private static boolean eligible(Mob mob) {
        return (mob instanceof Enemy || mob instanceof Wolf)
            && !mob.is(ConventionalEntityTypeTags.BOSSES)
            && !(mob instanceof EnderDragon) && !(mob instanceof WitherBoss)
            && (!(mob instanceof TamableAnimal tamable) || !tamable.isTame());
    }

    static void disableRage(ServerLevel level) {
        var loaded = level.getAttached(LOADED);
        if (loaded == null) return;
        for (Mob mob : loaded) removeRage(mob, level);
    }

    private static void removeRage(Mob mob, ServerLevel level) {
        var grant = mob.getAttached(GRANT);
        if (grant == null || (grant.mask() & RAGE) == 0) return;
        int others = grant.mask() & ~RAGE;
        if (others == 0) {
            mob.removeAttached(GRANT);
            untrack(level, mob);
        } else {
            mob.setAttached(GRANT, new Grant(grant.event(), others));
        }
        restore(mob, RAGE, RaiderContent.RAGE_EFFECT, RAGE);
    }

    static void endPreviousEvent(ServerLevel level, long event) {
        var loaded = level.getAttached(LOADED);
        if (loaded != null) {
            for (Mob mob : loaded) {
                var grant = mob.getAttached(GRANT);
                if (grant != null && grant.event() != event) {
                    clear(mob, grant);
                    loaded.remove(mob);
                }
            }
        }
    }

    private static boolean apply(Mob mob, Holder<MobEffect> effect, int flag) {
        var shell = overlay(effect, flag, mob.getEffect(effect));
        mob.forceAddEffect(shell, null);
        return mob.getEffect(effect) == shell;
    }

    // Vanilla ticks and saves the independent normal effect chain underneath the event layer.
    private static MobEffectInstance overlay(Holder<MobEffect> type, int flag, MobEffectInstance ordinary) {
        boolean ordinaryWins = ordinary != null && ordinary.getAmplifier() >= amplifier(flag);
        return new MobEffectInstance(type, MobEffectInstance.INFINITE_DURATION,
            ordinaryWins ? ordinary.getAmplifier() : amplifier(flag),
            ordinaryWins && ordinary.isAmbient(), !ordinaryWins || ordinary.isVisible(),
            ordinaryWins && ordinary.showIcon(), ordinary);
    }

    public static boolean merge(LivingEntity mob, MobEffectInstance active, MobEffectInstance incoming, Operation<Boolean> original) {
        int flag = managedFlag(mob, active);
        if (flag == 0) {
            return original.call(active, incoming);
        }
        var access = (BloodMoonEffectAccess) active;
        var ordinary = access.vanillaIdeas$hidden();
        if (ordinary == null) {
            access.vanillaIdeas$hidden(incoming);
        } else {
            original.call(ordinary, incoming);
        }
        return refresh(active, access, flag);
    }

    public static MobEffectInstance replace(LivingEntity mob, MobEffectInstance incoming) {
        int flag = flag(incoming.getEffect());
        if (flag != 0) {
            var current = mob.getEffect(incoming.getEffect());
            if (current != null && managedFlag(mob, current) != 0) {
                return overlay(incoming.getEffect(), flag, incoming);
            }
        }
        return incoming;
    }

    public static boolean tickOverlay(LivingEntity mob, MobEffectInstance active) {
        var access = (BloodMoonEffectAccess) active;
        var ordinary = access.vanillaIdeas$hidden();
        if (ordinary == null || !ordinary.endsWithin(0)) {
            return false;
        }
        int flag = managedFlag(mob, active);
        if (flag == 0) {
            return false;
        }
        access.vanillaIdeas$hidden(liveEffect(ordinary));
        return refresh(active, access, flag);
    }

    public static void removed(LivingEntity entity, MobEffectInstance effect) {
        int flag = managedFlag(entity, effect);
        if (flag == 0 || !(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) {
            return;
        }
        var grant = mob.getAttached(GRANT);
        int remaining = grant.mask() & ~flag;
        if (remaining == 0) {
            mob.removeAttached(GRANT);
            untrack(level, mob);
        } else {
            mob.setAttached(GRANT, new Grant(grant.event(), remaining));
        }
    }

    private static int managedFlag(LivingEntity mob, MobEffectInstance active) {
        if (!active.isInfiniteDuration()) {
            return 0;
        }
        int flag = flag(active.getEffect());
        var grant = flag == 0 ? null : mob.getAttached(GRANT);
        return grant != null && (grant.mask() & flag) != 0 ? flag : 0;
    }

    private static boolean refresh(MobEffectInstance active, BloodMoonEffectAccess access, int flag) {
        var ordinary = access.vanillaIdeas$hidden();
        boolean ordinaryWins = ordinary != null && ordinary.getAmplifier() >= amplifier(flag);
        int strength = ordinaryWins ? ordinary.getAmplifier() : amplifier(flag);
        boolean ambient = ordinaryWins && ordinary.isAmbient();
        boolean visible = !ordinaryWins || ordinary.isVisible();
        boolean icon = ordinaryWins && ordinary.showIcon();
        boolean changed = active.getAmplifier() != strength || active.isAmbient() != ambient
            || active.isVisible() != visible || active.showIcon() != icon;
        if (changed) {
            access.vanillaIdeas$amplifier(strength);
            access.vanillaIdeas$ambient(ambient);
            access.vanillaIdeas$visible(visible);
            access.vanillaIdeas$showIcon(icon);
        }
        return changed;
    }

    private static void clear(Mob mob, Grant grant) {
        mob.removeAttached(GRANT);
        restore(mob, grant.mask(), MobEffects.SPEED, SPEED);
        restore(mob, grant.mask(), MobEffects.INVISIBILITY, INVISIBILITY);
        restore(mob, grant.mask(), RaiderContent.RAGE_EFFECT, RAGE);
    }

    private static void restore(Mob mob, int mask, Holder<MobEffect> type, int flag) {
        var active = mob.getEffect(type);
        if ((mask & flag) != 0 && active != null && active.isInfiniteDuration()) {
            var ordinary = liveEffect(((BloodMoonEffectAccess) active).vanillaIdeas$hidden());
            if (ordinary == null) {
                mob.removeEffect(type);
            } else {
                mob.forceAddEffect(ordinary, null);
            }
        }
    }

    private static MobEffectInstance liveEffect(MobEffectInstance ordinary) {
        while (ordinary != null && ordinary.endsWithin(0)) {
            ordinary = ((BloodMoonEffectAccess) ordinary).vanillaIdeas$hidden();
        }
        return ordinary;
    }

    private static void transfer(Mob original, Mob replacement, Grant grant, Holder<MobEffect> type, int flag) {
        var source = original.getEffect(type);
        if ((grant.mask() & flag) != 0 && source != null && replacement.hasEffect(type)) {
            replacement.forceAddEffect(copy(source), null);
        }
    }

    private static MobEffectInstance copy(MobEffectInstance effect) {
        if (effect == null) {
            return null;
        }
        return new MobEffectInstance(effect.getEffect(), effect.getDuration(), effect.getAmplifier(), effect.isAmbient(),
            effect.isVisible(), effect.showIcon(), copy(((BloodMoonEffectAccess) effect).vanillaIdeas$hidden()));
    }

    private static void untrack(ServerLevel level, Mob mob) {
        var loaded = level.getAttached(LOADED);
        if (loaded != null) {
            loaded.remove(mob);
        }
    }

    private static int flag(Holder<MobEffect> type) {
        if (type.equals(MobEffects.SPEED)) {
            return SPEED;
        }
        if (type.equals(MobEffects.INVISIBILITY)) return INVISIBILITY;
        return type.equals(RaiderContent.RAGE_EFFECT) ? RAGE : 0;
    }

    private static int amplifier(int flag) {
        return flag == SPEED ? 2 : 0;
    }

    private record Grant(long event, int mask) {}
}
