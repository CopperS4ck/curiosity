package io.github.vanillaideas.quiver;

import io.github.vanillaideas.belt.ToolBelts;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.Level;

import java.util.Optional;

/**
 * Wearable Quiver (Equippable in legs slot) holding up to 3 stacks of arrows.
 * Uses vanilla bundle-style click interactions inside inventories.
 */
public final class QuiverItem extends Item {
    private static final int BAR_COLOR = ARGB.colorFromFloat(1.0F, 0.44F, 0.53F, 1.0F);
    private static final int FULL_BAR_COLOR = ARGB.colorFromFloat(1.0F, 1.0F, 0.33F, 0.33F);

    public record QuiverTooltip(BundleContents contents, int selected) implements TooltipComponent {}

    public QuiverItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        // Mutual exclusion: cannot equip quiver on legs if a quiver is already inside the Tool Belt.
        if (!ToolBelts.getQuiverFromBelt(player).isEmpty()) {
            return InteractionResult.FAIL;
        }
        return super.use(level, player, hand);
    }

    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return Quivers.hasItems(stack);
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        int total = Quivers.totalArrows(stack);
        return Math.min(13, Math.max(1, (total * 13) / Quivers.MAX_TOTAL_ARROWS));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return Quivers.contents(stack).size() >= Quivers.MAX_STACKS
            && Quivers.totalArrows(stack) >= Quivers.MAX_TOTAL_ARROWS ? FULL_BAR_COLOR : BAR_COLOR;
    }

    @Override
    public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
        return Optional.of(new QuiverTooltip(Quivers.contents(stack), Quivers.selectedIndex(stack)));
    }

    @Override
    public void onDestroyed(ItemEntity entity) {
        ItemStack stack = entity.getItem();
        BundleContents stored = Quivers.contents(stack);
        if (!stored.isEmpty()) {
            Quivers.clear(stack);
            ItemUtils.onContainerDestroyed(entity, stored.itemCopies());
        }
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack quiver, Slot slot, ClickAction action, Player player) {
        ItemStack other = slot.getItem();
        if (action == ClickAction.PRIMARY && !other.isEmpty()) {
            if (!slot.allowModification(player) || !Quivers.isArrowItem(other)) {
                playFail(player);
                return true;
            }
            ItemStack moved = slot.safeTake(other.getCount(), other.getMaxStackSize(), player);
            if (!moved.isEmpty()) {
                boolean inserted = Quivers.tryInsert(quiver, moved);
                if (!moved.isEmpty()) {
                    slot.safeInsert(moved);
                }
                if (inserted) {
                    playInsert(player);
                } else {
                    playFail(player);
                }
            }
            return true;
        }
        if (action == ClickAction.SECONDARY && other.isEmpty() && Quivers.hasItems(quiver)) {
            if (!slot.allowModification(player)) return false;
            ItemStack removed = Quivers.removeSelectedStack(quiver);
            if (!removed.isEmpty()) {
                ItemStack leftover = slot.safeInsert(removed);
                if (!leftover.isEmpty()) {
                    Quivers.tryInsert(quiver, leftover);
                }
                playRemove(player);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack quiver, ItemStack other, Slot slot, ClickAction action,
                                            Player player, SlotAccess carried) {
        if (action == ClickAction.PRIMARY && !other.isEmpty()) {
            if (slot.allowModification(player) && Quivers.tryInsert(quiver, other)) {
                playInsert(player);
                slot.setChanged();
            } else {
                playFail(player);
            }
            return true;
        }
        if (action == ClickAction.SECONDARY && other.isEmpty() && Quivers.hasItems(quiver)) {
            if (slot.allowModification(player)) {
                ItemStack removed = Quivers.removeSelectedStack(quiver);
                if (!removed.isEmpty() && carried.set(removed)) {
                    playRemove(player);
                    slot.setChanged();
                } else if (!removed.isEmpty()) {
                    Quivers.tryInsert(quiver, removed);
                }
            }
            return true;
        }
        return false;
    }

    private static void playInsert(Player player) {
        player.playSound(SoundEvents.BUNDLE_INSERT, 0.8F, 0.8F + player.level().getRandom().nextFloat() * 0.4F);
    }

    private static void playRemove(Player player) {
        player.playSound(SoundEvents.BUNDLE_REMOVE_ONE, 0.8F, 0.8F + player.level().getRandom().nextFloat() * 0.4F);
    }

    private static void playFail(Player player) {
        player.playSound(SoundEvents.BUNDLE_INSERT_FAIL, 1.0F, 1.0F);
    }
}
