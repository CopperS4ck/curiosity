package io.github.vanillaideas;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;
import io.github.vanillaideas.mining.Stickiness;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

public final class VenomFang extends Item {
    public VenomFang(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        if (!IdeasConfig.client().itemTooltips) return;
        tooltip.accept(Component.empty());
        tooltip.accept(Component.translatable("item.modifiers.hand").withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.object(new AtlasSprite(AtlasIds.GUI, Identifier.withDefaultNamespace("hud/heart/full")))
            .append(" ").append(Component.translatable("item.vanilla_ideas.venom_fang.attack_damage", IdeasConfig.fangDamageForTooltip())
                .withStyle(ChatFormatting.DARK_GREEN)));
        tooltip.accept(Component.object(new AtlasSprite(AtlasIds.ITEMS, Identifier.withDefaultNamespace("item/clock_00")))
            .append(" ").append(Component.translatable("item.vanilla_ideas.venom_fang.cooldown",
                IdeasConfig.fangCooldownForTooltip()).withStyle(ChatFormatting.DARK_GREEN)));
    }

    public static boolean prefersOffhand(Player player) {
        if (!IdeasConfig.forPlayer(player, Feature.VENOM_FANG)) return false;
        ItemStack fang = player.getOffhandItem();
        return fang.is(VanillaIdeas.VENOM_FANG) && !player.getCooldowns().isOnCooldown(fang);
    }

    public static boolean isRealKnife(ItemStack stack) {
        var customName = stack.get(DataComponents.CUSTOM_NAME);
        if (customName == null) {
            return false;
        }
        String name = customName.getString().strip();
        return name.equalsIgnoreCase("Real Knife") || name.equalsIgnoreCase("Настоящий нож");
    }

    public static boolean strike(ServerPlayer player, Entity target, InteractionHand hand) {
        if (!IdeasConfig.enabled(Feature.VENOM_FANG)) return false;
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.is(VanillaIdeas.VENOM_FANG) || player.isSpectator() || player.getCooldowns().isOnCooldown(stack)
            || !target.isAttackable() || !player.isWithinEntityInteractionRange(target, 0) || target.skipAttackInteraction(player)) {
            return false;
        }
        if (target instanceof Player other && !player.canHarmPlayer(other)) {
            return false;
        }
        ServerLevel level = player.level();
        if (!target.hurtServer(level, Stickiness.withWeapon(player.damageSources().playerAttack(player), stack), io.github.vanillaideas.bracer.Bracers.counterattackDamage(player, IdeasConfig.server().fangDamage))) {
            return false;
        }
        io.github.vanillaideas.bracer.Bracers.consumeCounterattack(player);
        player.setLastHurtMob(target);
        player.getCooldowns().addCooldown(stack, IdeasConfig.server().fangCooldownSeconds * SharedConstants.TICKS_PER_SECOND);

        if (target instanceof LivingEntity living) {
            FangPoison.apply(living, player, 8);
        }

        boolean realKnife = isRealKnife(stack);
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        double dx = -Mth.sin(yaw);
        double dz = Mth.cos(yaw);
        // Match vanilla sweep placement and send one particle at the exact position.
        level.sendParticles(realKnife ? VanillaIdeas.RED_SLASH : VanillaIdeas.SLASH,
            player.getX() + dx, player.getY(0.5), player.getZ() + dz, 0, 0, 0, 0, 0);
        level.playSound(null, player.blockPosition(), realKnife ? VanillaIdeas.REAL_KNIFE : SoundEvents.PLAYER_ATTACK_SWEEP,
            player.getSoundSource(), realKnife ? 0.85F : 1.0F, 1.0F);
        stack.hurtAndBreak(1, player, hand);
        return true;
    }
}
