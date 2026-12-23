package io.github.vanillaideas.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.feature.Feature;

public record MossyRockCluster(BlockState state, BlockPredicate ground, BlockState moss) implements Feature {
    public static final MapCodec<MossyRockCluster> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        BlockState.CODEC.fieldOf("state").forGetter(MossyRockCluster::state),
        BlockPredicate.CODEC.fieldOf("ground").forGetter(MossyRockCluster::ground),
        BlockState.CODEC.optionalFieldOf("moss", Blocks.AIR.defaultBlockState()).forGetter(MossyRockCluster::moss)
    ).apply(instance, MossyRockCluster::new));

    @Override
    public MapCodec<MossyRockCluster> codec() {
        return CODEC;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        if (!ground.test(level, origin.below()) || !level.isEmptyBlock(origin)) {
            return false;
        }
        gather(level, random, origin, 2);
        for (int lobe = 0; lobe < 2; lobe++) {
            gather(level, random, origin.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2), 1);
        }
        if (!moss.isAir()) decorate(level, random, origin);
        return true;
    }

    private void decorate(WorldGenLevel level, RandomSource random, BlockPos origin) {
        for (BlockPos rock : BlockPos.betweenClosed(origin.offset(-3, -1, -3), origin.offset(3, 1, 3))) {
            if (!level.getBlockState(rock).is(state.getBlock()) || random.nextInt(5) >= 3) continue;
            BlockPos above = rock.above();
            if (level.isEmptyBlock(above) && moss.canSurvive(level, above)) {
                level.setBlock(above, moss, 2);
            }
        }
    }

    private void gather(WorldGenLevel level, RandomSource random, BlockPos center, int radius) {
        for (BlockPos base : BlockPos.betweenClosed(center.offset(-radius, 0, -radius), center.offset(radius, 0, radius))) {
            double distance = base.distSqr(center);
            if (distance > radius * radius + 1 || (distance > 1 && random.nextInt(5) == 0)) continue;
            BlockPos floor = base.below();
            if (!ground.test(level, floor)) {
                if (!level.isEmptyBlock(floor) || !ground.test(level, floor.below())) continue;
                base = floor;
            }
            if (level.isEmptyBlock(base)) {
                level.setBlock(base, state, 2);
            }
            if (radius == 2 && distance <= 2 && level.getBlockState(base).is(state.getBlock())
                && level.isEmptyBlock(base.above()) && random.nextInt(4) != 0) {
                level.setBlock(base.above(), state, 2);
            }
        }
    }
}
