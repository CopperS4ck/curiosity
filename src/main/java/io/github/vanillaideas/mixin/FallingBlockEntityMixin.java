package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Breaks falling gravel, sand, concrete powder, etc. into items (like landing on a torch)
 * when they land on an entity wearing a chainmail helmet. Checked only on the landing tick.
 */
@Mixin(FallingBlockEntity.class)
abstract class FallingBlockEntityMixin extends Entity {
    @Shadow private BlockState blockState;
    @Shadow public boolean dropItem;

    @Shadow public abstract void callOnBrokenAfterFall(Block block, BlockPos pos);

    private FallingBlockEntityMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Inject(method = "tick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;setBlockAndUpdate(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z"),
        cancellable = true)
    private void vanillaIdeas$breakOnChainmailHelmet(CallbackInfo ci,
                                                     @Local ServerLevel serverLevel,
                                                     @Local Block block,
                                                     @Local BlockPos pos) {
        if (!IdeasConfig.enabled(Feature.CHAINMAIL_HELMET_BLOCKS) || this.blockState.is(BlockTags.ANVIL)) {
            return;
        }
        var wearers = serverLevel.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox(),
            entity -> entity.isAlive() && !entity.isSpectator()
                && entity.getItemBySlot(EquipmentSlot.HEAD).is(Items.CHAINMAIL_HELMET));
        if (wearers.isEmpty()) {
            return;
        }
        this.discard();
        if (this.dropItem && serverLevel.getGameRules().get(GameRules.ENTITY_DROPS)) {
            this.callOnBrokenAfterFall(block, pos);
            this.spawnAtLocation(serverLevel, block);
        }
        ci.cancel();
    }
}
