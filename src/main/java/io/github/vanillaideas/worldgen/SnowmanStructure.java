package io.github.vanillaideas.worldgen;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import com.mojang.serialization.MapCodec;
import io.github.vanillaideas.VanillaIdeas;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

public final class SnowmanStructure extends Structure {
    private static final MapCodec<SnowmanStructure> CODEC = simpleCodec(SnowmanStructure::new);
    private static final StructureType<SnowmanStructure> TYPE = () -> CODEC;
    private static final StructurePieceType PIECE = (StructurePieceType.ContextlessType) Piece::new;
    private static final int[] VILLAGE_PATCH_OFFSETS = {1, 8};
    public static final ResourceKey<Structure> SNOWY_VILLAGE = ResourceKey.create(Registries.STRUCTURE,
        Identifier.withDefaultNamespace("village_snowy"));

    private SnowmanStructure(StructureSettings settings) {
        super(settings);
    }

    public static void register() {
        Registry.register(BuiltInRegistries.STRUCTURE_TYPE, VanillaIdeas.id("snowman"), TYPE);
        Registry.register(BuiltInRegistries.STRUCTURE_PIECE, VanillaIdeas.id("snowman"), PIECE);
    }

    public static void attach(StructureManager manager, net.minecraft.core.HolderGetter.Provider registries,
                              net.minecraft.world.level.chunk.ChunkAccess chunk, Structure village) {
        if (!IdeasConfig.enabled(Feature.SNOWMAN)) return;
        var registry = registries.lookupOrThrow(Registries.STRUCTURE);
        var snowman = registry.get(net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, VanillaIdeas.id("snowman")));
        if (snowman.isEmpty()) return;
        var start = manager.getStartForStructure(village, chunk);
        if (start == null || start.getPieces().isEmpty()) return;
        // Prefer a free patch next to the square, then try the eight neighbouring chunks.
        BoundingBox best = null;
        int highest = -1;
        for (int ring = 0; ring <= 1; ring++) {
            for (int cx = -ring; cx <= ring; cx++) {
                for (int cz = -ring; cz <= ring; cz++) {
                    if (Math.max(Math.abs(cx), Math.abs(cz)) != ring) continue;
                    int x = chunk.getPos().getMinBlockX() + cx * 16;
                    int z = chunk.getPos().getMinBlockZ() + cz * 16;
                    for (int dx : VILLAGE_PATCH_OFFSETS) for (int dz : VILLAGE_PATCH_OFFSETS) {
                        int free = 0;
                        for (var part : start.getPieces()) {
                            if (part.getBoundingBox().intersects(x+dx,z+dz,x+dx+6,z+dz+6)) free--;
                        }
                        int score = 1000 + free * 10 - ring;
                        if (score > highest) {
                            highest = score;
                            best = new BoundingBox(x+dx,chunk.getMinY(),z+dz,x+dx+6,chunk.getMaxY(),z+dz+6);
                        }
                    }
                }
            }
            if (highest >= 999) break;
        }
        if (best == null) return;
        var type = snowman.get().value();
        var pieces = new net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer(java.util.List.of(new Piece(best)));
        manager.setStartForStructure(type, new net.minecraft.world.level.levelgen.structure.StructureStart(
            type, chunk.getPos(), 0, pieces), chunk);
    }
    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (!IdeasConfig.enabled(Feature.SNOWMAN)) return Optional.empty();
        // Keep the entire footprint inside the candidate chunk.
        return onTopOfChunkCenter(context, Heightmap.Types.WORLD_SURFACE_WG, pieces -> {
            int x = context.chunkPos().getMinBlockX() + 4;
            int z = context.chunkPos().getMinBlockZ() + 4;
            // Resolve the surface after terrain and village decoration, including raised modded terrain.
            pieces.addPiece(new Piece(new BoundingBox(x, context.heightAccessor().getMinY(), z,
                x + 8, context.heightAccessor().getMaxY(), z + 8)));
        });
    }

    @Override
    public StructureType<?> type() {
        return TYPE;
    }

    private static final class Piece extends StructurePiece {
        private static final int[] OFFSETS = {3, 2, 4, 1, 5};

        private Piece(BoundingBox box) {
            super(PIECE, 0, box);
        }

        private Piece(CompoundTag tag) {
            super(PIECE, tag);
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {}

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                                RandomSource random, BoundingBox chunkBox, ChunkPos chunk, BlockPos pivot) {
            for (int dx : OFFSETS) {
                for (int dz : OFFSETS) {
                    if (tryPlace(level, boundingBox.minX() + dx, boundingBox.minZ() + dz)) return;
                }
            }
        }

        private boolean tryPlace(WorldGenLevel level, int x, int z) {
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos body = new BlockPos(x, y, z);
            if (level.getBlockState(body.below()).is(Blocks.SNOW)) body = body.below();
            BlockPos pumpkin = body.west();
            if (body.getY() < boundingBox.minY() || body.getY() + 1 > boundingBox.maxY()
                || !naturalGround(level, body) || !naturalGround(level, pumpkin)
                || !open(level, body) || !open(level, body.above()) || !open(level, pumpkin)
                || !open(level, body.south()) || !open(level, body.south().above())) return false;

            var snow = Blocks.SNOW_BLOCK.defaultBlockState();
            var button = Blocks.SPRUCE_BUTTON.defaultBlockState()
                .setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
            level.setBlock(body, snow, Block.UPDATE_CLIENTS);
            level.setBlock(body.above(), snow, Block.UPDATE_CLIENTS);
            level.setBlock(body.south(), button, Block.UPDATE_CLIENTS);
            level.setBlock(body.south().above(), button, Block.UPDATE_CLIENTS);
            level.setBlock(pumpkin, Blocks.CARVED_PUMPKIN.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), Block.UPDATE_CLIENTS);
            return true;
        }

        private static boolean open(WorldGenLevel level, BlockPos pos) {
            var block = level.getBlockState(pos);
            return block.canBeReplaced() && block.getFluidState().isEmpty();
        }

        private static boolean naturalGround(WorldGenLevel level, BlockPos pos) {
            var ground = level.getBlockState(pos.below());
            return ground.is(BlockTags.DIRT) || ground.is(BlockTags.BASE_STONE_OVERWORLD)
                || ground.is(Blocks.SNOW_BLOCK) || ground.is(Blocks.GRAVEL) || ground.is(Blocks.DIRT_PATH);
        }
    }
}


