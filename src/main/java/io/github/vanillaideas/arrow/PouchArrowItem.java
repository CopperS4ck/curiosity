package io.github.vanillaideas.arrow;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.TooltipDisplay;

public final class PouchArrowItem extends FletchedArrowItem {
    public static final int CAPACITY = 2;

    public record PouchTooltip(BundleContents contents) implements TooltipComponent {}

    public PouchArrowItem(Properties properties) {
        super(properties, ModArrows.POUCH_TYPE);
    }

    public static BundleContents contents(ItemStack stack) {
        return stack.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY);
    }

    public static boolean hasItems(ItemStack stack) {
        return !contents(stack).isEmpty();
    }

    public static void clear(ItemStack stack) {
        stack.remove(DataComponents.BUNDLE_CONTENTS);
        stack.set(DataComponents.MAX_STACK_SIZE, 64);
    }

    @Override
    public void onDestroyed(ItemEntity entity) {
        ItemStack stack = entity.getItem();
        BundleContents stored = contents(stack);
        if (!stored.isEmpty()) {
            clear(stack);
            ItemUtils.onContainerDestroyed(entity, stored.itemCopies());
        }
    }

    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    @Override
    public Optional<TooltipComponent> getTooltipImage(ItemStack stack) {
        return stack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT)
            .shows(DataComponents.BUNDLE_CONTENTS)
            ? Optional.of(new PouchTooltip(contents(stack))) : Optional.empty();
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack arrow, Slot slot, ClickAction action, Player player) {
        ItemStack other = slot.getItem();
        if (action == ClickAction.PRIMARY && !other.isEmpty()) {
            if (!canInsert(arrow, other) || !slot.allowModification(player)) {
                fail(player);
                return true;
            }
            ItemStack taken = slot.safeTake(1, 1, player);
            if (!taken.isEmpty()) {
                insert(arrow, taken, player);
            }
            return true;
        }
        if (action == ClickAction.SECONDARY && other.isEmpty() && hasItems(arrow)) {
            ItemStack remainder = slot.safeInsert(first(arrow));
            if (remainder.isEmpty()) {
                removeFirst(arrow, player);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack arrow, ItemStack other, Slot slot, ClickAction action,
                                            Player player, SlotAccess carried) {
        if (action == ClickAction.PRIMARY && !other.isEmpty()) {
            if (slot.allowModification(player) && canInsert(arrow, other)) {
                insert(arrow, other.split(1), player);
                slot.setChanged();
            } else {
                fail(player);
            }
            return true;
        }
        if (action == ClickAction.SECONDARY && other.isEmpty() && hasItems(arrow)) {
            if (slot.allowModification(player) && carried.set(first(arrow))) {
                removeFirst(arrow, player);
                slot.setChanged();
            }
            return true;
        }
        return false;
    }

    private static boolean canInsert(ItemStack arrow, ItemStack other) {
        return arrow.getCount() == 1 && contents(arrow).size() < CAPACITY
            && BundleContents.canItemBeInBundle(other)
            && !other.has(DataComponents.BUNDLE_CONTENTS)
            && !other.has(DataComponents.CONTAINER)
            && !other.has(DataComponents.BLOCK_ENTITY_DATA)
            && !other.has(DataComponents.CHARGED_PROJECTILES)
            && !other.has(DataComponents.BEES);
    }

    private static void insert(ItemStack arrow, ItemStack item, Player player) {
        List<ItemStackTemplate> items = new ArrayList<>(contents(arrow).items());
        items.addFirst(ItemStackTemplate.fromNonEmptyStack(item, 1));
        arrow.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.copyOf(items)));
        arrow.set(DataComponents.MAX_STACK_SIZE, 1);
        player.playSound(SoundEvents.BUNDLE_INSERT, 0.8F, 1.0F);
    }

    private static ItemStack first(ItemStack arrow) {
        return contents(arrow).items().getFirst().create();
    }

    private static void removeFirst(ItemStack arrow, Player player) {
        List<ItemStackTemplate> remaining = contents(arrow).items();
        if (remaining.size() == 1) {
            clear(arrow);
        } else {
            arrow.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.copyOf(remaining.subList(1, remaining.size()))));
        }
        player.playSound(SoundEvents.BUNDLE_REMOVE_ONE, 0.8F, 1.0F);
    }

    private static void fail(Player player) {
        player.playSound(SoundEvents.BUNDLE_INSERT_FAIL, 0.8F, 1.0F);
    }
}
