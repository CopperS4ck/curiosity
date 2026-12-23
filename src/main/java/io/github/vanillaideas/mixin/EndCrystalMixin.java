package io.github.vanillaideas.mixin;

import io.github.vanillaideas.crystal.CrystalAccess;
import io.github.vanillaideas.crystal.DragonCrystals;
import io.github.vanillaideas.crystal.DragonCrystals.CrystalData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@SuppressWarnings("UnstableApiUsage")
@Mixin(EndCrystal.class)
public abstract class EndCrystalMixin extends Entity implements CrystalAccess {
    @Unique
    private int vanillaIdeas$hitCooldown;
    @Unique
    private boolean vanillaIdeas$assigned;

    private EndCrystalMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Unique
    private CrystalData vanillaIdeas$data() {
        return this.getAttachedOrElse(DragonCrystals.CRYSTAL_DATA, CrystalData.DEFAULT);
    }

    @Unique
    private void vanillaIdeas$setData(CrystalData next) {
        if (next.equals(CrystalData.DEFAULT)) {
            this.removeAttached(DragonCrystals.CRYSTAL_DATA);
        } else {
            this.setAttached(DragonCrystals.CRYSTAL_DATA, next);
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void vanillaIdeas$saveCrystalData(ValueOutput output, CallbackInfo ci) {
        if (this.vanillaIdeas$assigned) {
            output.putBoolean("VanillaIdeasAssigned", true);
        }
        CrystalData data = vanillaIdeas$data();
        if (data.variant() != DragonCrystals.VARIANT_NORMAL) {
            output.putByte("VanillaIdeasVariant", (byte) data.variant());
            output.putByte("VanillaIdeasCharges", (byte) data.charges());
            output.putInt("VanillaIdeasPulse", data.pulseTick());
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void vanillaIdeas$loadCrystalData(ValueInput input, CallbackInfo ci) {
        int variant = input.getByteOr("VanillaIdeasVariant", (byte) DragonCrystals.VARIANT_NORMAL) & 0xFF;
        this.vanillaIdeas$assigned = input.getBooleanOr("VanillaIdeasAssigned", variant != DragonCrystals.VARIANT_NORMAL);
        int charges = input.getByteOr("VanillaIdeasCharges", (byte) 0) & 0xFF;
        int pulseTick = input.getIntOr("VanillaIdeasPulse", 0);
        vanillaIdeas$setData(new CrystalData(variant, charges, pulseTick));
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void vanillaIdeas$tickCrystal(CallbackInfo ci) {
        if (this.level() instanceof ServerLevel server) {
            DragonCrystals.tickServer((EndCrystal) (Object) this, server);
        }
    }

    @Inject(method = "isPickable", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$bypassPickWhenEncased(CallbackInfoReturnable<Boolean> cir) {
        CrystalData data = vanillaIdeas$data();
        if (data.variant() == DragonCrystals.VARIANT_ENCASED && data.charges() > 0) {
            cir.setReturnValue(false);
        }
    }

    @Inject(
        method = "hurtServer",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/boss/enderdragon/EndCrystal;isRemoved()Z"),
        cancellable = true
    )
    private void vanillaIdeas$handleCrystalHurt(ServerLevel level, DamageSource source, float damage, CallbackInfoReturnable<Boolean> cir) {
        if (DragonCrystals.handleHurt((EndCrystal) (Object) this, level, source)) {
            cir.setReturnValue(true);
        }
    }

    @Override
    public int vanillaIdeas$getVariant() {
        return vanillaIdeas$data().variant();
    }

    @Override
    public void vanillaIdeas$setVariant(int variant) {
        CrystalData cur = vanillaIdeas$data();
        int clamped = variant & 0xFF;
        if (cur.variant() != clamped) {
            vanillaIdeas$setData(new CrystalData(clamped, cur.charges(), cur.pulseTick()));
        }
    }

    @Override
    public int vanillaIdeas$getCharges() {
        return vanillaIdeas$data().charges();
    }

    @Override
    public void vanillaIdeas$setCharges(int charges) {
        CrystalData cur = vanillaIdeas$data();
        int clamped = charges & 0xFF;
        if (cur.charges() != clamped) {
            vanillaIdeas$setData(new CrystalData(cur.variant(), clamped, cur.pulseTick()));
        }
    }

    @Override
    public int vanillaIdeas$getPulseTick() {
        return vanillaIdeas$data().pulseTick();
    }

    @Override
    public void vanillaIdeas$setPulseTick(int pulseTick) {
        CrystalData cur = vanillaIdeas$data();
        if (cur.pulseTick() != pulseTick) {
            vanillaIdeas$setData(new CrystalData(cur.variant(), cur.charges(), pulseTick));
        }
    }

    @Override
    public int vanillaIdeas$getHitCooldown() {
        return this.vanillaIdeas$hitCooldown;
    }

    @Override
    public void vanillaIdeas$setHitCooldown(int ticks) {
        this.vanillaIdeas$hitCooldown = ticks;
    }

    @Override
    public boolean vanillaIdeas$isAssigned() {
        return this.vanillaIdeas$assigned;
    }

    @Override
    public void vanillaIdeas$setAssigned(boolean assigned) {
        this.vanillaIdeas$assigned = assigned;
    }
}
