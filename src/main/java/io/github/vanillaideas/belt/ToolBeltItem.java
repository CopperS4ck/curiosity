package io.github.vanillaideas.belt;

import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;

/**
 * Tool Belt item. Right-clicking equips or swaps it into the dedicated tool belt slot.
 */
public final class ToolBeltItem extends Item {
    public ToolBeltItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!level.isClientSide()) {
            ItemStack current = ToolBelts.getEquippedBelt(player);
            ToolBelts.setEquippedBelt(player, held.copy());
            if (current.isEmpty()) {
                held.shrink(1);
            } else {
                player.setItemInHand(hand, current);
            }
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1.0F, 1.0F);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void onDestroyed(ItemEntity entity) {
        ItemStack stack = entity.getItem();
        ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
        if (contents != null) {
            stack.remove(DataComponents.CONTAINER);
            ItemUtils.onContainerDestroyed(entity, contents.itemCopies());
        }
    }
}
