package io.github.vanillaideas.bracer;

import io.github.vanillaideas.VanillaIdeas;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.item.ItemStack;

@SuppressWarnings("UnstableApiUsage")
public final class BruteParry extends Behavior<PiglinBrute> {
    public static final int RAISE_TICKS = 4;
    private static final int GUARD_TICKS = RAISE_TICKS + 28;
    private static final int COOLDOWN_TICKS = 110;
    private static final AttachmentType<Long> STARTED_AT = AttachmentRegistry.create(VanillaIdeas.id("brute_guard_started"));

    private long nextAttempt;

    public BruteParry() {
        super(Map.of(MemoryModuleType.ATTACK_TARGET, MemoryStatus.VALUE_PRESENT,
            MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED,
            MemoryModuleType.ATTACK_COOLING_DOWN, MemoryStatus.VALUE_ABSENT), GUARD_TICKS - 1);
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, PiglinBrute brute) {
        long now = level.getGameTime();
        if (now < nextAttempt || brute.isUsingItem() || Bracers.isStunned(brute)) {
            return false;
        }
        LivingEntity target = brute.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElseThrow();
        if (!brute.isWithinMeleeAttackRange(target) || !brute.getSensing().hasLineOfSight(target)) {
            return false;
        }
        nextAttempt = now + 20;
        return brute.getRandom().nextInt(4) == 0;
    }

    @Override
    protected void start(ServerLevel level, PiglinBrute brute, long now) {
        LivingEntity target = brute.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElseThrow();
        brute.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(target, true));
        brute.getBrain().setMemoryWithExpiry(MemoryModuleType.ATTACK_COOLING_DOWN, true, GUARD_TICKS);
        brute.getNavigation().stop();
        brute.setAttached(STARTED_AT, now);
        brute.setAttached(Bracers.PIGLIN_GUARDING, Boolean.TRUE);
        nextAttempt = now + COOLDOWN_TICKS;
    }

    @Override
    protected boolean canStillUse(ServerLevel level, PiglinBrute brute, long now) {
        return !Bracers.isStunned(brute) && isGuarding(brute) && brute.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET);
    }

    @Override
    protected void stop(ServerLevel level, PiglinBrute brute, long now) {
        stopGuarding(brute);
    }

    public static boolean hasGuardSignal(PiglinBrute brute) {
        return Boolean.TRUE.equals(brute.getAttached(Bracers.PIGLIN_GUARDING));
    }

    public static boolean isGuarding(PiglinBrute brute) {
        return age(brute) < GUARD_TICKS;
    }

    public static boolean isBlocking(PiglinBrute brute) {
        if (Bracers.isStunned(brute)) return false;
        long age = age(brute);
        return age >= RAISE_TICKS && age < GUARD_TICKS;
    }

    public static boolean canParry(PiglinBrute brute) {
        if (Bracers.isStunned(brute)) return false;
        long age = age(brute);
        return age >= RAISE_TICKS && age < RAISE_TICKS + Bracers.PARRY_TICKS;
    }

    public static long age(PiglinBrute brute) {
        Long start = brute.getAttached(STARTED_AT);
        return start == null ? Long.MAX_VALUE : Math.max(0, brute.level().getGameTime() - start);
    }

    public static void stopGuarding(PiglinBrute brute) {
        brute.removeAttached(STARTED_AT);
        brute.removeAttached(Bracers.PIGLIN_GUARDING);
    }

    public static ItemStack blockingItem() {
        // Only exposed as an active block. It is never equipped, saved, or dropped by the mob.
        return new ItemStack(Bracers.GOLDEN_BRACER);
    }
}
