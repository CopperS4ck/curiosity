package io.github.vanillaideas.raider;

import io.github.vanillaideas.VanillaIdeas;
import static io.github.vanillaideas.VanillaIdeas.registerItem;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.InstantaneousMobEffect;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.EmptyLootItem;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.EnchantRandomlyFunction;

import java.util.Set;

public final class RaiderContent {
    private static final ResourceKey<Block> ORE_KEY = ResourceKey.create(Registries.BLOCK, VanillaIdeas.id("ruby_ore"));
    public static final Block RUBY_ORE = VanillaIdeas.registerBlock(ORE_KEY, Blocks.NETHER_GOLD_ORE, Block::new);
    public static final Block RUBY_STONE_ORE = rubyOre("ruby_stone_ore", Blocks.DIAMOND_ORE);
    public static final Block RUBY_DEEPSLATE_ORE = rubyOre("ruby_deepslate_ore", Blocks.DEEPSLATE_DIAMOND_ORE);
    public static final Item RUBY_SHARD = registerItem("ruby_shard", Item::new);
    public static final ResourceKey<net.minecraft.world.item.equipment.trim.TrimMaterial> RUBY_TRIM =
        ResourceKey.create(Registries.TRIM_MATERIAL, VanillaIdeas.id("ruby"));
    public static final Item RUBY = registerItem("ruby", p -> new Item(p.rarity(Rarity.UNCOMMON).trimMaterial(RUBY_TRIM)));
    public static final Item RAIDERS_HORN = registerItem("raiders_horn",
        p -> new RaiderAbilityItem(p.durability(3).rarity(Rarity.UNCOMMON), RaiderAbilityItem.Kind.HORN));
    private static final ResourceKey<Block> RUBY_BLOCK_KEY = ResourceKey.create(Registries.BLOCK, VanillaIdeas.id("ruby_block"));
    public static final Block RUBY_BLOCK = VanillaIdeas.registerBlock(RUBY_BLOCK_KEY, Blocks.DIAMOND_BLOCK,
        properties -> new Block(properties.mapColor(net.minecraft.world.level.material.MapColor.COLOR_RED)));
    public static final Item SOUL_AMULET = registerItem("soul_amulet",
        p -> new RaiderAbilityItem(p.stacksTo(1).rarity(Rarity.RARE), RaiderAbilityItem.Kind.AMULET));
    public static final Item EXPERIENCE_POUCH = registerItem("experience_pouch",
        p -> new RaiderAbilityItem(p.rarity(Rarity.UNCOMMON), RaiderAbilityItem.Kind.POUCH));
    private static final Set<String> CHESTS = Set.of(
        "ancient_city", "ancient_city_ice_box", "end_city_treasure", "bastion_bridge",
        "bastion_hoglin_stable", "bastion_other", "bastion_treasure", "nether_bridge",
        "trial_chambers/reward", "trial_chambers/reward_ominous");
    static final Holder<Potion> HASTE = potion("haste",
        new MobEffectInstance(MobEffects.HASTE, 3600));
    static final Holder<Potion> CLEANSING = potion("cleansing", new MobEffectInstance(
        Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, VanillaIdeas.id("cleansing"),
            new InstantaneousCleansing()), 1));

    public static final Holder<MobEffect> RAGE_EFFECT = Registry.registerForHolder(
        BuiltInRegistries.MOB_EFFECT, VanillaIdeas.id("rage"), new RageEffect()
            .addAttributeModifier(Attributes.ATTACK_DAMAGE, VanillaIdeas.id("rage_attack_damage"), 0.25,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)
            .addAttributeModifier(Attributes.ATTACK_SPEED, VanillaIdeas.id("rage_attack_speed"), 0.15,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)
            .addAttributeModifier(Attributes.MOVEMENT_SPEED, VanillaIdeas.id("rage_movement_speed"), 0.25,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    public static final Holder<Potion> RAGE = potion("rage", new MobEffectInstance(RAGE_EFFECT, 1200));

    private RaiderContent() {}

    private static Block rubyOre(String name, Block base) {
        var key = ResourceKey.create(Registries.BLOCK, VanillaIdeas.id(name));
        return VanillaIdeas.registerBlock(key, base, Block::new);
    }

    public static void register() {
        registerItem("ruby_ore", p -> new BlockItem(RUBY_ORE, p.useBlockDescriptionPrefix()));
        registerItem("ruby_stone_ore", p -> new BlockItem(RUBY_STONE_ORE, p.useBlockDescriptionPrefix()));
        registerItem("ruby_deepslate_ore", p -> new BlockItem(RUBY_DEEPSLATE_ORE, p.useBlockDescriptionPrefix()));
        registerItem("ruby_block", p -> new BlockItem(RUBY_BLOCK, p.useBlockDescriptionPrefix()));
        potion("long_haste", "haste", new MobEffectInstance(MobEffects.HASTE, 9600));
        potion("strong_haste", "haste", new MobEffectInstance(MobEffects.HASTE, 1800, 1));
        for (String size : new String[]{"large", "small"}) {
            BiomeModifications.addFeature(BiomeSelectors.foundInTheNether(), GenerationStep.Decoration.UNDERGROUND_DECORATION,
                ResourceKey.create(Registries.PLACED_FEATURE, VanillaIdeas.id("ore_ruby_" + size)));
        }
        for (String depth : new String[]{"upper", "lower"}) {
            BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.UNDERGROUND_ORES,
                ResourceKey.create(Registries.PLACED_FEATURE, VanillaIdeas.id("ore_ruby_overworld_" + depth)));
        }
        LootTableEvents.MODIFY.register((key, table, source, registries) -> {
            if (BuiltInLootTables.PIGLIN_BARTERING.equals(key)) {
                registries.lookupOrThrow(Registries.ENCHANTMENT).get(RaiderEnchantments.COUNTERATTACK)
                    .ifPresent(enchantment -> {
                        boolean[] firstPool = {true};
                        table.modifyPools(pool -> {
                            if (firstPool[0]) {
                                firstPool[0] = false;
                                pool.add(LootItem.lootTableItem(Items.BOOK).setWeight(5)
                                    .apply(EnchantRandomlyFunction.randomEnchantment().withEnchantment(enchantment)));
                            }
                        });
                    });
                return;
            }
            var id = key.identifier();
            if (!id.getNamespace().equals("minecraft") || !id.getPath().startsWith("chests/")) {
                return;
            }
            String chest = id.getPath().substring("chests/".length());
            boolean mansion = chest.equals("woodland_mansion");
            if (mansion || CHESTS.contains(chest)) {
                int ruby = mansion ? 16 : 10;
                int shard = mansion ? 50 : 30;
                table.withPool(LootPool.lootPool().add(LootItem.lootTableItem(RUBY).setWeight(ruby))
                    .add(LootItem.lootTableItem(RUBY_SHARD).setWeight(shard))
                    .add(EmptyLootItem.emptyItem().setWeight(1000 - ruby - shard)));
            }
        });
        RaiderEnchantments.register();
        RaiderTrades.register();
        RaiderSummons.register();
    }

    static ItemStack potionStack(Holder<Potion> potion) {
        ItemStack stack = new ItemStack(Items.POTION, 3);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(potion));
        return stack;
    }


    private static Holder<Potion> potion(String id, MobEffectInstance effect) {
        return potion(id, id, effect);
    }

    private static Holder<Potion> potion(String id, String name, MobEffectInstance effect) {
        return Registry.registerForHolder(BuiltInRegistries.POTION, VanillaIdeas.id(id), new Potion(name, effect));
    }

    private static final class RageEffect extends MobEffect {
        RageEffect() {
            super(MobEffectCategory.BENEFICIAL, 0xb33735);
        }
    }

    private static final class InstantaneousCleansing extends InstantaneousMobEffect {
        InstantaneousCleansing() {
            super(MobEffectCategory.BENEFICIAL, 0xaef1d8);
        }

        @Override
        public boolean applyEffectTick(ServerLevel level, LivingEntity target, int amplifier) {
            target.getActiveEffects().stream()
                .filter(effect -> effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL)
                .map(MobEffectInstance::getEffect).toList().forEach(target::removeEffect);
            return false;
        }

        @Override
        public void applyInstantaneousEffect(ServerLevel level, Entity source, Entity attacker, LivingEntity target,
                                             int amplifier, double intensity) {
            applyEffectTick(level, target, amplifier);
        }
    }
}
