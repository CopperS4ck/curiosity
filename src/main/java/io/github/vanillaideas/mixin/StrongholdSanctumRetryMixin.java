package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import io.github.vanillaideas.endersent.EndersentSanctumPiece;
import java.util.List;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdStructure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(StrongholdStructure.class)
abstract class StrongholdSanctumRetryMixin {
    @ModifyExpressionValue(method = "generatePieces", at = @At(value = "FIELD", target =
        "Lnet/minecraft/world/level/levelgen/structure/structures/StrongholdPieces$StartPiece;portalRoomPiece:Lnet/minecraft/world/level/levelgen/structure/structures/StrongholdPieces$PortalRoom;"))
    private static StrongholdPieces.PortalRoom vanillaIdeas$preferSanctum(
        StrongholdPieces.PortalRoom portal,
        @Local(argsOnly = true) StructurePiecesBuilder builder,
        @Share("vanillaIdeas$fallbackPieces") LocalRef<List<StructurePiece>> fallbackPieces,
        @Share("vanillaIdeas$fallbackPortal") LocalRef<StrongholdPieces.PortalRoom> fallbackPortal,
        @Share("vanillaIdeas$extraAttempts") LocalIntRef extraAttempts
    ) {
        if (portal != null) {
            var pieces = builder.build().pieces();
            for (StructurePiece piece : pieces) {
                if (piece instanceof EndersentSanctumPiece) {
                    return portal;
                }
            }
            if (EndersentSanctumPiece.tryAttachToGeneratedPortal(builder, pieces, portal)) {
                return portal;
            }
            if (fallbackPieces.get() == null) {
                fallbackPieces.set(List.copyOf(pieces));
                fallbackPortal.set(portal);
                return null;
            }
        }
        if (fallbackPieces.get() != null) {
            if (extraAttempts.get() == 0) {
                extraAttempts.set(1);
                return null;
            }
            builder.clear();
            fallbackPieces.get().forEach(builder::addPiece);
            return fallbackPortal.get();
        }
        return portal;
    }
}
