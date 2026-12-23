package io.github.vanillaideas.quiver;

import com.mojang.serialization.Codec;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.belt.ToolBelts;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.equipment.Equippable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Quiver item, data components, arrow storage helpers (up to 3 stacks),
 * and C2S cycling payload.
 */
public final class Quivers {
    public static final int MAX_STACKS = 3;
    public static final int MAX_TOTAL_ARROWS = MAX_STACKS * 64;

    public static final DataComponentType<Integer> SELECTED_SLOT = Registry.register(
        BuiltInRegistries.DATA_COMPONENT_TYPE,
        VanillaIdeas.id("quiver_selected"),
        DataComponentType.<Integer>builder()
            .persistent(Codec.INT)
            .networkSynchronized(ByteBufCodecs.VAR_INT)
            .build()
    );

    public static final ResourceKey<Item> QUIVER_KEY =
        ResourceKey.create(Registries.ITEM, VanillaIdeas.id("quiver"));

    public static Item QUIVER;

    private Quivers() {}

    public static void register() {
        QUIVER = Registry.register(
            BuiltInRegistries.ITEM,
            QUIVER_KEY,
            new QuiverItem(new Item.Properties()
                .setId(QUIVER_KEY)
                .stacksTo(1)
                .component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.LEGS)
                    .setEquipSound(SoundEvents.ARMOR_EQUIP_LEATHER)
                    .setSwappable(true)
                    .build()))
        );

        PayloadTypeRegistry.serverboundPlay().register(CyclePayload.TYPE, CyclePayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(CyclePayload.TYPE, (payload, context) ->
            context.server().execute(() -> {
                var player = context.player();
                ItemStack quiver = findEquippedQuiver(player);
                if (quiver.isEmpty() || !hasItems(quiver)) {
                    return;
                }
                int delta = payload.delta() >= 0 ? 1 : -1;
                if (cycleSelected(quiver, delta)) {
                    commitEquippedQuiver(player, quiver);
                    player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.BUNDLE_INSERT, SoundSource.PLAYERS, 0.35F, 1.35F);
                }
            })
        );
    }

    public static ItemStack findEquippedQuiver(LivingEntity entity) {
        ItemStack legs = entity.getItemBySlot(EquipmentSlot.LEGS);
        if (legs.is(QUIVER)) {
            return legs;
        }
        return ToolBelts.getQuiverFromBelt(entity);
    }

    /** Writes changes back to the belt container when the quiver lives in the Tool Belt instead of legs. */
    public static void commitEquippedQuiver(Player player, ItemStack quiver) {
        if (!player.getItemBySlot(EquipmentSlot.LEGS).is(QUIVER) && !ToolBelts.getQuiverFromBelt(player).isEmpty()) {
            ToolBelts.setBeltSlot(player, ToolBelts.SLOT_QUIVER, quiver);
        }
    }

    public static BundleContents contents(ItemStack quiver) {
        return quiver.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY);
    }

    public static boolean hasItems(ItemStack quiver) {
        return !contents(quiver).isEmpty();
    }

    public static int totalArrows(ItemStack quiver) {
        int total = 0;
        for (ItemStackTemplate tmpl : contents(quiver).items()) {
            total += tmpl.count();
        }
        return total;
    }

    public static int selectedIndex(ItemStack quiver) {
        int size = contents(quiver).size();
        if (size <= 0) return 0;
        int idx = quiver.getOrDefault(SELECTED_SLOT, 0);
        return Math.clamp(idx, 0, size - 1);
    }

    public static ItemStack getSelectedArrow(ItemStack quiver) {
        BundleContents c = contents(quiver);
        if (c.isEmpty()) return ItemStack.EMPTY;
        int idx = Math.clamp(quiver.getOrDefault(SELECTED_SLOT, 0), 0, c.size() - 1);
        return c.items().get(idx).create();
    }

    /**
     * Finds the selected arrow if it matches the weapon's predicate; otherwise falls back to
     * the first matching arrow stack inside the quiver.
     */
    public static ItemStack findMatchingArrow(ItemStack quiver, Predicate<ItemStack> predicate) {
        BundleContents c = contents(quiver);
        if (c.isEmpty()) return ItemStack.EMPTY;
        int sel = Math.clamp(quiver.getOrDefault(SELECTED_SLOT, 0), 0, c.size() - 1);
        ItemStack preferred = c.items().get(sel).create();
        if (predicate.test(preferred)) {
            return preferred;
        }
        for (int i = 0; i < c.size(); i++) {
            if (i == sel) continue;
            ItemStack candidate = c.items().get(i).create();
            if (predicate.test(candidate)) {
                return candidate;
            }
        }
        return ItemStack.EMPTY;
    }

    /** Consumes {@code count} arrows from the stack matching {@code target} (preferring selectedIndex). */
    public static ItemStack consumeMatchingArrow(ItemStack quiver, ItemStack target, int count) {
        if (count <= 0 || target.isEmpty()) return ItemStack.EMPTY;
        List<ItemStackTemplate> list = new ArrayList<>(contents(quiver).items());
        if (list.isEmpty()) return ItemStack.EMPTY;

        int sel = Math.clamp(quiver.getOrDefault(SELECTED_SLOT, 0), 0, list.size() - 1);
        int consumeIdx = -1;
        if (ItemStack.isSameItemSameComponents(list.get(sel).create(), target)) {
            consumeIdx = sel;
        } else {
            for (int i = 0; i < list.size(); i++) {
                if (ItemStack.isSameItemSameComponents(list.get(i).create(), target)) {
                    consumeIdx = i;
                    break;
                }
            }
        }
        if (consumeIdx < 0) return ItemStack.EMPTY;

        ItemStack stack = list.get(consumeIdx).create();
        if (stack.getCount() < count) return ItemStack.EMPTY;
        ItemStack used = stack.split(count);
        if (stack.isEmpty()) {
            list.remove(consumeIdx);
        } else {
            list.set(consumeIdx, ItemStackTemplate.fromNonEmptyStack(stack, stack.getCount()));
        }
        save(quiver, list, list.isEmpty() ? 0 : Math.clamp(sel, 0, list.size() - 1));
        return used;
    }

    public static boolean cycleSelected(ItemStack quiver, int delta) {
        int size = contents(quiver).size();
        if (size <= 1) return false;
        int cur = Math.clamp(quiver.getOrDefault(SELECTED_SLOT, 0), 0, size - 1);
        int next = Math.floorMod(cur + delta, size);
        quiver.set(SELECTED_SLOT, next);
        return true;
    }

    public static boolean isArrowItem(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ItemTags.ARROWS);
    }

    /** Inserts as many arrows as fit into up to 3 stacks (merging matching stacks first). Returns true if any inserted. */
    public static boolean tryInsert(ItemStack quiver, ItemStack source) {
        if (!isArrowItem(source)) return false;
        List<ItemStackTemplate> list = new ArrayList<>(contents(quiver).items());
        int originalCount = source.getCount();

        // 1. Merge into matching existing stacks first
        for (int i = 0; i < list.size() && !source.isEmpty(); i++) {
            ItemStack existing = list.get(i).create();
            int maxStack = existing.getMaxStackSize();
            if (existing.getCount() < maxStack && ItemStack.isSameItemSameComponents(existing, source)) {
                int add = Math.min(source.getCount(), maxStack - existing.getCount());
                existing.grow(add);
                source.shrink(add);
                list.set(i, ItemStackTemplate.fromNonEmptyStack(existing, existing.getCount()));
            }
        }

        // 2. Append new stack(s) if slots < MAX_STACKS (3)
        while (!source.isEmpty() && list.size() < MAX_STACKS) {
            int take = Math.min(source.getCount(), source.getMaxStackSize());
            ItemStack split = source.split(take);
            list.add(ItemStackTemplate.fromNonEmptyStack(split, split.getCount()));
        }

        if (source.getCount() == originalCount) {
            return false;
        }
        int sel = quiver.getOrDefault(SELECTED_SLOT, 0);
        save(quiver, list, list.isEmpty() ? 0 : Math.clamp(sel, 0, list.size() - 1));
        return true;
    }

    public static ItemStack removeSelectedStack(ItemStack quiver) {
        List<ItemStackTemplate> list = new ArrayList<>(contents(quiver).items());
        if (list.isEmpty()) return ItemStack.EMPTY;
        int sel = Math.clamp(quiver.getOrDefault(SELECTED_SLOT, 0), 0, list.size() - 1);
        ItemStack removed = list.remove(sel).create();
        save(quiver, list, list.isEmpty() ? 0 : Math.clamp(sel, 0, list.size() - 1));
        return removed;
    }

    public static void clear(ItemStack quiver) {
        quiver.remove(DataComponents.BUNDLE_CONTENTS);
        quiver.remove(SELECTED_SLOT);
    }

    private static void save(ItemStack quiver, List<ItemStackTemplate> list, int selected) {
        if (list.isEmpty()) {
            clear(quiver);
        } else {
            quiver.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.copyOf(list)));
            quiver.set(SELECTED_SLOT, Math.clamp(selected, 0, list.size() - 1));
        }
    }

    public record CyclePayload(int delta) implements CustomPacketPayload {
        public static final Type<CyclePayload> TYPE = new Type<>(VanillaIdeas.id("quiver_cycle"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CyclePayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, CyclePayload::delta, CyclePayload::new);

        @Override
        public Type<CyclePayload> type() {
            return TYPE;
        }
    }
}
