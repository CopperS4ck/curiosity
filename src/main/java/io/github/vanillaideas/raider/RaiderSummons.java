package io.github.vanillaideas.raider;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.bracer.Bracers;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class RaiderSummons {
    private static final int RAIDER_LIFE = 2400;
    private static final int VEX_LIFE = 600;
    private static final TagKey<EntityType<?>> SOUL_EXCLUSIONS = TagKey.create(
        Registries.ENTITY_TYPE, VanillaIdeas.id("soul_exclusions"));
    private static final AttachmentType<Binding> BINDING = AttachmentRegistry.createPersistent(
        VanillaIdeas.id("summoned_ally"), Binding.CODEC);
    private static final AttachmentType<Long> ACTIVE_ALLIES = AttachmentRegistry.create(VanillaIdeas.id("active_allies_until"));
    private static final AttachmentType<RecentHit> LAST_HIT = AttachmentRegistry.create(VanillaIdeas.id("summon_target"));
    private static final AttachmentType<FangHold> FANG_HOLD = AttachmentRegistry.create(VanillaIdeas.id("fang_hold"));
    private static final AttachmentType<Long> NEXT_FANGS_ATTEMPT = AttachmentRegistry.create(VanillaIdeas.id("next_fangs_attempt"));
    private static final AttachmentType<IntOpenHashSet> FANG_TARGETS = AttachmentRegistry.create(VanillaIdeas.id("fang_targets"));
    private static final Set<UUID> ACTIVE_SUMMONS = ConcurrentHashMap.newKeySet();

    private RaiderSummons() {}

    static void register() {
        AmuletSounds.register();
        SoulTotemRescue.register();
        PayloadTypeRegistry.serverboundPlay().register(CastFangs.TYPE, CastFangs.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(CastFangs.TYPE, (payload, context) -> handleFangInput(context.player(), payload.action()));
        SoulAbsorption.register();
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if ((entity instanceof Raider || entity instanceof Vex || entity instanceof EvokerFangs) && entity.hasAttached(BINDING)) {
                ACTIVE_SUMMONS.add(entity.getUUID());
                if (entity instanceof Mob mob) {
                    ((SummonGoals) mob).vanillaIdeas$installSummonGoals();
                } else if (entity instanceof EvokerFangs && !entity.hasAttached(FANG_TARGETS)) {
                    // An interrupted cast must not be replayed after its chunk is reloaded.
                    entity.discard();
                }
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> ACTIVE_SUMMONS.remove(entity.getUUID()));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> ACTIVE_SUMMONS.clear());
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(RaiderSummons::allowDamage);
        ServerLivingEntityEvents.AFTER_DAMAGE.register((target, source, base, damage, blocked) -> {
            if (!blocked && damage > 0) {
                recordHit(target, source);
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((target, source) -> {
            if (!(source.getEntity() instanceof ServerPlayer player) || isSummon(source.getDirectEntity())) {
                return;
            }
            if (target instanceof Raider raider) {
                RaiderTrades.provoke(raider, player);
            }
            if (!IdeasConfig.enabled(Feature.SOUL_ABILITIES) || (!player.getMainHandItem().is(RaiderContent.SOUL_AMULET)
                && !player.getOffhandItem().is(RaiderContent.SOUL_AMULET))) {
                return;
            }
            if (isSummon(target) || target.getType().builtInRegistryHolder().is(SOUL_EXCLUSIONS)
                || target instanceof Animal && target.isBaby()
                || target instanceof Slime slime && slime.getSize() <= 1) {
                return;
            }
            if (charge(player.getMainHandItem())) {
                SoulAbsorption.send(player, target, true);
                player.level().playSound(null, player.blockPosition(), AmuletSounds.SOUL_PICKUP, SoundSource.PLAYERS, 0.7F, 1.0F);
            } else if (charge(player.getOffhandItem())) {
                SoulAbsorption.send(player, target, false);
                player.level().playSound(null, player.blockPosition(), AmuletSounds.SOUL_PICKUP, SoundSource.PLAYERS, 0.7F, 1.0F);
            }
        });
    }

    private static void handleFangInput(ServerPlayer player, byte action) {
        ItemStack stack = player.getMainHandItem();
        long time = player.level().getGameTime();
        if (action == CastFangs.PRESS) {
            if (player.containerMenu == player.inventoryMenu && canUseAmulet(player, stack)) {
                player.setAttached(FANG_HOLD, new FangHold(player.level(), stack, System.nanoTime()));
            }
            return;
        }
        FangHold hold = player.getAttached(FANG_HOLD);
        if (hold == null || hold.level() != player.level() || hold.stack() != stack
            || player.containerMenu != player.inventoryMenu || !canUseAmulet(player, stack)
            || time < player.getAttachedOrElse(NEXT_FANGS_ATTEMPT, 0L)) {
            player.removeAttached(FANG_HOLD);
            return;
        }
        long duration = System.nanoTime() - hold.startNanos();
        if (action == CastFangs.CIRCLE && duration < 1_000_000_000L) {
            return;
        }
        player.removeAttached(FANG_HOLD);
        if (duration > 4_000_000_000L || action != CastFangs.RELEASE && action != CastFangs.CIRCLE) {
            return;
        }
        player.setAttached(NEXT_FANGS_ATTEMPT, time + 4);
        finishAmulet(player, stack, InteractionHand.MAIN_HAND, castFangs(player, duration >= 1_000_000_000L));
    }

    private static boolean charge(ItemStack stack) {
        if (!stack.is(RaiderContent.SOUL_AMULET)) {
            return false;
        }
        int charges = RaiderAbilityItem.charges(stack);
        if (charges == 3) {
            return false;
        }
        RaiderAbilityItem.setCharges(stack, charges + 1);
        return true;
    }

    private static void recordHit(LivingEntity target, DamageSource source) {
        if (source.getEntity() instanceof ServerPlayer player && target != player && !isSummon(source.getDirectEntity())) {
            long now = player.level().getGameTime();
            if (player.getAttachedOrElse(ACTIVE_ALLIES, 0L) > now) {
                player.setAttached(LAST_HIT, new RecentHit(target.getUUID(), now + 200));
            }
            if (target instanceof Raider raider) {
                RaiderTrades.provoke(raider, player);
            }
        }
    }

    private static boolean allowDamage(LivingEntity target, DamageSource source, float amount) {
        if (source.getEntity() instanceof Mob mob && isSummon(mob)) {
            ServerPlayer owner = owner(mob);
            return owner != null && target == mob.getTargetUnchecked() && mayAttack(mob, owner, target);
        }
        if (source.getDirectEntity() instanceof EvokerFangs fangs && isSummon(fangs)) {
            ServerPlayer owner = owner(fangs);
            return owner != null && target != owner && !owner.isAlliedTo(target) && !sameOwner(fangs, target)
                && (!(target instanceof Player player) || owner.canHarmPlayer(player));
        }
        return true;
    }

    public static boolean isSummon(Entity entity) {
        return !ACTIVE_SUMMONS.isEmpty()
            && (entity instanceof Raider || entity instanceof Vex || entity instanceof EvokerFangs)
            && entity.hasAttached(BINDING);
    }

    public static boolean mayTarget(Mob mob, LivingEntity target) {
        FollowOwner follow = ((SummonGoals) mob).vanillaIdeas$getFollowOwner();
        ServerPlayer owner = follow == null ? null : follow.player;
        if (owner == null || owner.level() != mob.level() || !owner.isAlive() || owner.isSpectator()
            || owner.hasDisconnected()) {
            owner = owner(mob);
        }
        return owner != null && mayAttack(mob, owner, target);
    }

    private static boolean mayAttack(Mob mob, ServerPlayer owner, LivingEntity target) {
        if (target == mob || target == owner || owner.isAlliedTo(target) || sameOwner(mob, target)) {
            return false;
        }
        return !(target instanceof Player player) || !player.isCreative() && !player.isSpectator() && owner.canHarmPlayer(player);
    }

    private static boolean sameOwner(Entity summon, LivingEntity target) {
        Binding ally = target.getAttached(BINDING);
        return ally != null && ally.owner().equals(summon.getAttachedOrThrow(BINDING).owner());
    }

    private static ServerPlayer owner(Entity summon) {
        if (!(summon.level() instanceof ServerLevel level)) {
            return null;
        }
        Binding binding = summon.getAttached(BINDING);
        if (binding == null || level.getGameTime() >= binding.expiresAt()) {
            return null;
        }
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(binding.owner());
        return player != null && player.level() == level && player.isAlive() && !player.isSpectator()
            && !player.hasDisconnected() ? player : null;
    }

    static void useHorn(ServerPlayer player, ItemStack stack, InteractionHand hand) {
        ServerLevel level = player.level();
        if (!spawnAllies(player, RAIDER_LIFE,
            createAlly(player, EntityTypes.PILLAGER, Items.CROSSBOW.getDefaultInstance(), -1.2, 0.8),
            createAlly(player, EntityTypes.PILLAGER, Items.CROSSBOW.getDefaultInstance(), 1.2, 0.8),
            createAlly(player, EntityTypes.VINDICATOR, Items.IRON_AXE.getDefaultInstance(), 0, 1.6))) {
            return;
        }
        stack.hurtAndBreak(1, player, hand);
        player.getCooldowns().addCooldown(RaiderContent.RAIDERS_HORN.getDefaultInstance(), IdeasConfig.server().hornCooldownSeconds * 20);
        level.playSound(null, player, SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(player.getRandom().nextInt(SoundEvents.GOAT_HORN_SOUND_VARIANTS.size())),
            SoundSource.PLAYERS, 2.0F, 1.0F);
    }

    static void usePouch(ServerPlayer player, ItemStack stack) {
        stack.shrink(1);
        player.giveExperiencePoints(1000);
        ServerLevel level = player.level();
        SoundEvents.AMETHYST_CLUSTER.breakSound().ifPresent(s ->
            level.playSound(null, player.blockPosition(), s.value(), SoundSource.PLAYERS, 0.8F, 1.15F));
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 0.85, player.getZ(),
            6, 0.25, 0.3, 0.25, 0.01);
    }

    public static boolean canUseAmulet(Player player, ItemStack stack) {
        return IdeasConfig.forPlayer(player, Feature.SOUL_ABILITIES) && stack.is(RaiderContent.SOUL_AMULET) && player.isAlive() && !player.isSpectator()
            && !Bracers.isStunned(player) && !player.isUsingItem() && RaiderAbilityItem.charges(stack) > 0
            && !player.getCooldowns().isOnCooldown(stack);
    }

    static void useAmulet(ServerPlayer player, ItemStack stack, InteractionHand hand) {
        if (!canUseAmulet(player, stack)) {
            return;
        }
        finishAmulet(player, stack, hand, spawnAllies(player, VEX_LIFE,
            createAlly(player, EntityTypes.VEX, Items.IRON_SWORD.getDefaultInstance(), -0.8, 0.5),
            createAlly(player, EntityTypes.VEX, Items.IRON_SWORD.getDefaultInstance(), 0.8, 0.5)));
    }

    private static void finishAmulet(ServerPlayer player, ItemStack stack, InteractionHand hand, boolean success) {
        if (success) {
            RaiderAbilityItem.setCharges(stack, RaiderAbilityItem.charges(stack) - 1);
            player.getCooldowns().addCooldown(stack, IdeasConfig.server().amuletCooldownSeconds * 20);
            double yaw = Math.toRadians(player.getYRot());
            double side = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? -0.31 : 0.31;
            if (hand == InteractionHand.OFF_HAND) {
                side = -side;
            }
            player.level().sendParticles(ParticleTypes.SOUL,
                player.getX() - 0.38 * Math.sin(yaw) + side * Math.cos(yaw), player.getEyeY() - 0.34,
                player.getZ() + 0.38 * Math.cos(yaw) + side * Math.sin(yaw), 4, 0.09, 0.12, 0.09, 0.012);
            player.level().playSound(null, player.blockPosition(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.75F, 1.0F);
        }
    }

    private static <T extends Mob> T createAlly(ServerPlayer player, EntityType<T> type, ItemStack weapon,
                                                 double side, double forward) {
        ServerLevel level = player.level();
        T ally = type.create(level, EntitySpawnReason.TRIGGERED);
        if (ally == null) {
            return null;
        }
        double radians = Math.toRadians(player.getYRot());
        double x = player.getX() + Math.cos(radians) * side - Math.sin(radians) * forward;
        double z = player.getZ() + Math.sin(radians) * side + Math.cos(radians) * forward;
        double y = player.getY() + (ally instanceof Vex ? 1.0 : 0.0);
        ally.snapTo(x, y, z, player.getYRot(), 0);
        if (!level.hasChunkAt(ally.blockPosition()) || !level.noCollision(ally, ally.getBoundingBox())) {
            ally.snapTo(player.getX(), y, player.getZ(), player.getYRot(), 0);
        }
        if (!level.noCollision(ally, ally.getBoundingBox())) {
            return null;
        }
        ally.setItemSlot(EquipmentSlot.MAINHAND, weapon);
        ally.setPersistenceRequired();
        if (ally instanceof Raider raider) {
            raider.setCanJoinRaid(false);
        } else if (ally instanceof Vex vex) {
            vex.setBoundOrigin(player.blockPosition());
        }
        return ally;
    }

    private static boolean spawnAllies(ServerPlayer player, int lifetime, Mob... allies) {
        for (Mob ally : allies) {
            if (ally == null) {
                return false;
            }
        }
        ServerLevel level = player.level();
        long until = level.getGameTime() + lifetime;
        Binding binding = new Binding(player.getUUID(), until);
        for (int i = 0; i < allies.length; i++) {
            Mob ally = allies[i];
            ally.setAttached(BINDING, binding);
            ACTIVE_SUMMONS.add(ally.getUUID());
            if (!level.addFreshEntity(ally)) {
                for (int previous = 0; previous < i; previous++) {
                    allies[previous].discard();
                }
                return false;
            }
        }
        if (until > player.getAttachedOrElse(ACTIVE_ALLIES, 0L)) {
            player.setAttached(ACTIVE_ALLIES, until);
        }
        for (Mob ally : allies) {
            if (ally instanceof Vex) {
                level.sendParticles(ParticleTypes.SOUL, ally.getX(), ally.getY(0.5), ally.getZ(), 3, 0.16, 0.2, 0.16, 0.012);
            }
        }
        return true;
    }

    private static boolean castFangs(ServerPlayer player, boolean circle) {
        ServerLevel level = player.level();
        double radians = Math.toRadians(player.getYRot());
        IntOpenHashSet targets = new IntOpenHashSet();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        if (circle) {
            boolean spawned = false;
            for (int ring = 1; ring <= 2; ring++) {
                int count = ring == 1 ? 8 : 12;
                double radius = 2.0 * ring;
                for (int i = 0; i < count; i++) {
                    double angle = radians + (i + (ring - 1) * 0.5) * Math.PI * 2.0 / count;
                    spawned |= spawnFang(player, player.getX() + radius * Math.cos(angle),
                        player.getZ() + radius * Math.sin(angle), (float) angle, (ring - 1) * 5 + i % 3,
                        pos, targets, !spawned);
                }
            }
            return spawned;
        }
        double dx = -Math.sin(radians);
        double dz = Math.cos(radians);
        Vec3 origin = player.getEyePosition();
        int loadedReach = 0;
        for (int step = 1; step <= 12; step++) {
            pos.set(origin.x + dx * step, origin.y, origin.z + dz * step);
            if (!level.hasChunkAt(pos)) {
                break;
            }
            loadedReach = step;
        }
        Vec3 end = origin.add(dx * loadedReach, 0, dz * loadedReach);
        var hit = level.clip(new ClipContext(origin, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double reach = hit.getType() == HitResult.Type.MISS ? loadedReach : origin.distanceTo(hit.getLocation());
        boolean spawned = false;
        for (int step = 1; step <= 12 && step <= reach; step++) {
            double x = player.getX() + dx * step;
            double z = player.getZ() + dz * step;
            spawned |= spawnFang(player, x, z, (float) Math.atan2(dz, dx), step, pos, targets, !spawned);
        }
        return spawned;
    }

    private static boolean spawnFang(ServerPlayer player, double x, double z, float angle, int delay,
                                     BlockPos.MutableBlockPos pos, IntOpenHashSet targets, boolean first) {
        ServerLevel level = player.level();
        int baseY = player.blockPosition().getY();
        pos.set(x, baseY + 2, z);
        if (!level.hasChunkAt(pos)) {
            return false;
        }
        for (int y = baseY + 2; y >= baseY - 3; y--) {
            pos.setY(y);
            var state = level.getBlockState(pos);
            if (state.isRedstoneConductor(level, pos) || !state.getFluidState().isEmpty()) {
                continue;
            }
            BlockPos below = pos.below();
            if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
                continue;
            }
            var shape = state.getCollisionShape(level, pos);
            double offset = shape.isEmpty() ? 0.0 : shape.max(Direction.Axis.Y);
            EvokerFangs entity = new EvokerFangs(level, x, y + offset, z, angle, delay, player);
            entity.setAttached(BINDING, new Binding(player.getUUID(), level.getGameTime() + 60));
        ACTIVE_SUMMONS.add(entity.getUUID());
            entity.setAttached(FANG_TARGETS, targets);
            boolean spawned = level.addFreshEntity(entity);
            if (spawned && first) {
                level.sendParticles(ParticleTypes.SOUL, x, y + offset + 0.15, z, 3, 0.12, 0.08, 0.12, 0.01);
            }
            return spawned;
        }
        return false;
    }

    public static boolean fangCanHit(EvokerFangs fangs, LivingEntity target) {
        IntOpenHashSet targets = fangs.getAttached(FANG_TARGETS);
        return targets != null && !targets.contains(target.getId());
    }

    public static void fangHit(EvokerFangs fangs, LivingEntity target) {
        fangs.getAttachedOrThrow(FANG_TARGETS).add(target.getId());
        ServerPlayer owner = owner(fangs);
        if (owner != null) {
            Bracers.stun(target, owner, 40);
        }
    }

    public static void tick(Mob mob) {
        if (!(mob.level() instanceof ServerLevel level)) {
            return;
        }
        ServerPlayer owner = owner(mob);
        FollowOwner follow = ((SummonGoals) mob).vanillaIdeas$getFollowOwner();
        if (follow != null) {
            follow.player = owner;
        }
        if (owner == null) {
            level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY(0.5), mob.getZ(), 6, 0.2, 0.25, 0.2, 0.02);
            mob.discard();
            return;
        }
        if ((mob.tickCount + mob.getId()) % 10 == 0) {
            long until = mob.getAttachedOrThrow(BINDING).expiresAt();
            if (until > owner.getAttachedOrElse(ACTIVE_ALLIES, 0L)) {
                owner.setAttached(ACTIVE_ALLIES, until);
            }
            RecentHit hit = owner.getAttached(LAST_HIT);
            LivingEntity target = hit != null && hit.expiresAt() > level.getGameTime()
                && level.getEntity(hit.target()) instanceof LivingEntity living
                && living.isAlive() && mob.distanceToSqr(living) <= 1024 && mayAttack(mob, owner, living) ? living : null;
            if (mob.getTargetUnchecked() != target) {
                mob.setTarget(target);
            }
            if (mob instanceof Vex vex) {
                vex.setBoundOrigin(owner.blockPosition());
            }
        }
    }

    public static final class FollowOwner extends Goal {
        private final Mob mob;
        private ServerPlayer player;
        private int nextPathTick;
        private int failedPaths;
        private double lastX;
        private double lastY;
        private double lastZ;

        public FollowOwner(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return player != null && mob.getTargetUnchecked() == null && mob.distanceToSqr(player) > 16;
        }

        @Override
        public boolean canContinueToUse() {
            return player != null && mob.getTargetUnchecked() == null && mob.distanceToSqr(player) > 6.25;
        }

        @Override
        public void start() {
            nextPathTick = Math.max(nextPathTick, mob.tickCount + (mob.getId() & 7));
        }

        @Override
        public void tick() {
            if (mob instanceof Vex) {
                mob.getMoveControl().setWantedPosition(player.getX(), player.getY() + 1.25, player.getZ(), 0.6);
            } else if (mob.tickCount >= nextPathTick) {
                var navigation = mob.getNavigation();
                if (!navigation.isDone() && player.distanceToSqr(lastX, lastY, lastZ) < 4) {
                    nextPathTick = mob.tickCount + 10;
                    return;
                }
                lastX = player.getX();
                lastY = player.getY();
                lastZ = player.getZ();
                failedPaths = navigation.moveTo(player, 1.15) ? 0 : Math.min(failedPaths + 1, 4);
                nextPathTick = mob.tickCount + Math.min(80, 10 << failedPaths) + (mob.getId() & 7);
            }
        }

        @Override
        public void stop() {
            mob.getNavigation().stop();
        }
    }

    public interface SummonGoals {
        void vanillaIdeas$installSummonGoals();
        FollowOwner vanillaIdeas$getFollowOwner();
    }

    private record Binding(UUID owner, long expiresAt) {
        static final Codec<Binding> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("owner").forGetter(Binding::owner),
            Codec.LONG.fieldOf("expires_at").forGetter(Binding::expiresAt)
        ).apply(instance, Binding::new));
    }

    private record RecentHit(UUID target, long expiresAt) {}

    private record FangHold(ServerLevel level, ItemStack stack, long startNanos) {}

    public record CastFangs(byte action) implements CustomPacketPayload {
        public static final byte PRESS = 0, RELEASE = 1, CIRCLE = 2, CANCEL = 3;
        public static final Type<CastFangs> TYPE = new Type<>(VanillaIdeas.id("cast_fangs_control"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CastFangs> CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeByte(packet.action()), buf -> new CastFangs(buf.readByte()));

        @Override
        public Type<CastFangs> type() {
            return TYPE;
        }
    }
}
