package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.datafixers.util.Either;
import io.github.vanillaideas.config.IdeasConfig.Feature;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.endersent.EndersentContent;
import io.github.vanillaideas.endersent.EndersentEyeData;
import io.github.vanillaideas.endersent.EndersentEyeManager;
import io.github.vanillaideas.endersent.EyeSleepThreats;
import io.github.vanillaideas.moon.BloodMoon;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.util.Unit;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Consolidated ServerPlayer sleep/eye hooks. */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
    @Inject(method = "startSleepInBed", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;isCreative()Z"), cancellable = true)
    private void vanillaIdeas$preventSleep(AbstractBedBlock bed, BlockState state, BedRule rule, BlockPos pos,
                                           CallbackInfoReturnable<Either<Player.BedSleepingProblem, Unit>> result) {
        if (BloodMoon.preventsSleep(((ServerPlayer) (Object) this).level())) {
            result.setReturnValue(Either.left(new Player.BedSleepingProblem(Component.translatable("event.vanilla_ideas.blood_moon.no_sleep"))));
        }
    }

    @ModifyExpressionValue(method = "startSleepInBed", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private List<Monster> vanillaIdeas$revealBedBlockers(List<Monster> threats) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        if (!threats.isEmpty() && IdeasConfig.enabled(Feature.ENDERSENT_EYE)
            && ServerPlayNetworking.canSend(player, EyeSleepThreats.TYPE)
            && player.getInventory().contains(stack -> stack.is(EndersentContent.ENDERSENT_EYE))) {
            ServerPlayNetworking.send(player, new EyeSleepThreats(threats.stream().limit(EyeSleepThreats.LIMIT)
                .map(Monster::getId).toList()));
        }
        return threats;
    }

    @Inject(
        method = "drop(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)Lnet/minecraft/world/entity/item/ItemEntity;",
        at = @At("HEAD")
    )
    private void vanillaIdeas$clearDroppedEyeState(
        ItemStack stack, boolean dropAround, Prediction prediction, CallbackInfoReturnable<ItemEntity> cir
    ) {
        if (EndersentEyeData.isActive(stack)) {
            EndersentEyeData.clear(stack);
            EndersentEyeManager.resetSession((ServerPlayer) (Object) this, false);
        }
    }
}
