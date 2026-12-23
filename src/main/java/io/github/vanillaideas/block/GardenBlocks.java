package io.github.vanillaideas.block;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.worldgen.MossyRockCluster;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableFeaturePlacerBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.PumpkinBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.waypoints.Waypoint;

import java.util.function.Function;

public final class GardenBlocks {
    private static final ResourceKey<Block> FRUIT = key("pale_pumpkin");
    private static final ResourceKey<Block> STEM = key("pale_pumpkin_stem");
    private static final ResourceKey<Block> ATTACHED = key("attached_pale_pumpkin_stem");
    private static final ResourceKey<Item> SEED = ResourceKey.create(Registries.ITEM, VanillaIdeas.id("pale_pumpkin_seeds"));
    private static final TagKey<Block> FRUIT_SOIL = TagKey.create(Registries.BLOCK, VanillaIdeas.id("supports_pale_pumpkin"));

    private GardenBlocks() {}

    public static void register() {
        Registry.register(BuiltInRegistries.FEATURE_TYPE, VanillaIdeas.id("mossy_rock_cluster"), MossyRockCluster.CODEC);
        stoneFamily("pale", "cobblestone", Blocks.MOSSY_COBBLESTONE,
            Blocks.MOSSY_COBBLESTONE_STAIRS, Blocks.MOSSY_COBBLESTONE_SLAB, Blocks.MOSSY_COBBLESTONE_WALL);
        stoneFamily("pale", "stone_brick", Blocks.MOSSY_STONE_BRICKS,
            Blocks.MOSSY_STONE_BRICK_STAIRS, Blocks.MOSSY_STONE_BRICK_SLAB, Blocks.MOSSY_STONE_BRICK_WALL);
        stoneFamily("red", "cobblestone", Blocks.MOSSY_COBBLESTONE,
            Blocks.MOSSY_COBBLESTONE_STAIRS, Blocks.MOSSY_COBBLESTONE_SLAB, Blocks.MOSSY_COBBLESTONE_WALL);
        stoneFamily("red", "stone_brick", Blocks.MOSSY_STONE_BRICKS,
            Blocks.MOSSY_STONE_BRICK_STAIRS, Blocks.MOSSY_STONE_BRICK_SLAB, Blocks.MOSSY_STONE_BRICK_WALL);

        add(block(key("red_moss_block"), Blocks.MOSS_BLOCK,
            p -> new BonemealableFeaturePlacerBlock(feature("red_moss_patch_bonemeal"), p)), Blocks.MOSS_BLOCK, CreativeModeTabs.NATURAL_BLOCKS,
            new Item.Properties().compostable(ContextIntProviders.COMPOSTABLE_MEDIUM));
        add(block(key("red_moss_carpet"), Blocks.MOSS_CARPET, CarpetBlock::new), Blocks.MOSS_CARPET, CreativeModeTabs.NATURAL_BLOCKS,
            new Item.Properties().compostable(ContextIntProviders.COMPOSTABLE_LOW));
        Block carved = block(key("carved_pale_pumpkin"), Blocks.CARVED_PUMPKIN, CarvedPumpkinBlock::new);
        add(carved, Blocks.CARVED_PUMPKIN, CreativeModeTabs.NATURAL_BLOCKS, Waypoint.addHideAttribute(new Item.Properties())
            .compostable(ContextIntProviders.COMPOSTABLE_MEDIUM)
            .component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD).setSwappable(false)
                .setCameraOverlay(VanillaIdeas.id("misc/pale_pumpkin")).build()));
        add(block(FRUIT, Blocks.PUMPKIN, p -> new PalePumpkin(carved, p)), Blocks.PUMPKIN, CreativeModeTabs.NATURAL_BLOCKS,
            new Item.Properties().compostable(ContextIntProviders.COMPOSTABLE_MEDIUM));
        add(block(key("pale_jack_o_lantern"), Blocks.JACK_O_LANTERN, CarvedPumpkinBlock::new), Blocks.JACK_O_LANTERN,
            CreativeModeTabs.NATURAL_BLOCKS, new Item.Properties());
        add(block(key("night_jack_o_lantern"), Blocks.JACK_O_LANTERN, CarvedPumpkinBlock::new), Blocks.JACK_O_LANTERN,
            CreativeModeTabs.FUNCTIONAL_BLOCKS, new Item.Properties());
        add(block(key("soul_pale_jack_o_lantern"), Blocks.JACK_O_LANTERN,
            p -> new CarvedPumpkinBlock(p.lightLevel(state -> 10))), Blocks.JACK_O_LANTERN,
            CreativeModeTabs.NATURAL_BLOCKS, new Item.Properties());
        Block stem = block(STEM, Blocks.PUMPKIN_STEM,
            p -> new StemBlock(FRUIT, ATTACHED, SEED, BlockTags.SUPPORTS_PUMPKIN_STEM, FRUIT_SOIL, p));
        block(ATTACHED, Blocks.ATTACHED_PUMPKIN_STEM,
            p -> new AttachedStemBlock(STEM, FRUIT, SEED, BlockTags.SUPPORTS_PUMPKIN_STEM, p));
        Item seeds = Registry.register(BuiltInRegistries.ITEM, SEED,
            new BlockItem(stem, new Item.Properties().setId(SEED).useItemDescriptionPrefix()
                .compostable(ContextIntProviders.COMPOSTABLE_LOW)));

        place("pale_garden", "pale_mossy_rocks", GenerationStep.Decoration.LOCAL_MODIFICATIONS);
        place("dappled_forest", "red_mossy_rocks", GenerationStep.Decoration.LOCAL_MODIFICATIONS);
        place("dappled_forest", "red_moss_patch", GenerationStep.Decoration.VEGETAL_DECORATION);
        place("pale_garden", "pale_pumpkin_patch", GenerationStep.Decoration.VEGETAL_DECORATION);
    }

    private static void stoneFamily(String color, String material, Block base, Block stairs, Block slab, Block wall) {
        String prefix = color + "_mossy_" + material;
        Block stone = stone(prefix + (material.equals("stone_brick") ? "s" : ""), base, Block::new);
        stone(prefix + "_stairs", stairs, p -> new StairBlock(stone.defaultBlockState(), p));
        stone(prefix + "_slab", slab, SlabBlock::new);
        stone(prefix + "_wall", wall, WallBlock::new);
    }

    private static Block stone(String name, Block base, Function<Properties, Block> factory) {
        Block result = block(key(name), base, factory);
        add(result, base, CreativeModeTabs.BUILDING_BLOCKS, new Item.Properties());
        return result;
    }

    private static void add(Block block, Block after, ResourceKey<CreativeModeTab> tab, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, BuiltInRegistries.BLOCK.getKey(block));
        Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, properties.setId(key).useBlockDescriptionPrefix()));
    }

    private static Block block(ResourceKey<Block> key, Block template, Function<Properties, Block> factory) {
        return VanillaIdeas.registerBlock(key, template, factory);
    }

    private static ResourceKey<Block> key(String name) {
        return ResourceKey.create(Registries.BLOCK, VanillaIdeas.id(name));
    }

    private static ResourceKey<Feature> feature(String name) {
        return ResourceKey.create(Registries.FEATURE, VanillaIdeas.id(name));
    }

    private static void place(String biome, String name, GenerationStep.Decoration step) {
        BiomeModifications.addFeature(BiomeSelectors.tag(TagKey.create(Registries.BIOME, VanillaIdeas.id(biome))), step,
            ResourceKey.create(Registries.PLACED_FEATURE, VanillaIdeas.id(name)));
    }

    private static final class PalePumpkin extends PumpkinBlock {
        private final Block carved;

        PalePumpkin(Block carved, Properties properties) {
            super(properties);
            this.carved = carved;
        }

        @Override
        protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                Player player, InteractionHand hand, BlockHitResult hit) {
            if (!stack.is(Items.SHEARS)) {
                return super.useItemOn(stack, state, level, pos, player, hand, hit);
            }
            if (level instanceof ServerLevel server) {
                Direction face = hit.getDirection();
                Direction direction = face.getAxis() == Direction.Axis.Y ? player.getDirection().getOpposite() : face;
                var drop = new ItemEntity(level, pos.getX() + 0.5 + direction.getStepX() * 0.65, pos.getY() + 0.1,
                    pos.getZ() + 0.5 + direction.getStepZ() * 0.65, new ItemStack(BuiltInRegistries.ITEM.getValueOrThrow(SEED), 4));
                drop.setDeltaMovement(direction.getStepX() * 0.05, 0.05, direction.getStepZ() * 0.05);
                server.addFreshEntity(drop);
                level.playSound(null, pos, SoundEvents.PUMPKIN_CARVE, SoundSource.BLOCKS, 1, 1);
                level.setBlock(pos, carved.defaultBlockState().setValue(CarvedPumpkinBlock.FACING, direction), 11);
                stack.hurtAndBreak(1, player, hand.asEquipmentSlot());
                level.gameEvent(player, GameEvent.SHEAR, pos);
                player.awardStat(Stats.ITEM_USED.get(Items.SHEARS));
            }
            return InteractionResult.SUCCESS;
        }
    }
}
