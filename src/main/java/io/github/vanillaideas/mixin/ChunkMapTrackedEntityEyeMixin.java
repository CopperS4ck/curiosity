package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.endersent.EndersentEyeManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class ChunkMapTrackedEntityEyeMixin implements EndersentEyeManager.EyeTrackedEntityBridge {
    @Shadow @Final private Entity entity;

    @Shadow public abstract void updatePlayer(ServerPlayer player);

    @Override
    public void vanillaIdeas$updatePlayer(ServerPlayer player) {
        this.updatePlayer(player);
    }

    @ModifyExpressionValue(method = "updatePlayer",
        at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I"))
    private int vanillaIdeas$allowDetectedTargetsInEyeRange(int range, @Local(argsOnly = true) ServerPlayer player) {
        return EndersentEyeManager.tracksSearchTarget(player, this.entity) ? Math.max(range, 65) : range;
    }

    @ModifyExpressionValue(
        method = "updatePlayer",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;subtract(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;")
    )
    private Vec3 vanillaIdeas$useCloserEyeDistance(Vec3 originalDelta, @Local(argsOnly = true) ServerPlayer player) {
        Vec3 eyePos = EndersentEyeManager.getTrackedEyePos(player);
        if (eyePos == null) {
            return originalDelta;
        }
        double eyeX = eyePos.x - entity.getX();
        double eyeZ = eyePos.z - entity.getZ();
        double origHorizSq = originalDelta.x * originalDelta.x + originalDelta.z * originalDelta.z;
        double eyeHorizSq = eyeX * eyeX + eyeZ * eyeZ;
        return eyeHorizSq < origHorizSq ? new Vec3(eyeX, eyePos.y - entity.getY(), eyeZ) : originalDelta;
    }
}
