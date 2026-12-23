package io.github.vanillaideas.belt;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.quiver.Quivers;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.function.Predicate;

/**
 * Tool Belt system: wearable in a dedicated inventory slot above the offhand shield.
 * Provides 6 utility slots above the inventory: 3 Bundles, 1 Quiver, 1 Compass, 1 Spyglass.
 */
@SuppressWarnings("UnstableApiUsage")
public final class ToolBelts {
    public static final int SLOT_BUNDLE_0 = 0;
    public static final int SLOT_BUNDLE_1 = 1;
    public static final int SLOT_BUNDLE_2 = 2;
    public static final int SLOT_QUIVER = 3;
    public static final int SLOT_COMPASS = 4;
    public static final int SLOT_SPYGLASS = 5;
    public static final int BELT_SLOTS = 6;

    public static final Identifier EMPTY_BELT_SLOT_ICON = VanillaIdeas.id("container/slot/tool_belt");
    public static final Identifier[] EMPTY_UTILITY_ICONS = {
        VanillaIdeas.id("container/slot/bundle"),
        VanillaIdeas.id("container/slot/bundle"),
        VanillaIdeas.id("container/slot/bundle"),
        VanillaIdeas.id("container/slot/quiver"),
        VanillaIdeas.id("container/slot/compass"),
        VanillaIdeas.id("container/slot/spyglass")
    };

    public static final ResourceKey<Item> TOOL_BELT_KEY =
        ResourceKey.create(Registries.ITEM, VanillaIdeas.id("tool_belt"));

    public static Item TOOL_BELT;

    public static final AttachmentType<ItemStack> EQUIPPED_BELT = AttachmentRegistry.<ItemStack>builder()
        .initializer(() -> ItemStack.EMPTY)
        .persistent(ItemStack.OPTIONAL_CODEC)
        .syncWith(ItemStack.OPTIONAL_STREAM_CODEC, AttachmentSyncPredicate.all())
        .buildAndRegister(VanillaIdeas.id("equipped_tool_belt"));

    private ToolBelts() {}

    public static void register() {
        TOOL_BELT = Registry.register(
            BuiltInRegistries.ITEM,
            TOOL_BELT_KEY,
            new ToolBeltItem(new Item.Properties().setId(TOOL_BELT_KEY).stacksTo(1))
        );

        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            if (alive || newPlayer.level().getGameRules().get(GameRules.KEEP_INVENTORY)) {
                ItemStack belt = getEquippedBelt(oldPlayer);
                if (!belt.isEmpty()) {
                    setEquippedBelt(newPlayer, belt.copy());
                }
            }
        });
    }

    public static ItemStack getEquippedBelt(LivingEntity entity) {
        ItemStack stack = entity.getAttachedOrElse(EQUIPPED_BELT, ItemStack.EMPTY);
        return stack == null ? ItemStack.EMPTY : stack;
    }

    public static void setEquippedBelt(LivingEntity entity, ItemStack stack) {
        if (stack.isEmpty()) {
            entity.removeAttached(EQUIPPED_BELT);
        } else {
            entity.setAttached(EQUIPPED_BELT, stack);
        }
    }

    public static void syncBelt(LivingEntity entity) {
        // Re-setting the attachment triggers Fabric's synced attachment update to all trackers + self.
        ItemStack current = getEquippedBelt(entity);
        setEquippedBelt(entity, current);
    }

    public static ItemStack getSlot(ItemStack belt, int slot) {
        if (belt.isEmpty() || slot < 0 || slot >= BELT_SLOTS) {
            return ItemStack.EMPTY;
        }
        ItemContainerContents contents = belt.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        if (contents == ItemContainerContents.EMPTY || slot >= contents.size()) {
            return ItemStack.EMPTY;
        }
        NonNullList<ItemStack> items = NonNullList.withSize(BELT_SLOTS, ItemStack.EMPTY);
        contents.copyInto(items);
        return items.get(slot);
    }

    public static void setSlot(ItemStack belt, int slot, ItemStack stack) {
        if (belt.isEmpty() || slot < 0 || slot >= BELT_SLOTS) {
            return;
        }
        ItemContainerContents contents = belt.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        if (stack.isEmpty() && (contents == ItemContainerContents.EMPTY || slot >= contents.size())) {
            return;
        }
        NonNullList<ItemStack> items = NonNullList.withSize(BELT_SLOTS, ItemStack.EMPTY);
        contents.copyInto(items);
        items.set(slot, stack);
        ItemContainerContents updated = ItemContainerContents.fromItems(items);
        if (updated == ItemContainerContents.EMPTY) {
            belt.remove(DataComponents.CONTAINER);
        } else {
            belt.set(DataComponents.CONTAINER, updated);
        }
    }

    public static void setBeltSlot(Player player, int slot, ItemStack stack) {
        ItemStack belt = getEquippedBelt(player);
        if (belt.isEmpty()) return;
        setSlot(belt, slot, stack);
        syncBelt(player);
    }

    public static ItemStack getQuiverFromBelt(LivingEntity entity) {
        return getQuiverFromBelt(getEquippedBelt(entity));
    }

    public static ItemStack getQuiverFromBelt(ItemStack belt) {
        if (belt.isEmpty()) return ItemStack.EMPTY;
        ItemStack q = getSlot(belt, SLOT_QUIVER);
        return q.is(Quivers.QUIVER) ? q : ItemStack.EMPTY;
    }

    public static boolean hasSpyglass(Player player) {
        var contents = equippedContents(player);
        if (contents.size() <= SLOT_SPYGLASS) return false;
        for (var entry : contents.nonEmptyItems()) {
            if (entry.item().value() == Items.SPYGLASS) return true;
        }
        return false;
    }

    private static ItemContainerContents equippedContents(Player player) {
        return getEquippedBelt(player).getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
    }

    public static boolean contains(Player player, TagKey<Item> tag) {
        var contents = equippedContents(player);
        if (contents.size() == 0) return false;
        for (var entry : contents.nonEmptyItems()) {
            if (entry.item().is(tag)) return true;
        }
        return false;
    }

    public static boolean contains(Player player, ItemStack stack) {
        var contents = equippedContents(player);
        if (contents.size() == 0 || stack.isEmpty()) return false;
        for (var entry : contents.nonEmptyItems()) {
            if (entry.item().value() == stack.getItem() && ItemStack.isSameItemSameComponents(entry.create(), stack)) {
                return true;
            }
        }
        return false;
    }

    public static boolean matchesAnyBeltItem(Player player, Predicate<ItemStack> predicate) {
        var contents = equippedContents(player);
        if (contents.size() == 0) return false;
        for (ItemStackTemplate tmpl : contents.nonEmptyItems()) {
            ItemStack item = tmpl.create();
            if (!item.isEmpty() && predicate.test(item)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isValidForBeltSlot(Player player, int beltSlot, ItemStack stack) {
        if (stack.isEmpty() || stack.is(TOOL_BELT)) {
            return false;
        }
        return switch (beltSlot) {
            case SLOT_BUNDLE_0, SLOT_BUNDLE_1, SLOT_BUNDLE_2 ->
                stack.is(ItemTags.BUNDLES) || stack.getItem() instanceof BundleItem;
            case SLOT_QUIVER ->
                stack.is(Quivers.QUIVER) && !player.getItemBySlot(EquipmentSlot.LEGS).is(Quivers.QUIVER);
            case SLOT_COMPASS ->
                stack.is(Items.COMPASS) || stack.is(Items.RECOVERY_COMPASS);
            case SLOT_SPYGLASS ->
                stack.is(Items.SPYGLASS);
            default -> false;
        };
    }

    public static int preferredSlotFor(Player player, ItemStack stack) {
        for (int i = 0; i < BELT_SLOTS; i++) {
            if (isValidForBeltSlot(player, i, stack)) {
                return i;
            }
        }
        return -1;
    }
}
