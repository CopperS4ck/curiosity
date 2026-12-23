package io.github.vanillaideas.belt;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Virtual 7-slot Container backed directly by the player's equipped Tool Belt attachment:
 * index 0 = the Tool Belt itself (above shield slot),
 * indices 1..6 = the 6 utility slots stored inside the Tool Belt's DataComponents.CONTAINER.
 */
public final class ToolBeltContainer implements Container {
    public static final int TOTAL_SLOTS = 1 + ToolBelts.BELT_SLOTS;

    private final Player player;

    public ToolBeltContainer(Player player) {
        this.player = player;
    }

    @Override
    public int getContainerSize() {
        return TOTAL_SLOTS;
    }

    @Override
    public boolean isEmpty() {
        return ToolBelts.getEquippedBelt(this.player).isEmpty();
    }

    @Override
    public ItemStack getItem(int index) {
        if (index == 0) {
            return ToolBelts.getEquippedBelt(this.player);
        }
        ItemStack belt = ToolBelts.getEquippedBelt(this.player);
        return ToolBelts.getSlot(belt, index - 1);
    }

    @Override
    public ItemStack removeItem(int index, int count) {
        ItemStack current = getItem(index);
        if (current.isEmpty() || count <= 0) {
            return ItemStack.EMPTY;
        }
        if (index == 0) {
            ItemStack split = current.split(count);
            if (current.isEmpty()) {
                ToolBelts.setEquippedBelt(this.player, ItemStack.EMPTY);
            } else {
                ToolBelts.setEquippedBelt(this.player, current);
            }
            return split;
        }
        ItemStack belt = ToolBelts.getEquippedBelt(this.player);
        if (belt.isEmpty()) return ItemStack.EMPTY;
        ItemStack slotCopy = ToolBelts.getSlot(belt, index - 1);
        if (slotCopy.isEmpty()) return ItemStack.EMPTY;
        ItemStack taken = slotCopy.split(count);
        ToolBelts.setSlot(belt, index - 1, slotCopy.isEmpty() ? ItemStack.EMPTY : slotCopy);
        ToolBelts.syncBelt(this.player);
        return taken;
    }

    @Override
    public ItemStack removeItemNoUpdate(int index) {
        ItemStack current = getItem(index);
        if (current.isEmpty()) return ItemStack.EMPTY;
        setItem(index, ItemStack.EMPTY);
        return current;
    }

    @Override
    public void setItem(int index, ItemStack stack) {
        if (index == 0) {
            ToolBelts.setEquippedBelt(this.player, stack);
            return;
        }
        ItemStack belt = ToolBelts.getEquippedBelt(this.player);
        if (belt.isEmpty()) return;
        ToolBelts.setSlot(belt, index - 1, stack);
        ToolBelts.syncBelt(this.player);
    }

    @Override
    public void setChanged() {
        ToolBelts.syncBelt(this.player);
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public void clearContent() {
        ToolBelts.setEquippedBelt(this.player, ItemStack.EMPTY);
    }
}
