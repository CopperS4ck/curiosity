package io.github.vanillaideas.endersent;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Endersent's Eye — reusable artifact dropped by the Endersent boss.
 * RMB launches, halts, or toggles remote viewing through the Eye; LMB recalls it.
 */
public final class EndersentEyeItem extends Item {
    public EndersentEyeItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!IdeasConfig.forPlayer(player, Feature.ENDERSENT_EYE)) return InteractionResult.PASS;
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            boolean handled = EndersentEyeManager.handleRightClick(serverPlayer, hand, stack);
            return handled ? InteractionResult.SUCCESS_SERVER : InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, @Nullable EquipmentSlot slot) {
        if (EndersentEyeData.isActive(stack)) {
            if (entity instanceof ServerPlayer serverPlayer) {
                EndersentEyeManager.validateInventoryStack(serverPlayer, stack);
            } else {
                EndersentEyeData.clear(stack);
            }
        }
    }
}
