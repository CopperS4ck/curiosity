package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.endersent.EndersentSanctumPiece;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(StrongholdPieces.class)
public abstract class StrongholdSanctumMixin {
    @Inject(method = "generateAndAddPiece", at = @At(value = "INVOKE", target =
        "Lnet/minecraft/world/level/levelgen/structure/pieces/StructurePiecesBuilder;addPiece(Lnet/minecraft/world/level/levelgen/structure/StructurePiece;)V"),
        cancellable = true)
    private static void vanillaIdeas$placeSanctumWithPortal(
        StrongholdPieces.StartPiece start, StructurePiecesBuilder builder, RandomSource random,
        int x, int y, int z, Direction direction, int depth, CallbackInfoReturnable<StructurePiece> callback,
        @Local StructurePiece candidate
    ) {
        if (candidate instanceof StrongholdPieces.PortalRoom) {
            var sanctum = EndersentSanctumPiece.tryInsertBeforePortal(start, builder, x, y, z, direction, depth + 1);
            if (sanctum != null) {
                builder.addPiece(sanctum);
                callback.setReturnValue(sanctum);
            }
        }
    }
}
