package io.github.vanillaideas.endersent;

import io.github.vanillaideas.VanillaIdeas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.Identifier;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;
import net.minecraft.world.level.levelgen.structure.templatesystem.AlwaysTrueTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.ProcessorRule;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.List;

/**
 * Spacious 29x12x25 vanilla-styled Stronghold sanctum generated immediately before the End Portal Room.
 * Spawns one Endersent guardian bound to the adjacent portal room.
 */
public final class EndersentSanctumPiece extends StructurePiece {
    public static final Identifier TEMPLATE_ID = Identifier.fromNamespaceAndPath(VanillaIdeas.ID, "endersent_sanctum");
    private static final int WIDTH = 29;
    private static final int HEIGHT = 12;
    private static final int DEPTH = 25;
    private static final int ENTRY_OFFSET = 13;
    private static final Vec3i TEMPLATE_SIZE = new Vec3i(DEPTH, HEIGHT, WIDTH);

    private boolean spawnedGuardian;
    private UUID sanctumId;
    private BoundingBox portalRoomBox;

    public EndersentSanctumPiece(int genDepth, BoundingBox boundingBox, Direction orientation, BoundingBox portalRoomBox) {
        super(EndersentContent.SANCTUM_PIECE, genDepth, boundingBox);
        this.setOrientation(orientation);
        this.sanctumId = UUID.randomUUID();
        this.portalRoomBox = portalRoomBox;
    }

    public EndersentSanctumPiece(CompoundTag tag) {
        super(EndersentContent.SANCTUM_PIECE, tag);
        this.spawnedGuardian = tag.getBooleanOr("Spawned", false);
        this.sanctumId = tag.read("SanctumId", UUIDUtil.CODEC).orElseGet(UUID::randomUUID);
        int[] pb = tag.getIntArray("PortalBB").orElse(new int[]{0, 0, 0, 0, 0, 0});
        this.portalRoomBox = pb.length == 6
            ? new BoundingBox(pb[0], pb[1], pb[2], pb[3], pb[4], pb[5])
            : this.boundingBox;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putBoolean("Spawned", spawnedGuardian);
        tag.store("SanctumId", UUIDUtil.CODEC, sanctumId);
        tag.putIntArray("PortalBB", new int[]{
            portalRoomBox.minX(), portalRoomBox.minY(), portalRoomBox.minZ(),
            portalRoomBox.maxX(), portalRoomBox.maxY(), portalRoomBox.maxZ()
        });
    }

    /**
     * Attempts to place a 29x12x25 Endersent Sanctum at the doorway and attach the vanilla PortalRoom
     * directly behind its far wall (z + 25). Returns null if either room collides or drops below Y=10.
     */
    public static @Nullable EndersentSanctumPiece tryInsertBeforePortal(
        StrongholdPieces.StartPiece startPiece,
        StructurePiecesBuilder builder,
        int footX, int footY, int footZ,
        Direction direction,
        int genDepth
    ) {
        BoundingBox sanctumBox = BoundingBox.orientBox(footX, footY, footZ, -ENTRY_OFFSET, -1, 0, WIDTH, HEIGHT, DEPTH, direction);
        if (sanctumBox.minY() <= 10 || builder.findCollisionPiece(sanctumBox) != null) {
            return null;
        }

        // Advance forward along direction by DEPTH (25) to dock the PortalRoom at z=25
        int nextX = footX + direction.getStepX() * DEPTH;
        int nextZ = footZ + direction.getStepZ() * DEPTH;
        StrongholdPieces.PortalRoom portalRoom = StrongholdPieces.PortalRoom.createPiece(
            builder, nextX, footY, nextZ, direction, genDepth + 1
        );
        if (portalRoom == null || portalRoom.getBoundingBox().intersects(sanctumBox)) {
            return null;
        }

        EndersentSanctumPiece sanctum = new EndersentSanctumPiece(
            genDepth, sanctumBox, direction, portalRoom.getBoundingBox()
        );
        builder.addPiece(portalRoom);
        startPiece.portalRoomPiece = portalRoom;
        return sanctum;
    }

    // Some mods bypass vanilla's piece insertion but retain the vanilla portal room.
    public static boolean tryAttachToGeneratedPortal(StructurePiecesBuilder builder, List<StructurePiece> pieces,
                                                     StrongholdPieces.PortalRoom portal) {
        Direction facing = portal.getOrientation();
        BoundingBox box = portal.getBoundingBox();
        if (portal.getClass() != StrongholdPieces.PortalRoom.class || facing == null || !facing.getAxis().isHorizontal()
            || !pieces.contains(portal) || box.getYSpan() != 8
            || (facing.getAxis() == Direction.Axis.X ? box.getZSpan() : box.getXSpan()) != 11
            || (facing.getAxis() == Direction.Axis.X ? box.getXSpan() : box.getZSpan()) != 16) {
            return false;
        }

        int x = switch (facing) {
            case WEST -> box.maxX();
            case EAST -> box.minX();
            default -> box.minX() + 4;
        };
        int z = switch (facing) {
            case NORTH -> box.maxZ();
            case SOUTH -> box.minZ();
            default -> box.minZ() + 4;
        };
        BoundingBox sanctum = BoundingBox.orientBox(x, box.minY() + 1, z, -ENTRY_OFFSET, -1, 0,
            WIDTH, HEIGHT, DEPTH, facing);
        int dx = facing.getStepX() * DEPTH;
        int dz = facing.getStepZ() * DEPTH;
        BoundingBox shiftedPortal = box.moved(dx, 0, dz);
        if (sanctum.intersects(shiftedPortal)) return false;
        for (StructurePiece piece : pieces) {
            if (piece != portal && (piece.getBoundingBox().intersects(sanctum)
                || piece.getBoundingBox().intersects(shiftedPortal))) {
                return false;
            }
        }
        portal.move(dx, 0, dz);
        builder.addPiece(new EndersentSanctumPiece(portal.getGenDepth(), sanctum, facing, portal.getBoundingBox()));
        return true;
    }

    private static final RuleProcessor PURIFY_INFESTED_PROCESSOR = new RuleProcessor(List.of(
        new ProcessorRule(new BlockMatchTest(Blocks.INFESTED_STONE), AlwaysTrueTest.INSTANCE, Blocks.STONE.defaultBlockState()),
        new ProcessorRule(new BlockMatchTest(Blocks.INFESTED_COBBLESTONE), AlwaysTrueTest.INSTANCE, Blocks.COBBLESTONE.defaultBlockState()),
        new ProcessorRule(new BlockMatchTest(Blocks.INFESTED_STONE_BRICKS), AlwaysTrueTest.INSTANCE, Blocks.STONE_BRICKS.defaultBlockState()),
        new ProcessorRule(new BlockMatchTest(Blocks.INFESTED_MOSSY_STONE_BRICKS), AlwaysTrueTest.INSTANCE, Blocks.MOSSY_STONE_BRICKS.defaultBlockState()),
        new ProcessorRule(new BlockMatchTest(Blocks.INFESTED_CRACKED_STONE_BRICKS), AlwaysTrueTest.INSTANCE, Blocks.CRACKED_STONE_BRICKS.defaultBlockState()),
        new ProcessorRule(new BlockMatchTest(Blocks.INFESTED_CHISELED_STONE_BRICKS), AlwaysTrueTest.INSTANCE, Blocks.CHISELED_STONE_BRICKS.defaultBlockState()),
        new ProcessorRule(new BlockMatchTest(Blocks.INFESTED_DEEPSLATE), AlwaysTrueTest.INSTANCE, Blocks.DEEPSLATE.defaultBlockState())
    ));

    // The exported hallway runs along template X. These transforms keep it along the piece's local Z.
    static StructurePlaceSettings placementSettings(Direction facing) {
        var settings = new StructurePlaceSettings().setIgnoreEntities(true)
            .setKnownShape(true).setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
            .addProcessor(PURIFY_INFESTED_PROCESSOR);
        return switch (facing) {
            case SOUTH -> settings.setMirror(Mirror.LEFT_RIGHT).setRotation(Rotation.CLOCKWISE_90);
            case NORTH -> settings.setRotation(Rotation.COUNTERCLOCKWISE_90);
            case WEST -> settings.setMirror(Mirror.FRONT_BACK);
            case EAST -> settings;
            default -> throw new IllegalArgumentException("Expected a horizontal sanctum orientation");
        };
    }

    // Decorations from this chunk or an adjacent chunk may write after the stronghold piece.
    // On promotion, restore only the explicitly authored air in newly generated chunks.
    static void protectGeneratedInterior(ServerLevel level, LevelChunk chunk) {
        var references = chunk.getAllReferences();
        if (references.isEmpty()) return;
        for (var entry : references.entrySet()) {
            if (!(entry.getKey() instanceof StrongholdStructure)) continue;
            for (long reference : entry.getValue()) {
                var origin = ChunkPos.unpack(reference);
                var startChunk = origin.equals(chunk.getPos()) ? chunk
                    : level.getChunkSource().getChunk(origin.x(), origin.z(), ChunkStatus.STRUCTURE_STARTS, false);
                if (startChunk == null) continue;
                var start = startChunk.getStartForStructure(entry.getKey());
                if (start == null || start.getPieces().isEmpty()) continue;
                for (var piece : start.getPieces()) {
                    if (piece instanceof EndersentSanctumPiece sanctum && sanctum.getBoundingBox().intersects(
                        chunk.getPos().getMinBlockX(), chunk.getPos().getMinBlockZ(),
                        chunk.getPos().getMaxBlockX(), chunk.getPos().getMaxBlockZ())) {
                        sanctum.restoreTemplateAir(level, chunk);
                    }
                }
            }
        }
    }

    private void restoreTemplateAir(ServerLevel level, LevelChunk chunk) {
        var template = level.getStructureTemplateManager().get(TEMPLATE_ID).orElse(null);
        if (template == null || !template.getSize().equals(TEMPLATE_SIZE)) return;
        var pos = chunk.getPos();
        var area = new BoundingBox(pos.getMinBlockX(), boundingBox.minY(), pos.getMinBlockZ(),
            pos.getMaxBlockX(), boundingBox.maxY(), pos.getMaxBlockZ());
        var settings = placementSettings(getOrientation()).setBoundingBox(clippedToPiece(area));
        var origin = templateOrigin();
        restoreAir(chunk, template, origin, settings, Blocks.AIR);
        restoreAir(chunk, template, origin, settings, Blocks.CAVE_AIR);
    }

    private static void restoreAir(LevelChunk chunk, StructureTemplate template, BlockPos origin,
                                   StructurePlaceSettings settings, Block air) {
        for (var block : template.filterBlocks(origin, settings, air)) {
            if (!chunk.getBlockState(block.pos()).isAir() && chunk.getBlockEntity(block.pos()) == null) {
                chunk.setBlockState(block.pos(), block.state(), Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
            }
        }
    }

    private int pieceWidth() {
        return getOrientation().getAxis() == Direction.Axis.X ? boundingBox.getZSpan() : boundingBox.getXSpan();
    }

    private BlockPos templateOrigin() {
        return getWorldPos(pieceWidth() / 2 - WIDTH / 2, 0, 0);
    }

    private BoundingBox clippedToPiece(BoundingBox area) {
        return new BoundingBox(Math.max(area.minX(), boundingBox.minX()), Math.max(area.minY(), boundingBox.minY()),
            Math.max(area.minZ(), boundingBox.minZ()), Math.min(area.maxX(), boundingBox.maxX()),
            Math.min(area.maxY(), boundingBox.maxY()), Math.min(area.maxZ(), boundingBox.maxZ()));
    }

    private void placeFallbackRoom(WorldGenLevel level, BoundingBox chunkBox, int width, int center) {
        var bricks = net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState();
        var air = net.minecraft.world.level.block.Blocks.CAVE_AIR.defaultBlockState();
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < DEPTH; z++) {
                if (!chunkBox.isInside(getWorldPos(x, 0, z))) {
                    continue;
                }
                boolean wall = x == 0 || x == width - 1 || z == 0 || z == DEPTH - 1;
                for (int y = 0; y < HEIGHT; y++) {
                    boolean doorway = Math.abs(x - center) <= 1 && y >= 1 && y <= 3;
                    boolean solid = y == 0 || y == HEIGHT - 1 || wall && !doorway;
                    placeBlock(level, solid ? bricks : air, x, y, z, chunkBox);
                }
            }
        }
    }

    @Override
    public void postProcess(
        WorldGenLevel level,
        StructureManager structureManager,
        ChunkGenerator generator,
        RandomSource random,
        BoundingBox chunkBB,
        ChunkPos chunkPos,
        BlockPos referencePos
    ) {
        ServerLevel server = level.getLevel();
        var template = server.getStructureTemplateManager().get(TEMPLATE_ID).orElse(null);

        // Older saved pieces have a 25-block width. Center the template and clip it to their footprint.
        int width = pieceWidth();
        int center = width / 2;
        BlockPos templateOrigin = templateOrigin();
        var settings = placementSettings(getOrientation()).setBoundingBox(clippedToPiece(chunkBB));
        if (template != null && template.getSize().equals(TEMPLATE_SIZE)) {
            template.placeInWorld(level, templateOrigin, templateOrigin, settings, random, Block.UPDATE_CLIENTS);
        } else {
            placeFallbackRoom(level, chunkBB, width, center);
        }

        BlockPos centerPos = getWorldPos(center, 1, DEPTH / 2);

        // Spawn Endersent guardian once at the center chunk
        if (!spawnedGuardian && chunkBB.isInside(centerPos)) {
            spawnedGuardian = true;
            EndersentEntity boss = EndersentContent.ENDERSENT.create(server, EntitySpawnReason.STRUCTURE);
            if (boss != null) {
                boss.setPos(centerPos.getX() + 0.5, centerPos.getY(), centerPos.getZ() + 0.5);
                boss.setYRot(random.nextFloat() * 360.0F);
                boss.bindSanctum(centerPos, sanctumId, boundingBox);
                boss.bindPortalRoom(portalRoomBox);
                boss.finalizeSpawn(level, level.getCurrentDifficultyAt(centerPos), EntitySpawnReason.STRUCTURE, null);
                level.addFreshEntityWithPassengers(boss);
            }
        }
    }
}
