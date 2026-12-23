package io.github.vanillaideas.mixin;

import io.github.vanillaideas.endersent.EndersentPortalProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(StrongholdPieces.PortalRoom.class)
public abstract class StrongholdPortalRoomMixin {
    @Inject(method = "addChildren", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$keepDockedPortalRoom(
        StructurePiece startPiece,
        net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder builder,
        RandomSource random,
        CallbackInfo ci
    ) {
        if (startPiece instanceof StrongholdPieces.StartPiece start && start.portalRoomPiece != null && start.portalRoomPiece != (Object) this) {
            ci.cancel();
        }
    }

    @Inject(method = "postProcess", at = @At("TAIL"))
    private void vanillaIdeas$clearPreLitPortalIfGuarded(
        WorldGenLevel level,
        StructureManager structureManager,
        ChunkGenerator generator,
        RandomSource random,
        BoundingBox chunkBB,
        ChunkPos chunkPos,
        BlockPos referencePos,
        CallbackInfo ci
    ) {
        ServerLevel server = level.getLevel();
        StrongholdPieces.PortalRoom self = (StrongholdPieces.PortalRoom) (Object) this;
        BlockPos probe = new BlockPos(
            (self.getBoundingBox().minX() + self.getBoundingBox().maxX()) / 2,
            self.getBoundingBox().minY() + 3,
            (self.getBoundingBox().minZ() + self.getBoundingBox().maxZ()) / 2
        );
        if (!EndersentPortalProtection.isPortalPosLocked(server, probe)) {
            return;
        }
        // Even on a rare 12-eye seed, suppress END_PORTAL blocks until the Endersent guardian is defeated
        BoundingBox bb = self.getBoundingBox();
        int portalY = bb.minY() + 3;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = bb.minX(); x <= bb.maxX(); x++) {
            for (int z = bb.minZ(); z <= bb.maxZ(); z++) {
                cursor.set(x, portalY, z);
                if (chunkBB.isInside(cursor) && level.getBlockState(cursor).is(Blocks.END_PORTAL)) {
                    level.setBlock(cursor, Blocks.CAVE_AIR.defaultBlockState(), 2);
                }
            }
        }
    }
}
