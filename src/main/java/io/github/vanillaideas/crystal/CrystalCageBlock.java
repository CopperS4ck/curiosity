package io.github.vanillaideas.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Translucent crystalline shell that encases an End Crystal on dragon pillars.
 * Blocks arrows and melee hits until mined with a pickaxe.
 */
public final class CrystalCageBlock extends TransparentBlock {
    public CrystalCageBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return true;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0F;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level instanceof ServerLevel server) {
            double cx = pos.getX() + 0.5;
            double cy = pos.getY() + 0.5;
            double cz = pos.getZ() + 0.5;
            SoundEvents.AMETHYST_CLUSTER.breakSound().ifPresent(s ->
                server.playSound(null, cx, cy, cz, s.value(), SoundSource.BLOCKS, 1.35F, 0.9F));
            server.sendParticles(ParticleTypes.END_ROD, cx, cy, cz, 14, 0.35, 0.35, 0.35, 0.08);
            server.sendParticles(ParticleTypes.WITCH, cx, cy, cz, 10, 0.35, 0.35, 0.35, 0.04);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }
}
