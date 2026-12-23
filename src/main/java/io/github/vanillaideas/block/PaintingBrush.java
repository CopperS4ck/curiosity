package io.github.vanillaideas.block;

import io.github.vanillaideas.config.IdeasConfig.Feature;
import io.github.vanillaideas.config.IdeasConfig;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

public final class PaintingBrush {
    private static final DustParticleOptions LIGHT_DUST = new DustParticleOptions(0xEDEBE9, 0.6F);
    private static final DustParticleOptions GRAY_DUST = new DustParticleOptions(0xA7A5A8, 0.55F);

    private PaintingBrush() {}

    public static void register() {
        UseEntityCallback.EVENT.register(PaintingBrush::onUseEntity);
    }

    private static InteractionResult onUseEntity(
        Player player,
        Level world,
        InteractionHand hand,
        Entity entity,
        @Nullable EntityHitResult hitResult
    ) {
        if (!(entity instanceof Painting painting) || !(player instanceof ServerPlayer serverPlayer)
            || player.isSpectator() || !player.getAbilities().mayBuild || !IdeasConfig.enabled(Feature.PAINTING_BRUSH)) {
            return InteractionResult.PASS;
        }
        var brush = player.getItemInHand(hand);
        if (!brush.is(Items.BRUSH)) {
            return InteractionResult.PASS;
        }

        ServerLevel level = serverPlayer.level();
        var direction = painting.getDirection();
        var current = painting.getVariant();
        var size = current.value();
        BlockPos backing = painting.getPos().relative(direction.getOpposite());
        var across = direction.getCounterClockWise();
        for (int x = 0; x < size.width(); x++) {
            for (int y = 0; y < size.height(); y++) {
                BlockPos support = backing.relative(across, x - (size.width() - 1) / 2)
                    .above(y - (size.height() - 1) / 2);
                if (!serverPlayer.mayInteract(level, support) || !serverPlayer.mayInteract(level, support.relative(direction))) {
                    return InteractionResult.PASS;
                }
            }
        }

        Holder<PaintingVariant> chosen = null;
        int alternatives = 0;
        var options = level.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT).listElements().iterator();
        while (options.hasNext()) {
            var option = options.next();
            var variant = option.value();
            if (!current.equals(option) && variant.width() == size.width() && variant.height() == size.height()
                && level.getRandom().nextInt(++alternatives) == 0) {
                chosen = option;
            }
        }
        if (chosen == null) {
            return InteractionResult.PASS;
        }

        painting.setComponent(DataComponents.PAINTING_VARIANT, chosen);
        if (!player.getAbilities().instabuild) {
            brush.hurtAndBreak(1, player, hand);
        }
        Vec3 hit = hitResult != null ? hitResult.getLocation().subtract(painting.position()) : Vec3.ZERO;
        double x = painting.getX() + hit.x + direction.getStepX() * 0.08;
        double y = painting.getY() + hit.y;
        double z = painting.getZ() + hit.z + direction.getStepZ() * 0.08;
        level.sendParticles(LIGHT_DUST, x, y, z, 5, 0.16, 0.12, 0.16, 0.015);
        level.sendParticles(GRAY_DUST, x, y, z, 3, 0.16, 0.12, 0.16, 0.015);
        level.playSound(null, painting.getX(), painting.getY(), painting.getZ(), SoundEvents.BRUSH_GENERIC,
            SoundSource.BLOCKS, 0.85F, 1.05F);
        return InteractionResult.SUCCESS_SERVER;
    }
}
