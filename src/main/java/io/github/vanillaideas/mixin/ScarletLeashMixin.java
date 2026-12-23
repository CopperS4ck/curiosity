package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.vanillaideas.lead.ScarletLeads;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ItemLike;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Leashable.class)
interface ScarletLeashMixin {
    @Inject(method = "tickLeash", at = @At("HEAD"), cancellable = true)
    private static <E extends Entity & Leashable> void vanillaIdeas$restoreScarletLeash(
        ServerLevel level, E entity, CallbackInfo callback) {
        if (ScarletLeads.waitForHolder(level, entity)) callback.cancel();
    }

    @WrapOperation(method = "tickLeash", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Leashable;leashSnapDistance()D"))
    private static double vanillaIdeas$scarletSnapDistance(Leashable leash, Operation<Double> original) {
        return ScarletLeads.isScarlet((Entity) leash) ? Double.POSITIVE_INFINITY : original.call(leash);
    }

    @WrapOperation(method = "tickLeash", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Leashable;checkElasticInteractions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Leashable$LeashData;)Z"))
    private static boolean vanillaIdeas$limitFarPull(Leashable leash, Entity holder, Leashable.LeashData data,
                                                     Operation<Boolean> original) {
        return (!ScarletLeads.isScarlet((Entity) leash) || ((Entity) leash).distanceToSqr(holder) <= 48 * 48)
            && original.call(leash, holder, data);
    }

    @WrapOperation(method = "dropLeash(Lnet/minecraft/world/entity/Entity;ZZ)V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/Entity;spawnAtLocation(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/ItemLike;)Lnet/minecraft/world/entity/item/ItemEntity;"))
    private static ItemEntity vanillaIdeas$dropScarletLead(Entity entity, ServerLevel level, ItemLike item,
                                                          Operation<ItemEntity> original) {
        return original.call(entity, level, ScarletLeads.isScarlet(entity) ? ScarletLeads.ITEM : item);
    }

    @Inject(method = "dropLeash(Lnet/minecraft/world/entity/Entity;ZZ)V", at = @At("RETURN"))
    private static <E extends Entity & Leashable> void vanillaIdeas$clearScarletLead(E entity, boolean sync,
                                                                                   boolean drop, CallbackInfo callback) {
        if (entity.getLeashData() == null && ScarletLeads.isScarlet(entity)) ScarletLeads.clear(entity);
    }
}
