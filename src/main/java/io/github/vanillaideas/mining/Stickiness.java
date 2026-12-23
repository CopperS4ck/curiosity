package io.github.vanillaideas.mining;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.raider.RaiderEnchantments;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.function.BiConsumer;
import java.util.function.Supplier;

public final class Stickiness {
    public static final ResourceKey<Enchantment> KEY = ResourceKey.create(Registries.ENCHANTMENT, VanillaIdeas.id("stickiness"));
    private static final ThreadLocal<LootOwner> DEATH = new ThreadLocal<>();
    private static final ThreadLocal<LootOwner> SHEARING = new ThreadLocal<>();
    private static final ThreadLocal<BlockExperience> BLOCK_XP = new ThreadLocal<>();

    private Stickiness() {}

    public static boolean enchanted(ItemStack stack) {
        return IdeasConfig.enabled(Feature.STICKINESS) && RaiderEnchantments.has(stack, KEY);
    }

    public static boolean active(ServerPlayer player, ServerLevel level) {
        return player.level() == level && player.isAlive() && !player.hasDisconnected()
            && !player.isSpectator() && !player.hasInfiniteMaterials();
    }

    public static void collect(ServerPlayer player, ItemStack stack) {
        player.getInventory().add(stack);
    }

    public static void deathLoot(LivingEntity victim, ServerLevel level, DamageSource source, Operation<Void> original) {
        if (victim instanceof Player || !(source.getEntity() instanceof ServerPlayer player) || !active(player, level)
            || !(source.getDirectEntity() instanceof Projectile || source.isDirect()
                && (source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypeTags.IS_PLAYER_ATTACK)))
            || !enchanted(source.getWeaponItem())) {
            original.call(victim, level, source);
            return;
        }
        var parent = DEATH.get();
        DEATH.set(new LootOwner(victim, player));
        try {
            original.call(victim, level, source);
        } finally {
            restore(DEATH, parent);
        }
    }

    public static boolean collectDeathDrop(Entity entity, ServerLevel level, ItemStack stack) {
        LootOwner scope = DEATH.get();
        if (scope == null || scope.subject() != entity || !active(scope.player(), level)) {
            return false;
        }
        collect(scope.player(), stack);
        return stack.isEmpty();
    }

    public static Vec3 deathExperience(LivingEntity victim, Vec3 original) {
        LootOwner context = DEATH.get();
        return context != null && context.subject() == victim && victim.level() instanceof ServerLevel level
            && active(context.player(), level) ? context.player().position().add(0, 0.15, 0) : original;
    }

    public static void withBlockExperience(ServerPlayer player, BlockPos pos, Runnable action) {
        var previous = BLOCK_XP.get();
        BLOCK_XP.set(new BlockExperience(player, pos));
        try {
            action.run();
        } finally {
            restore(BLOCK_XP, previous);
        }
    }

    public static Vec3 blockExperience(ServerLevel level, BlockPos pos, Vec3 original) {
        var context = BLOCK_XP.get();
        return context != null && context.pos().equals(pos) && active(context.player(), level)
            ? context.player().position().add(0, 0.15, 0) : original;
    }

    public static <T> T withShearer(Entity target, ServerPlayer player, Supplier<T> action) {
        var parent = SHEARING.get();
        SHEARING.set(new LootOwner(target, player));
        try {
            return action.get();
        } finally {
            restore(SHEARING, parent);
        }
    }

    public static BiConsumer<ServerLevel, ItemStack> shearDrops(LivingEntity target,
        BiConsumer<ServerLevel, ItemStack> original) {
        LootOwner context = SHEARING.get();
        if (context == null || context.subject() != target) {
            return original;
        }
        return (level, stack) -> {
            if (active(context.player(), level)) {
                collect(context.player(), stack);
            }
            if (!stack.isEmpty()) {
                original.accept(level, stack);
            }
        };
    }

    public static DamageSource withWeapon(DamageSource source, ItemStack weapon) {
        ItemStack reported = source.getWeaponItem();
        if (reported == weapon || !enchanted(weapon) && !enchanted(reported)) {
            return source;
        }
        return new DamageSource(source.typeHolder(), source.getDirectEntity(), source.getEntity()) {
            @Override
            public ItemStack getWeaponItem() {
                return weapon;
            }
        };
    }

    private static <T> void restore(ThreadLocal<T> slot, T parent) {
        if (parent == null) {
            slot.remove();
        } else {
            slot.set(parent);
        }
    }

    private record LootOwner(Entity subject, ServerPlayer player) {}
    private record BlockExperience(ServerPlayer player, BlockPos pos) {}
}
