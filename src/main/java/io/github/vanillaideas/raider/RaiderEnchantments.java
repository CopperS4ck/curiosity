package io.github.vanillaideas.raider;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import io.github.vanillaideas.VanillaIdeas;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

public final class RaiderEnchantments {
    public static final ResourceKey<Enchantment> LAST_STAND = key("last_stand");
    public static final ResourceKey<Enchantment> AGILITY = key("agility");
    public static final ResourceKey<Enchantment> COUNTERATTACK = key("counterattack");
    public static final ResourceKey<Enchantment> REACH = key("reach");

    public static final ResourceKey<Enchantment> WISDOM = key("wisdom");

    private static final AttributeModifier REACH_MODIFIER =
        new AttributeModifier(VanillaIdeas.id("reach"), 2.0, AttributeModifier.Operation.ADD_VALUE);

    private RaiderEnchantments() {}

    static void register() {
        ServerEntityEvents.EQUIPMENT_CHANGE.register((entity, slot, previous, current) -> {
            if (slot != EquipmentSlot.CHEST || !(entity instanceof ServerPlayer player)) return;
            var range = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
            if (range == null) return;
            if (!current.isBroken() && has(current, REACH)) {
                range.addOrUpdateTransientModifier(REACH_MODIFIER);
            } else {
                range.removeModifier(REACH_MODIFIER);
            }
        });
    }

    private static ResourceKey<Enchantment> key(String path) {
        return ResourceKey.create(Registries.ENCHANTMENT, VanillaIdeas.id(path));
    }

    public static boolean has(ItemStack stack, ResourceKey<Enchantment> key) {
        if (stack != null && stack.isEnchanted()) {
            for (var enchantment : stack.getEnchantments().keySet()) {
                if (enchantment.is(key)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static float meleeDamage(DamageSource source, float damage) {
        if (source.isDirect() && meleeSource(source)
            && source.getEntity() instanceof LivingEntity attacker
            && !(attacker instanceof net.minecraft.world.entity.player.Player)) {
            return lastStand(attacker, source.getWeaponItem(), damage);
        }
        return damage;
    }

    public static float lastStand(LivingEntity attacker, ItemStack weapon, float damage) {
        return IdeasConfig.enabled(Feature.LAST_STAND) && attacker.getHealth() < attacker.getMaxHealth() * 0.5F && has(weapon, LAST_STAND)
            ? damage * 1.3F : damage;
    }

    public static boolean hasWisdom(DamageSource source) {
        return IdeasConfig.enabled(Feature.WISDOM) && source.getEntity() instanceof LivingEntity
            && (source.isDirect() && meleeSource(source) || source.getDirectEntity() instanceof Projectile)
            && has(source.getWeaponItem(), WISDOM);
    }

    private static boolean meleeSource(DamageSource source) {
        return source.is(DamageTypeTags.IS_PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
            || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO);
    }

    public static float agilitySpeed(LivingEntity player, float speed) {
        ItemStack stack = player.getUseItem();
        return (player instanceof net.minecraft.world.entity.player.Player p
            ? IdeasConfig.forPlayer(p, Feature.AGILITY) : IdeasConfig.enabled(Feature.AGILITY))
            && player.isBlocking() && stack.has(DataComponents.BLOCKS_ATTACKS) && has(stack, AGILITY)
            ? Math.max(speed, 0.65F) : speed;
    }
}
