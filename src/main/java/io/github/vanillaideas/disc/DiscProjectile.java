package io.github.vanillaideas.disc;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.config.IdeasConfig;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class DiscProjectile extends ThrowableItemProjectile {
    private static final ResourceKey<EntityType<?>> KEY =
        ResourceKey.create(Registries.ENTITY_TYPE, VanillaIdeas.id("thrown_music_disc"));
    public static final EntityType<DiscProjectile> TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
        EntityType.Builder.<DiscProjectile>of(DiscProjectile::new, MobCategory.MISC)
            .sized(0.35F, 0.18F).clientTrackingRange(4).updateInterval(10).build(KEY));

    private boolean returnItem = true;
    private int flightTicks;

    private DiscProjectile(EntityType<? extends DiscProjectile> type, Level level) {
        super(type, level);
    }

    public static void register() {
        DiscClip.register();
        UseItemCallback.EVENT.register((player, level, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (player.isSpectator() || !stack.has(DataComponents.JUKEBOX_PLAYABLE)
                || !IdeasConfig.forPlayer(player, IdeasConfig.Feature.THROW_MUSIC_DISCS)) {
                return InteractionResult.PASS;
            }
            if (player.getCooldowns().isOnCooldown(stack)) return InteractionResult.FAIL;
            if (!(level instanceof ServerLevel serverLevel)) return InteractionResult.SUCCESS;

            DiscProjectile disc = new DiscProjectile(TYPE, level);
            disc.setOwner(player);
            disc.setItem(stack);
            disc.returnItem = !player.getAbilities().instabuild;
            disc.setPos(player.getX(), player.getEyeY() - 0.1, player.getZ());
            disc.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 0.95F, 0.2F);
            if (!serverLevel.addFreshEntity(disc)) return InteractionResult.FAIL;
            DiscClip.play(serverLevel, stack, disc.position());
            player.getCooldowns().addCooldown(stack, 12);
            stack.consume(1, player);
            return InteractionResult.SUCCESS_SERVER;
        });
    }

    @Override protected Item getDefaultItem() { return Items.MUSIC_DISC_13; }
    @Override protected double getDefaultGravity() { return 0.012; }
    @Override public boolean canUsePortal(boolean ignorePassenger) { return false; }

    @Override
    public void tick() {
        if (level() instanceof ServerLevel level) {
            Vec3 next = position().add(getDeltaMovement());
            if (++flightTicks > 80 || !level.hasChunksAt(Math.min(getBlockX(), net.minecraft.util.Mth.floor(next.x)),
                Math.min(getBlockZ(), net.minecraft.util.Mth.floor(next.z)),
                Math.max(getBlockX(), net.minecraft.util.Mth.floor(next.x)),
                Math.max(getBlockZ(), net.minecraft.util.Mth.floor(next.z)))) {
                finish(level, null, false);
                return;
            }
        }
        super.tick();
    }

    @Override
    protected ProjectileDeflection hitTargetOrDeflectSelf(HitResult hit) {
        if (level() instanceof ServerLevel level) {
            finish(level, hit instanceof BlockHitResult block && !block.isWorldBorderHit() ? block.getBlockPos() : null, true);
        }
        return ProjectileDeflection.NONE;
    }

    private void finish(ServerLevel level, BlockPos block, boolean playClip) {
        if (isRemoved()) return;
        discard();
        ItemStack stack = getItem();
        if (playClip) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.NOTE,
                getX(), getY() + 0.15, getZ(), 3, 0.14, 0.12, 0.14, 0.0);
        }
        var song = JukeboxSong.fromStack(stack);
        if (song.isPresent() && block != null && level.hasChunkAt(block)
            && (!(getOwner() instanceof net.minecraft.world.entity.player.Player player) || player.mayInteract(level, block))
            && level.getBlockEntity(block) instanceof JukeboxBlockEntity jukebox && jukebox.getTheItem().isEmpty()) {
            jukebox.setItem(0, stack.copy());
            return;
        }
        if (returnItem) spawnAtLocation(level, stack.copy());
        if (playClip) DiscClip.play(level, stack, position());
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean("ReturnItem", returnItem);
        output.putInt("FlightTicks", flightTicks);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        returnItem = input.getBooleanOr("ReturnItem", true);
        flightTicks = input.getIntOr("FlightTicks", 0);
    }

}
