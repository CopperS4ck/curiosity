package io.github.vanillaideas;

import io.github.vanillaideas.mining.MiningEnchantments;
import io.github.vanillaideas.mining.Stickiness;
import io.github.vanillaideas.raider.RaiderEnchantments;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;

final class VanillaIdeasTab {
    private VanillaIdeasTab() {}

    // The item registry is static. Resolve it only on first tab population, after registration.
    private static class DisplayOrder {
        static final List<Item> ITEMS = collect();

        private static List<Item> collect() {
            var remaining = new TreeMap<String, Item>();
            BuiltInRegistries.ITEM.entrySet().forEach(entry -> {
                var id = entry.getKey().identifier();
                if (id.getNamespace().equals(VanillaIdeas.ID)) remaining.put(id.getPath(), entry.getValue());
            });
            var ordered = new ArrayList<Item>(remaining.size());
            for (String path : List.of(
                    "venom_fang", "golden_bracer", "netherite_gauntlet", "tool_belt", "quiver",
                    "torch_arrow", "pouch_arrow", "prismarine_arrow", "slime_arrow", "gale_arrow", "explosive_arrow",

                    "blood_zombie_spawn_egg", "blood_drowned_spawn_egg", "crimsonfish_spawn_egg",
                    "crimsonfish", "crimsonfish_bucket", "scarlet_dust", "scarlet_dust_block",
                    "scarlet_lead", "scarlet_torch", "scarlet_lantern", "scarlet_campfire",

                    "endersent_spawn_egg", "endersent_eye", "dragon_torch", "dragon_lantern", "dragon_campfire",
                    "levethite", "levethite_block", "levethite_torch", "levethite_lantern", "levethite_campfire",
                    "stone_mimic_spawn_egg", "mimic_hide", "raiders_horn", "soul_amulet", "experience_pouch",
                    "ruby_ore", "ruby_stone_ore", "ruby_deepslate_ore", "ruby_shard", "ruby", "ruby_block",

                    "pale_pumpkin_seeds", "pale_pumpkin", "carved_pale_pumpkin", "pale_jack_o_lantern",
                    "soul_pale_jack_o_lantern", "night_jack_o_lantern",
                    "pale_mossy_cobblestone", "pale_mossy_cobblestone_stairs", "pale_mossy_cobblestone_slab",
                    "pale_mossy_cobblestone_wall", "pale_mossy_stone_bricks", "pale_mossy_stone_brick_stairs",
                    "pale_mossy_stone_brick_slab", "pale_mossy_stone_brick_wall",
                    "red_moss_block", "red_moss_carpet",
                    "red_mossy_cobblestone", "red_mossy_cobblestone_stairs", "red_mossy_cobblestone_slab",
                    "red_mossy_cobblestone_wall", "red_mossy_stone_bricks", "red_mossy_stone_brick_stairs",
                    "red_mossy_stone_brick_slab", "red_mossy_stone_brick_wall")) {
                Item item = remaining.remove(path);
                if (item != null) ordered.add(item);
            }
            ordered.addAll(remaining.values());
            return List.copyOf(ordered);
        }
    }

    static void register() {
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, VanillaIdeas.id("items"), FabricCreativeModeTab.builder()
            .title(Component.translatable("itemGroup.vanilla_ideas.items"))
            .icon(() -> new ItemStack(BuiltInRegistries.ITEM.getValue(ResourceKey.create(Registries.ITEM, VanillaIdeas.id("levethite_block")))))
            .displayItems((parameters, output) -> {
                DisplayOrder.ITEMS.forEach(output::accept);
                var potions = parameters.holders().lookupOrThrow(Registries.POTION);
                potions.listElements().filter(holder -> holder.key().identifier().getNamespace().equals(VanillaIdeas.ID))
                    .forEach(holder -> {
                        output.accept(PotionContents.createItemStack(Items.POTION, holder));
                        output.accept(PotionContents.createItemStack(Items.SPLASH_POTION, holder));
                        output.accept(PotionContents.createItemStack(Items.LINGERING_POTION, holder));
                    });
                var enchantments = parameters.holders().lookupOrThrow(Registries.ENCHANTMENT);
                for (var key : List.of(RaiderEnchantments.COUNTERATTACK,
                    RaiderEnchantments.LAST_STAND, RaiderEnchantments.AGILITY, RaiderEnchantments.WISDOM,
                    RaiderEnchantments.REACH, MiningEnchantments.VEIN_MINER, MiningEnchantments.EXCAVATOR,
                    MiningEnchantments.LUMBERJACK, MiningEnchantments.CRUCIBLE, Stickiness.KEY)) {
                    enchantments.get(key).ifPresent(holder -> {
                        for (int level = 1; level <= holder.value().getMaxLevel(); level++) {
                            output.accept(EnchantmentHelper.createBook(new EnchantmentInstance(holder, level)));
                        }
                    });
                }
            })
            .build());
    }
}
