package io.github.vanillaideas.bracer;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import io.github.vanillaideas.VanillaIdeas;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.phys.Vec3;

@SuppressWarnings("UnstableApiUsage")
public final class Bracers {
    public static final int PARRY_TICKS = 10;
    private static final int COOLDOWN_TICKS = 40;
    private static final int STUN_TICKS = 20;
    private static final SoundEvent BLOCK_SOUND = sound("bracer_block");
    private static final SoundEvent PARRY_SOUND = sound("bracer_parry");
    private static final ResourceKey<Item> KEY = ResourceKey.create(Registries.ITEM, VanillaIdeas.id("golden_bracer"));
    public static final Item GOLDEN_BRACER = Registry.register(BuiltInRegistries.ITEM, KEY, new ShieldItem(
        new Item.Properties().setId(KEY).durability(168).equippableUnswappable(EquipmentSlot.OFFHAND)
            .repairable(ItemTags.GOLD_TOOL_MATERIALS)
            // Keep vanilla shield rules. Only start of use inside the parry window bypasses the raise delay.
            .delayedComponent(DataComponents.BLOCKS_ATTACKS, context -> new BlocksAttacks(0.25F, 1.0F,
                List.of(new BlocksAttacks.DamageReduction(90.0F, Optional.empty(), 0.0F, 1.0F)),
                new BlocksAttacks.ItemDamageFunction(3.0F, 1.0F, 1.0F),
                Optional.of(context.getOrThrow(DamageTypeTags.BYPASSES_SHIELD)),
                Optional.empty(), Optional.of(SoundEvents.SHIELD_BREAK)))
            .component(DataComponents.BREAK_SOUND, SoundEvents.SHIELD_BREAK)));
    public static final Holder<MobEffect> STUNNED = Registry.registerForHolder(
        BuiltInRegistries.MOB_EFFECT, VanillaIdeas.id("stunned"), new StunEffect());
    private static final AttachmentType<ParryTiming> TIMING = AttachmentRegistry.create(VanillaIdeas.id("parry_timing"));

    private static final AttachmentType<Long> COUNTERATTACK = AttachmentRegistry.create(VanillaIdeas.id("counterattack_ready"));
    static final AttachmentType<Boolean> PIGLIN_GUARDING = AttachmentRegistry.<Boolean>builder()
        .initializer(() -> Boolean.FALSE)
        .syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all())
        .buildAndRegister(VanillaIdeas.id("piglin_guarding"));

    private Bracers() {}

    public static float counterattackDamage(net.minecraft.server.level.ServerPlayer player, float damage) {
        return IdeasConfig.enabled(Feature.COUNTERATTACK) && player.getAttachedOrElse(COUNTERATTACK, 0L) > player.level().getGameTime() ? damage * 1.5F : damage;
    }

    public static void consumeCounterattack(net.minecraft.server.level.ServerPlayer player) {
        player.removeAttached(COUNTERATTACK);
    }

    public static void register() {
        LootTableEvents.MODIFY.register((key, table, source, registries) -> {
            if (EntityTypes.PIGLIN_BRUTE.getDefaultLootTable().orElseThrow().equals(key)) {
                table.withPool(LootPool.lootPool().add(LootItem.lootTableItem(GOLDEN_BRACER))
                    .when(LootItemRandomChanceCondition.randomChance(0.30F)));
            }
        });
        UseItemCallback.EVENT.register((player, level, hand) -> {
            var stack = player.getItemInHand(hand);
            Item item = stack.getItem();
            return isStunned(player) && (item instanceof ProjectileWeaponItem || item instanceof ShieldItem
                || stack.has(DataComponents.BLOCKS_ATTACKS) || item == Items.TRIDENT
                || item == Items.WIND_CHARGE) ? InteractionResult.FAIL : InteractionResult.PASS;
        });
    }

    public static boolean isStunned(LivingEntity entity) {
        return entity.hasEffect(STUNNED);
    }

    public static void startUse(LivingEntity user) {
        if (isStunned(user) || !user.getUseItem().is(GOLDEN_BRACER)) {
            return;
        }
        long now = user.level().getGameTime();
        ParryTiming timing = user.getAttached(TIMING);
        user.setAttached(TIMING, timing == null || now >= timing.cooldownUntil()
            ? new ParryTiming(now + PARRY_TICKS, now + COOLDOWN_TICKS)
            : new ParryTiming(0, timing.cooldownUntil()));
    }

    public static boolean canParry(LivingEntity user) {
        if (isStunned(user)) return false;
        if (user instanceof net.minecraft.world.entity.player.Player player
            ? !IdeasConfig.forPlayer(player, Feature.PARRY) : !IdeasConfig.enabled(Feature.PARRY)) return false;
        if (user instanceof PiglinBrute brute && BruteParry.isGuarding(brute)) {
            return BruteParry.canParry(brute);
        }
        if (!user.isUsingItem() || !user.getUseItem().is(GOLDEN_BRACER)) {
            return false;
        }
        ParryTiming timing = user.getAttached(TIMING);
        return timing != null && user.level().getGameTime() < timing.openUntil();
    }

    public static void parry(ServerLevel level, LivingEntity defender, DamageSource source, boolean counterattack) {
        if (source.getEntity() instanceof LivingEntity attacker && attacker != defender) {
            stun(attacker, defender, STUN_TICKS);
        }
        if (counterattack && defender instanceof net.minecraft.server.level.ServerPlayer player) {
            player.setAttached(COUNTERATTACK, level.getGameTime() + 100);
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, player.getSoundSource(), 0.35F, 1.45F);
        }
        Vec3 point = defender.getEyePosition().add(defender.getViewVector(1.0F).scale(0.6)).add(0, -0.35, 0);
        level.sendParticles(ParticleTypes.END_ROD, point.x, point.y, point.z, 2, 0.06, 0.06, 0.06, 0.035);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, point.x, point.y, point.z, 5, 0.12, 0.12, 0.12, 0.14);
    }

    public static void stun(LivingEntity target, LivingEntity source, int ticks) {
        if (target.isAlive() && target.addEffect(new MobEffectInstance(STUNNED, ticks, 0, false, false, true), source)) {
            target.stopUsingItem();
            if (target instanceof PiglinBrute brute) {
                BruteParry.stopGuarding(brute);
            }
        }
    }

    public static void playGuardSound(ServerLevel level, LivingEntity defender, boolean parry) {
        level.playSound(null, defender.getX(), defender.getY(), defender.getZ(),
            parry ? PARRY_SOUND : BLOCK_SOUND, defender.getSoundSource(), parry ? 0.8F : 0.7F, 1.0F);
    }

    private static SoundEvent sound(String path) {
        var id = VanillaIdeas.id(path);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    private record ParryTiming(long openUntil, long cooldownUntil) {}

    private static final class StunEffect extends MobEffect {
        private StunEffect() {
            super(MobEffectCategory.HARMFUL, 0xe9af15);
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
            return duration % 5 == 0;
        }

        @Override
        public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
            level.sendParticles(ParticleTypes.WAX_ON, entity.getX(), entity.getEyeY() + 0.18, entity.getZ(),
                3, 0.24, 0.08, 0.24, 0.025);
            return true;
        }
    }
}
