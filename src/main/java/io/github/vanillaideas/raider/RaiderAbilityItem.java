package io.github.vanillaideas.raider;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.Consumer;

final class RaiderAbilityItem extends Item {
    enum Kind { HORN, AMULET, POUCH }

    private final Kind kind;

    RaiderAbilityItem(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
    }

    static int charges(ItemStack stack) {
        CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        Float value = data == null ? null : data.getFloat(0);
        return value == null ? 0 : Math.clamp(value.intValue(), 0, 3);
    }

    static void setCharges(ItemStack stack, int charges) {
        stack.set(DataComponents.CUSTOM_MODEL_DATA,
            new CustomModelData(List.of((float) charges), List.of(), List.of(), List.of()));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (kind == Kind.HORN && !IdeasConfig.forPlayer(player, Feature.RAIDER_HORN)
            || kind == Kind.AMULET && !IdeasConfig.forPlayer(player, Feature.SOUL_ABILITIES)
            || kind == Kind.POUCH && !IdeasConfig.forPlayer(player, Feature.EXPERIENCE_POUCH)
            || player.isSpectator() || player.getCooldowns().isOnCooldown(stack)
            || kind == Kind.AMULET && charges(stack) == 0) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            switch (kind) {
                case HORN -> {
                    migrateHorn(stack);
                    RaiderSummons.useHorn(serverPlayer, stack, hand);
                }
                case AMULET -> RaiderSummons.useAmulet(serverPlayer, stack, hand);
                case POUCH -> RaiderSummons.usePouch(serverPlayer, stack);
            }
        } else if (kind == Kind.HORN && level.isClientSide()) {
            io.github.vanillaideas.client.PunchyCompat.playHornUse(hand);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, EquipmentSlot slot) {
        if (kind == Kind.HORN) {
            migrateHorn(stack);
        }
    }

    private static void migrateHorn(ItemStack stack) {
        if (stack.has(DataComponents.CUSTOM_MODEL_DATA)) {
            stack.setDamageValue(Math.max(stack.getDamageValue(), charges(stack)));
            stack.remove(DataComponents.CUSTOM_MODEL_DATA);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> output, TooltipFlag flag) {
        if (!IdeasConfig.client().itemTooltips) return;
        switch (kind) {
            case HORN -> {}
            case AMULET -> {
                output.accept(Component.translatable("item.vanilla_ideas.soul_amulet.charges", charges(stack)));
                output.accept(Component.translatable("item.vanilla_ideas.soul_amulet.abilities"));
                output.accept(Component.translatable("item.vanilla_ideas.soul_amulet.circle"));
                output.accept(Component.translatable("item.vanilla_ideas.soul_amulet.vexes"));
                output.accept(Component.translatable("item.vanilla_ideas.soul_amulet.void_rescue"));
            }
            case POUCH -> output.accept(Component.translatable("item.vanilla_ideas.experience_pouch.experience"));
        }
    }
}
