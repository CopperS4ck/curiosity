package io.github.vanillaideas.gauntlet;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.BlockTransformer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.BlockTransformers;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

/**
 * Netherite Gauntlet: combines vanilla netherite sword, pickaxe, axe, shovel, and hoe
 * using native 26.3 DataComponents and BlockTransformers.
 */
public final class NetheriteGauntletItem extends Item {
    /**
     * Netherite sword attack damage (3.0F + 4.0F material bonus = 7.0F modifier, 8.0 total)
     * with slightly faster attack speed (-2.0F vs sword's -2.4F).
     */
    private static final float ATTACK_DAMAGE = 3.0F;
    private static final float ATTACK_SPEED = -2.0F;

    public NetheriteGauntletItem(Properties properties) {
        super(applyGauntletProperties(properties));
    }

    private static Properties applyGauntletProperties(Properties properties) {
        ToolMaterial material = ToolMaterial.NETHERITE;
        return properties
            .sword(material, ATTACK_DAMAGE, ATTACK_SPEED)
            .fireResistant()
            .delayedComponent(DataComponents.TOOL, registries -> createGauntletTool(registries, material));
    }

    private static Tool createGauntletTool(HolderLookup.Provider registries, ToolMaterial material) {
        HolderGetter<Block> blocks = registries.lookupOrThrow(Registries.BLOCK);
        float speed = material.speed();
        return new Tool(
            List.of(
                Tool.Rule.deniesDrops(blocks.getOrThrow(material.incorrectBlocksForDrops())),
                Tool.Rule.minesAndDrops(blocks.getOrThrow(BlockTags.MINEABLE_WITH_PICKAXE), speed),
                Tool.Rule.minesAndDrops(blocks.getOrThrow(BlockTags.MINEABLE_WITH_AXE), speed),
                Tool.Rule.minesAndDrops(blocks.getOrThrow(BlockTags.MINEABLE_WITH_SHOVEL), speed),
                Tool.Rule.minesAndDrops(blocks.getOrThrow(BlockTags.MINEABLE_WITH_HOE), speed),
                Tool.Rule.minesAndDrops(HolderSet.direct(Blocks.COBWEB.builtInRegistryHolder()), 15.0F),
                Tool.Rule.overrideSpeed(blocks.getOrThrow(BlockTags.SWORD_INSTANTLY_MINES), Float.MAX_VALUE),
                Tool.Rule.overrideSpeed(blocks.getOrThrow(BlockTags.SWORD_EFFICIENT), 1.5F)
            ),
            1.0F,
            1,
            true
        );
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null ? !IdeasConfig.enabled(Feature.GAUNTLET_ACTIONS)
            : !IdeasConfig.forPlayer(player, Feature.GAUNTLET_ACTIONS)) return InteractionResult.PASS;
        var transformers = context.getLevel().registryAccess().lookupOrThrow(Registries.BLOCK_TRANSFORMER);
        boolean sneaking = player != null && player.isSecondaryUseActive();

        // Shift + RMB prioritizes hoe (tilling soil into farmland) before axe/shovel;
        // regular RMB prioritizes shovel (paths, campfires) and axe (stripping, scraping wax/oxidation).
        ResourceKey<BlockTransformer> first = sneaking ? BlockTransformers.HOE : BlockTransformers.SHOVEL;
        ResourceKey<BlockTransformer> second = BlockTransformers.AXE;
        ResourceKey<BlockTransformer> third = sneaking ? BlockTransformers.SHOVEL : BlockTransformers.HOE;

        InteractionResult result = tryTransform(transformers, first, context);
        if (result.consumesAction()) {
            return result;
        }
        result = tryTransform(transformers, second, context);
        if (result.consumesAction()) {
            return result;
        }
        return tryTransform(transformers, third, context);
    }

    private static InteractionResult tryTransform(
        net.minecraft.core.HolderLookup<BlockTransformer> registry,
        ResourceKey<BlockTransformer> key,
        UseOnContext context
    ) {
        Holder<BlockTransformer> holder = registry.get(key).orElse(null);
        if (holder == null) {
            return InteractionResult.PASS;
        }
        return holder.value().transformBlock(context);
    }
}
