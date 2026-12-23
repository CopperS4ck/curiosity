package io.github.vanillaideas.moon;

import io.github.vanillaideas.VanillaIdeas;
import static io.github.vanillaideas.VanillaIdeas.registerItem;
import io.github.vanillaideas.block.LevethiteBlock;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityType;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class ScarletLights {
    public static final SimpleParticleType FLAME = flame("scarlet");
    public static final SimpleParticleType LEVETHITE_FLAME = flame("levethite");
    public static final SimpleParticleType DRAGON_FLAME = flame("dragon");

    private static SimpleParticleType flame(String name) {
        return Registry.register(BuiltInRegistries.PARTICLE_TYPE,
            VanillaIdeas.id(name + "_flame"), FabricParticleTypes.simple(false));
    }
    static Item dust;
    static Block standingTorch;

    private ScarletLights() {}

    static void register() {
        dust = registerItem("scarlet_dust", Item::new);

        standingTorch = registerTorch("scarlet", FLAME);
        registerBlockItem("scarlet_lantern", LanternBlock::new, Blocks.LANTERN);
        registerCampfire("scarlet");

        registerBlockItem("scarlet_dust_block", Block::new, Blocks.REDSTONE_BLOCK);
        registerBlockItem("levethite_block", LevethiteBlock::new, Blocks.REDSTONE_BLOCK);
        registerLights("levethite", LEVETHITE_FLAME);
        registerLights("dragon", DRAGON_FLAME);
    }

    private static void registerLights(String name, SimpleParticleType flame) {
        registerTorch(name, flame);
        registerBlockItem(name + "_lantern", LanternBlock::new, Blocks.LANTERN);
        registerCampfire(name);
    }

    private static Block registerTorch(String name, SimpleParticleType flame) {
        String torchName = name + "_torch";
        Block torch = block(torchName, p -> new TorchBlock(flame, p), Blocks.TORCH);
        Block wall = block(name + "_wall_torch", p -> new WallTorchBlock(flame, p.overrideLootTable(
            Optional.of(ResourceKey.create(Registries.LOOT_TABLE, VanillaIdeas.id("blocks/" + torchName))))),
            Blocks.WALL_TORCH);
        registerItem(torchName, p -> new StandingAndWallBlockItem(torch, wall, Direction.DOWN, p.useBlockDescriptionPrefix()));
        return torch;
    }

    private static void registerCampfire(String name) {
        Block campfire = registerBlockItem(name + "_campfire", p -> new CampfireBlock(true, 1, p), Blocks.CAMPFIRE);
        ((FabricBlockEntityType) BlockEntityTypes.CAMPFIRE).addValidBlock(campfire);
    }

    private static Block registerBlockItem(String name, Function<BlockBehaviour.Properties, Block> factory, Block template) {
        Block block = block(name, factory, template);
        registerItem(name, p -> new BlockItem(block, p.useBlockDescriptionPrefix()));
        return block;
    }

    private static Block block(String name, Function<BlockBehaviour.Properties, Block> factory, Block template) {
        var key = ResourceKey.create(Registries.BLOCK, VanillaIdeas.id(name));
        return VanillaIdeas.registerBlock(key, template, factory);
    }

}
