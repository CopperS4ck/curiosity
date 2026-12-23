package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.mining.MiningEnchantments;
import io.github.vanillaideas.mining.Stickiness;
import io.github.vanillaideas.moon.AzureMoon;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Consolidated Block drop hooks for Azure Moon harvest bonuses, Crucible smelting, and Stickiness attraction. */
@Mixin(Block.class)
abstract class BlockDropsMixin {
    @ModifyExpressionValue(method = "dropFromLootTable", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/storage/loot/LootTable;getRandomItems(Lnet/minecraft/world/level/storage/loot/LootParams;)Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"))
    private static ObjectArrayList<ItemStack> vanillaIdeas$harvestByHand(ObjectArrayList<ItemStack> drops, @Local LootParams params) {
        if (AzureMoon.active(params.getLevel()) && params.contextMap().get(LootContextParams.INTERACTING_ENTITY) instanceof Player) {
            BlockState state = params.contextMap().get(LootContextParams.BLOCK_STATE);
            if (state != null) {
                var bonus = AzureMoon.bonusHarvest(state, params.getLevel(), drops);
                if (bonus != drops) {
                    return new ObjectArrayList<>(bonus);
                }
            }
        }
        return drops;
    }

    @Inject(method = "getDrops(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemInstance;)Ljava/util/List;",
        at = @At("RETURN"), cancellable = true)
    private static void vanillaIdeas$harvest(BlockState state, ServerLevel level, BlockPos pos, BlockEntity blockEntity,
                                             Entity breaker, ItemInstance tool, CallbackInfoReturnable<List<ItemStack>> callback) {
        if (breaker instanceof Player && AzureMoon.active(level)) {
            var drops = callback.getReturnValue();
            var bonus = AzureMoon.bonusHarvest(state, level, drops);
            if (bonus != drops) {
                callback.setReturnValue(bonus);
            }
        }
    }

    @WrapOperation(method = "dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;spawnAfterBreak(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/world/entity/Entity;)V"))
    private static void vanillaIdeas$attractBlockXp(BlockState state, ServerLevel level, BlockPos pos, ItemStack stack,
                                                    boolean dropsXp, Entity breaker, Operation<Void> original) {
        if (breaker instanceof ServerPlayer player && Stickiness.enchanted(stack) && Stickiness.active(player, level)) {
            Stickiness.withBlockExperience(player, pos, () -> original.call(state, level, pos, stack, dropsXp, breaker));
        } else {
            original.call(state, level, pos, stack, dropsXp, breaker);
        }
    }

    @WrapOperation(method = "popExperience", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/ExperienceOrb;award(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;I)V"))
    private void vanillaIdeas$spawnBlockXpAtPlayer(ServerLevel level, Vec3 position, int amount,
                                                   Operation<Void> original, @Local(argsOnly = true) BlockPos pos) {
        original.call(level, Stickiness.blockExperience(level, pos, position), amount);
    }

    @ModifyExpressionValue(method = "dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/Block;getDrops(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemInstance;)Ljava/util/List;"))
    private static List<ItemStack> vanillaIdeas$smeltDrops(List<ItemStack> drops, BlockState state, Level level,
                                                           BlockPos pos, BlockEntity entity, Entity breaker, ItemStack tool) {
        ServerLevel server = (ServerLevel) level;
        List<ItemStack> result = MiningEnchantments.smeltDrops(drops, server, pos, breaker);
        if (!result.isEmpty() && breaker instanceof ServerPlayer player && Stickiness.enchanted(tool)
            && server.getGameRules().get(GameRules.BLOCK_DROPS) && Stickiness.active(player, server)) {
            for (int i = 0; i < result.size(); i++) {
                Stickiness.collect(player, result.get(i));
            }
        }
        return result;
    }
}
