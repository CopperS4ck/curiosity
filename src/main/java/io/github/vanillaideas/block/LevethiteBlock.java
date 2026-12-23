package io.github.vanillaideas.block;

import io.github.vanillaideas.config.IdeasConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public final class LevethiteBlock extends Block {
    public LevethiteBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (level instanceof ServerLevel server && entity instanceof LivingEntity living
            && IdeasConfig.enabled(IdeasConfig.Feature.LEVETHITE_BLOCK_EFFECT)
            && ((Contact) living).vanillaIdeas$beginLevethiteContact(pos.asLong())
            && !living.hasEffect(MobEffects.LEVITATION)) {
            int signal = server.getBestNeighborSignal(pos);
            int seconds = 2 + (8 * signal + 7) / 15;
            living.addEffect(new MobEffectInstance(MobEffects.LEVITATION, seconds * 20, 1));
        }
        super.stepOn(level, pos, state, entity);
    }

    public interface Contact {
        boolean vanillaIdeas$beginLevethiteContact(long position);
    }
}
