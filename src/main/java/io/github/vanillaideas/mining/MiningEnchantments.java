package io.github.vanillaideas.mining;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import io.github.vanillaideas.VanillaIdeas;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class MiningEnchantments {
    public static final ResourceKey<Enchantment> VEIN_MINER = key("vein_miner");
    public static final ResourceKey<Enchantment> CRUCIBLE = key("crucible");
    public static final ResourceKey<Enchantment> LUMBERJACK = key("lumberjack");
    public static final ResourceKey<Enchantment> EXCAVATOR = key("excavator");
    private static final TagKey<Block> DIGGABLE = TagKey.create(Registries.BLOCK, net.minecraft.resources.Identifier.withDefaultNamespace("mineable/shovel"));
    private static final TagKey<Block> ORES = TagKey.create(Registries.BLOCK, VanillaIdeas.id("ores"));
    private static final ThreadLocal<Harvest> ACTIVE = new ThreadLocal<>();

    private MiningEnchantments() {}

    private static ResourceKey<Enchantment> key(String id) {
        return ResourceKey.create(Registries.ENCHANTMENT, VanillaIdeas.id(id));
    }

    private static boolean has(ItemStack stack, ResourceKey<Enchantment> key) {
        for (var holder : stack.getEnchantments().keySet()) {
            if (holder.is(key)) {
                return true;
            }
        }
        return false;
    }

    public static boolean breakBlock(ServerPlayer player, ServerLevel level, BlockPos origin, Breaker breaker) {
        return breakBlock(player, level, origin, null, breaker);
    }

    public static boolean breakBlock(ServerPlayer player, ServerLevel level, BlockPos origin,
                                     net.minecraft.core.Direction face, Breaker breaker) {
        if (ACTIVE.get() != null) {
            return breaker.breakAt(origin);
        }
        BlockState initial = level.getBlockState(origin);
        ItemStack tool = player.getMainHandItem();
        if (!player.preventsBlockDrops() && tool.isEnchanted() && player.hasCorrectToolForDrops(initial)) {
            boolean pickaxeOre = tool.is(ItemTags.PICKAXES) && initial.is(ORES);
            boolean vein = IdeasConfig.enabled(Feature.VEIN_MINER) && pickaxeOre && !player.isShiftKeyDown() && has(tool, VEIN_MINER);
            boolean tree = IdeasConfig.enabled(Feature.LUMBERJACK) && !player.isShiftKeyDown() && tool.is(ItemTags.AXES) && TreeHarvest.isLog(initial)
                && has(tool, LUMBERJACK);
            boolean smelt = IdeasConfig.enabled(Feature.CRUCIBLE) && tool.is(ItemTags.MINING_ENCHANTABLE) && has(tool, CRUCIBLE) && !has(tool, Enchantments.SILK_TOUCH);
            if (IdeasConfig.enabled(Feature.EXCAVATOR) && face != null && !player.isShiftKeyDown() && tool.is(ItemTags.SHOVELS)
                && initial.is(DIGGABLE) && has(tool, EXCAVATOR)) {
                return excavate(player, level, origin, initial, tool, face.getAxis(), breaker, smelt);
            }
            if (vein || tree || smelt) {
                return harvest(player, level, origin, initial, tool, breaker, vein, tree, smelt);
            }
        }
        boolean changed = breaker.breakAt(origin);
        if (changed && TreeHarvest.isLog(initial) && !level.getBlockState(origin).is(initial.getBlock())) {
            TreeHarvest.unmark(level, origin);
        }
        return changed;
    }

    private static boolean excavate(ServerPlayer player, ServerLevel level, BlockPos origin, BlockState initial,
                                    ItemStack tool, net.minecraft.core.Direction.Axis axis, Breaker breaker, boolean smelt) {
        var operation = new Harvest(player, smelt, origin);
        ACTIVE.set(operation);
        try {
            boolean broken = breaker.breakAt(origin);
            if (!broken || level.getBlockState(origin).is(initial.getBlock())) {
                return broken;
            }
            for (BlockPos pos : BlockPos.betweenClosed(
                    origin.offset(axis == net.minecraft.core.Direction.Axis.X ? 0 : -1,
                        axis == net.minecraft.core.Direction.Axis.Y ? 0 : -1,
                        axis == net.minecraft.core.Direction.Axis.Z ? 0 : -1),
                    origin.offset(axis == net.minecraft.core.Direction.Axis.X ? 0 : 1,
                        axis == net.minecraft.core.Direction.Axis.Y ? 0 : 1,
                        axis == net.minecraft.core.Direction.Axis.Z ? 0 : 1))) {
                if (!player.isAlive() || player.hasDisconnected() || player.level() != level
                    || player.getMainHandItem() != tool || tool.isEmpty()) {
                    break;
                }
                if (pos.equals(origin)) {
                    continue;
                }
                var target = loadedState(level, pos);
                if (target != null && target.is(DIGGABLE) && level.getWorldBorder().isWithinBounds(pos)
                    && level.mayInteract(player, pos) && player.hasCorrectToolForDrops(target)) {
                    operation.pos = pos.immutable();
                    breaker.breakAt(operation.pos);
                }
            }
            showSmelting(level, origin, operation);
            return true;
        } finally {
            ACTIVE.remove();
        }
    }

    private static boolean harvest(ServerPlayer player, ServerLevel level, BlockPos origin, BlockState state,
                                   ItemStack tool, Breaker breaker, boolean vein, boolean tree, boolean smelt) {
        var operation = new Harvest(player, smelt, origin);
        ACTIVE.set(operation);
        try {
            boolean broken = breaker.breakAt(origin);
            if (!broken || level.getBlockState(origin).is(state.getBlock())) {
                return broken;
            }
            var oreGroup = vein ? oreGroup(state) : List.<TagKey<Block>>of();
            List<BlockPos> extra = List.of();
            TreeHarvest.Survey survey = null;
            if (!tool.isEmpty()) {
                if (tree) {
                    survey = new TreeHarvest.Survey(level);
                    var logs = TreeHarvest.find(survey, origin, state);
                    if (!logs.isEmpty()) {
                        extra = logs.subList(1, logs.size());
                    }
                } else if (vein) {
                    extra = vein(level, origin, state, tool, oreGroup);
                }
            }
            if (TreeHarvest.isLog(state)) {
                TreeHarvest.unmark(level, origin);
            }
            for (BlockPos pos : extra) {
                if (!player.isAlive() || player.hasDisconnected() || player.level() != level
                    || player.getMainHandItem() != tool || tool.isEmpty()) {
                    break;
                }
                var chunk = survey != null ? survey.chunk(pos) : level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                var target = chunk == null ? null : chunk.getBlockState(pos);
                if (target != null && (tree ? TreeHarvest.sameLog(state, target) && !TreeHarvest.placed(chunk, pos) : sameOre(state, target, oreGroup))
                    && level.getWorldBorder().isWithinBounds(pos) && level.mayInteract(player, pos)
                    && player.hasCorrectToolForDrops(target)) {
                    operation.pos = pos;
                    breaker.breakAt(pos);
                }
            }
            if (survey != null && !extra.isEmpty() && allLogsCleared(survey, extra, state)) {
                var canopy = TreeCanopy.find(survey, origin, extra);
                operation.clearingLeaves = true;
                for (BlockPos leaf : canopy) {
                    if (!player.isAlive() || player.hasDisconnected() || player.level() != level) {
                        break;
                    }
                    if (TreeCanopy.naturalLeaf(survey.state(leaf)) && level.getWorldBorder().isWithinBounds(leaf)
                        && level.mayInteract(player, leaf)) {
                        operation.pos = leaf;
                        breaker.breakAt(leaf);
                    }
                }
            }
            showSmelting(level, origin, operation);
            return true;
        } finally {
            ACTIVE.remove();
        }
    }

    private static boolean allLogsCleared(TreeHarvest.Survey survey, List<BlockPos> logs, BlockState original) {
        for (BlockPos pos : logs) {
            BlockState current = survey.state(pos);
            if (current == null || TreeHarvest.sameLog(original, current)) {
                return false;
            }
        }
        return true;
    }

    private static void showSmelting(ServerLevel level, BlockPos origin, Harvest operation) {
        if (operation.didSmelt) {
            level.sendParticles(ParticleTypes.SMOKE, origin.getX() + .5, origin.getY() + .55,
                origin.getZ() + .5, 4, .18, .12, .18, .02);
        }
    }

    public static boolean clearingLeaves(BlockState state, BlockPos pos, net.minecraft.world.entity.player.Player player) {
        Harvest operation = ACTIVE.get();
        return operation != null && operation.clearingLeaves && operation.player == player
            && operation.pos.equals(pos) && TreeCanopy.naturalLeaf(state);
    }

    private static List<BlockPos> vein(ServerLevel level, BlockPos origin, BlockState ore, ItemStack tool, List<TagKey<Block>> oreGroup) {
        var queue = new ArrayList<BlockPos>();
        var visited = new LongOpenHashSet();
        var cursor = new BlockPos.MutableBlockPos();
        queue.add(origin);
        visited.add(origin.asLong());
        for (int head = 0; head < queue.size() && queue.size() < 64; head++) {
            BlockPos pos = queue.get(head);
            int px = pos.getX();
            int py = pos.getY();
            int pz = pos.getZ();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        if (queue.size() == 64) {
                            return queue.subList(1, queue.size());
                        }
                        int nx = px + dx;
                        int ny = py + dy;
                        int nz = pz + dz;
                        if (visited.add(BlockPos.asLong(nx, ny, nz))) {
                            cursor.set(nx, ny, nz);
                            BlockState candidate = loadedState(level, cursor);
                            if (candidate != null && candidate.is(ORES) && sameOre(ore, candidate, oreGroup)
                                && tool.isCorrectToolForDrops(candidate)) {
                                queue.add(cursor.immutable());
                            }
                        }
                    }
                }
            }
        }
        return queue.subList(1, queue.size());
    }

    static BlockState loadedState(ServerLevel level, BlockPos pos) {
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockState(pos);
    }

    private static List<TagKey<Block>> oreGroup(BlockState first) {
        return first.getBlock().builtInRegistryHolder().tags().filter(tag -> {
            var id = tag.location();
            return id.getNamespace().equals("minecraft") && id.getPath().endsWith("_ores")
                || id.getNamespace().equals("c") && id.getPath().startsWith("ores/")
                || id.getNamespace().equals(VanillaIdeas.ID) && id.getPath().startsWith("ore_groups/");
        }).toList();
    }

    private static boolean sameOre(BlockState first, BlockState other, List<TagKey<Block>> group) {
        if (other.is(first.getBlock())) {
            return true;
        }
        for (TagKey<Block> tag : group) {
            if (other.is(tag)) {
                return true;
            }
        }
        return false;
    }

    public static List<ItemStack> smeltDrops(List<ItemStack> drops, ServerLevel level, BlockPos pos, net.minecraft.world.entity.Entity breaker) {
        Harvest operation = ACTIVE.get();
        if (operation == null || !operation.smelt || operation.player != breaker || !operation.pos.equals(pos) || drops.isEmpty()) {
            return drops;
        }
        var output = new ArrayList<ItemStack>();
        for (ItemStack drop : drops) {
            var unit = drop.copyWithCount(1);
            var result = operation.smeltResults.computeIfAbsent(
                new DropKey(unit.getItem(), unit.getComponents()), key -> {
                    var input = new SingleRecipeInput(unit);
                    return level.getServer().getRecipeManager().getRecipeFor(RecipeType.SMELTING, input, level)
                        .map(holder -> holder.value().assemble(input)).orElse(ItemStack.EMPTY);
                });
            if (result.isEmpty() || ItemStack.isSameItemSameComponents(drop, result)) {
                output.add(drop);
                continue;
            }
            operation.didSmelt = true;
            long remaining = (long) result.getCount() * drop.getCount();
            while (remaining > 0) {
                int count = (int) Math.min(remaining, result.getMaxStackSize());
                output.add(result.copyWithCount(count));
                remaining -= count;
            }
        }
        // The original block remains responsible for experience, including Silk Touch rules.
        return output;
    }

    @FunctionalInterface
    public interface Breaker {
        boolean breakAt(BlockPos pos);
    }

    private record DropKey(net.minecraft.world.item.Item item, net.minecraft.core.component.DataComponentMap components) {}

    private static final class Harvest {
        final boolean smelt;
        final ServerPlayer player;
        BlockPos pos;
        final Map<DropKey, ItemStack> smeltResults = new HashMap<>();
        boolean didSmelt;
        boolean clearingLeaves;

        Harvest(ServerPlayer player, boolean smelt, BlockPos pos) {
            this.player = player;
            this.pos = pos;
            this.smelt = smelt;
        }
    }
}
