package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.mimic.StoneMimic;
import io.github.vanillaideas.mimic.StoneMimics;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.FallingBlockRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

final class StoneMimicRenderer extends EntityRenderer<StoneMimic, StoneMimicRenderer.State> {
    private final Map<MaterialKey, TextureAtlasSprite[]> materials = new HashMap<>();
    private final ArrayList<BlockStateModelPart> parts = new ArrayList<>();
    private final RandomSource random = RandomSource.create();
    private BlockStateModelSet cachedModels;
    private BlockState lastKeyState;
    private long lastKeySeed;
    private TextureAtlasSprite[] lastSprites;
    private record MaterialKey(BlockState state, long seed) {}
    private static final Direction[] FACES = Direction.values();
    private static final Identifier EYES = VanillaIdeas.id("textures/entity/stone_mimic_eyes.png");
    private static final Identifier OVERLAY = VanillaIdeas.id("textures/entity/stone_mimic_overlay.png");
    private static final float PLANT_PHASE = (float) StoneMimic.PLANT_TICK / StoneMimic.REVEAL_TICKS;
    private static final float OVL_W = 32F;
    private static final float OVL_H = 64F;

    private StoneMimicRenderer(EntityRendererProvider.Context ctx) { super(ctx); }

    static void register() {
        VanillaIdeasClient.registerEntityRenderer(StoneMimics.TYPE, StoneMimicRenderer::new);
        StoneMimicAudio.register();
    }

    @Override public State createRenderState() { return new State(); }

    @Override
    public boolean shouldRender(StoneMimic mimic, Frustum frustum, double x, double y, double z, float tick) {
        return (mimic.mode() != StoneMimic.HIDDEN || mimic.eyesOpen() || mimic.eyeBlink(tick) > 0.02F)
            && super.shouldRender(mimic, frustum, x, y, z, tick);
    }

    @Override protected float getShadowRadius(State state) {
        return state.mode == StoneMimic.HIDDEN ? 0F : 0.62F * state.open;
    }

    @Override
    public void extractRenderState(StoneMimic mob, State state, float tick) {
        super.extractRenderState(mob, state, tick);
        state.mode = mob.mode();
        float phase = Math.clamp(mob.phaseAge(tick) / StoneMimic.REVEAL_TICKS, 0F, 1F);
        state.morph = switch (state.mode) {
            case StoneMimic.HIDDEN -> 0F;
            case StoneMimic.OPENING -> phase;
            case StoneMimic.CLOSING -> 1F - phase;
            default -> 1F;
        };
        state.open = smooth(state.morph);
        var level = (ClientLevel) mob.level();
        var normal = mob.face();
        float wallYaw = normal.toYRot();
        state.yaw = -Mth.rotLerp(state.open, wallYaw, mob.displayYaw(tick));
        state.eyeBlink = mob.eyeBlink(tick);
        state.faceShade = level.cardinalLighting().byFace(normal);

        if (state.mode == StoneMimic.HIDDEN) {
            var wall = mob.sourcePosition();
            state.eyeOffset = (float) ((wall.getX() + 0.5 - state.x) * normal.getStepX()
                + (wall.getZ() + 0.5 - state.z) * normal.getStepZ() + 0.5018);
            state.eyeY = (float) (wall.getY() - state.y + 0.53);
            return;
        }

        state.roll = smooth(mob.rollBlend(tick));
        state.spin = mob.rollAngle(tick);
        // Only populate MovingBlockRenderState while the disguise cube is visible
        if (state.morph < 0.36F) {
            var pos = mob.blockPosition();
            var moving = state.movingBlockRenderState;
            moving.blockPos = pos;
            moving.randomSeedPos = mob.sourcePosition();
            moving.blockState = mob.rock();
            moving.biome = level.getBiome(pos);
            moving.cardinalLighting = level.cardinalLighting();
            moving.lightEngine = level.getLightEngine();
        }
        if (state.morph > 0.16F) {
            var models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
            if (cachedModels != models) {
                materials.clear();
                cachedModels = models;
                lastKeyState = null;
                lastSprites = null;
            }
            var rock = mob.rock();
            long seed = rock.getSeed(mob.sourcePosition());
            if (rock == lastKeyState && seed == lastKeySeed && lastSprites != null) {
                state.sprites = lastSprites;
            } else {
                var key = new MaterialKey(rock, seed);
                state.sprites = materials.get(key);
                if (state.sprites == null) {
                    if (materials.size() >= 128) materials.clear();
                    state.sprites = resolveSprites(key);
                    materials.put(key, state.sprites);
                }
                lastKeyState = rock;
                lastKeySeed = seed;
                lastSprites = state.sprites;
            }
        }
        state.hitSide = mob.hitSide();
        state.stride = mob.walkAnimation.position(tick) * 0.92F;
        state.moving = mob.walkAnimation.speed(tick);
        state.eyeSide = mob.eyeSide(tick);
        state.attack = attackCurve(mob.strikeAge(tick) / 16F);
        state.hurt = mob.hurtTime <= 0 ? 0F : Math.max(0F, (mob.hurtTime - tick) / 10F);
        state.death = smooth((mob.deathTime + tick) / 20F);
    }

    private TextureAtlasSprite[] resolveSprites(MaterialKey key) {
        var model = cachedModels.get(key.state);
        parts.clear();
        random.setSeed(key.seed);
        model.collectParts(random, parts);
        var sprites = new TextureAtlasSprite[FACES.length];
        for (Direction face : FACES) {
            var sprite = model.particleMaterial().sprite();
            for (var part : parts) {
                var quads = part.getQuads(face);
                if (!quads.isEmpty()) {
                    sprite = quads.getFirst().materialInfo().sprite();
                    break;
                }
            }
            sprites[face.ordinal()] = sprite;
        }
        parts.clear();
        return sprites;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        pose.pushPose();
        pose.rotateDegrees(Axis.YP, state.yaw);
        if (state.mode == StoneMimic.HIDDEN) {
            int wallTint = ARGB.colorFromFloat(1F, state.faceShade, state.faceShade, state.faceShade);
            eyes(pose, collector, state, 0F, state.eyeY, state.eyeOffset, 0.375F, state.eyeBlink, 0F, 1F, wallTint);
        } else {
            drawBody(pose, collector, state);
        }
        pose.popPose();
        if (state.mode != StoneMimic.HIDDEN) super.submit(state, pose, collector, camera);
    }

    private static void drawBody(PoseStack pose, SubmitNodeCollector collector, State state) {
        boolean opening = state.mode == StoneMimic.OPENING;
        boolean closing = state.mode == StoneMimic.CLOSING;
        boolean transitioning = opening || closing;
        // Unified 0..1 morph timeline: 0 = disguise cube in wall, 1 = full 4-pillar stance
        float morph = state.morph;

        // 1. Lurch out of wall -> rise into central monolith -> outer slabs slide outward (video 01:09-01:12 & 01:30-01:33)
        float emergeProgress = smooth(morph / 0.30F);
        float wallTremor = opening && morph < 0.22F ? Mth.sin(morph * 68F) * 0.019F * (1F - morph / 0.22F) : 0F;
        float plantImpact = opening ? bell(morph, PLANT_PHASE - 0.06F, PLANT_PHASE + 0.18F) : 0F;
        float plantDip = -0.11F * plantImpact;
        float hurtJolt = state.hurt > 0F ? Mth.sin(state.hurt * 24F) * 0.025F * state.hurt : 0F;

        pose.pushPose();
        pose.translate(wallTremor + hurtJolt, -0.34F * state.death + plantDip, -1.12F * (1F - emergeProgress));
        pose.rotateDegrees(Axis.ZP, state.death * 74F + state.hurt * state.hitSide * 4.5F);
        pose.rotateDegrees(Axis.XP, plantImpact * 4.5F);

        float speed = Math.min(1F, state.moving * 1.8F) * smooth((morph - 0.70F) / 0.30F);
        float walkCycle = Mth.sin(state.stride) * speed;
        float idleWeight = (1F - speed) * (state.mode == StoneMimic.ACTIVE ? 1F : 0F);
        // Subtle vertical bob synced to the X-scissors stride
        float strideBob = 0.052F * walkCycle * walkCycle
            + 0.014F * Mth.sin(state.ageInTicks * 0.072F) * idleWeight;

        // Disguise cube fades out cleanly right as the central monolith grows up out of it
        if (morph < 0.36F) {
            float blockScale = 1F - smooth(Math.clamp((morph - 0.16F) / 0.20F, 0F, 1F));
            if (blockScale > 0.01F) {
                cube(pose, collector, state, 0F, 0F, 0F, 1F, Mth.lerp(1F - blockScale, 1F, 0.35F), 1F);
            }
        }

        if (morph > 0.16F && state.sprites != null) {
            float height = 43F / 16F;
            float width = 6F / 16F;
            float depth = 10F / 16F;
            float hip = height * 0.5F;
            float roll = state.roll * (1F - state.death) * (transitioning ? 0F : 1F);

            // Stage A (0.16..0.58): central monolith rises smoothly from 1-block height (0.37) to full 43px height (1.0)
            float riseT = smooth((morph - 0.16F) / 0.42F);
            float scaleY = Mth.lerp(riseT, 0.37F, 1F);
            float scaleXZ = Mth.lerp(smooth(Math.clamp((morph - 0.16F) / 0.24F, 0F, 1F)), 0.88F, 1F);

            // Stage B (0.54..0.88): outer slabs slide sideways out of the central monolith (and retract first when closing)
            float wingSlide = smooth(Math.clamp((morph - 0.54F) / 0.34F, 0F, 1F));
            float wingOvershoot = opening ? bell(morph, 0.64F, 0.92F) * 0.032F : 0F;

            for (int side = -1; side <= 1; side += 2) {
                for (int column = 0; column < 2; column++) {
                    boolean inner = column == 0;
                    if (!inner && wingSlide <= 0.01F) continue;

                    // Paired X-scissors stride: (left-outer + right-inner) vs (right-outer + left-inner)
                    float step = (side > 0) == inner ? walkCycle : -walkCycle;
                    float heavyLift = Math.max(0F, step);
                    float idleShift = Mth.sin(state.ageInTicks * 0.068F + (inner ? 0F : 1.1F)) * 0.014F * idleWeight;
                    float deathScatter = state.death * (inner ? 12F : 28F) * side;

                    // Tight monolithic slab proportions from video (4 columns = ~1.5 blocks wide total)
                    float standX = side * (inner ? 0.19F : Mth.lerp(wingSlide, 0.20F, 0.565F + wingOvershoot));
                    float wheelX = side * (inner ? 0.105F : 0.275F);
                    float x = Mth.lerp(roll, standX, wheelX);

                    // Fade through neutral as the mimic reverses direction.
                    float swing = step * (smooth(state.eyeSide) * 2F - 1F) * (inner ? 21F : 24F)
                        - state.attack * (inner ? 26F : 13F);

                    // Even 8-spoke star wheel (every 45 deg: -67.5, -22.5, +22.5, +67.5) like video 01:13
                    float wheelSpoke = side * (inner ? 22.5F : 67.5F);

                    pose.pushPose();
                    float pillarScaleX = Mth.lerp(roll, scaleXZ, 0.84F);
                    float pillarScaleY = Mth.lerp(roll, inner ? scaleY : Mth.lerp(wingSlide, 0.92F, 1F), 0.86F);
                    float pillarScaleZ = Mth.lerp(roll, scaleXZ, 0.84F);
                    float yPos = Mth.lerp(roll, (0.13F * heavyLift * heavyLift + strideBob + idleShift) * riseT, 0.10F);

                    pose.translate(x, yPos, 0F);
                    pose.scale(pillarScaleX, pillarScaleY, pillarScaleZ);
                    // Pivot near upper hip during walk/attack, and exact center during wheel roll
                    float pivotY = Mth.lerp(roll, height * 0.80F, hip);
                    pose.translate(0F, pivotY, 0F);
                    pose.rotateDegrees(Axis.XP, Mth.lerp(roll, swing, wheelSpoke) + state.spin);
                    pose.rotateDegrees(Axis.ZP,
                        deathScatter
                        + (side == state.hitSide ? 13F * state.hurt * (inner ? 0.6F : 1F) : 0F)
                        + walkCycle * side * 2.8F * (1F - roll)
                        + (inner ? 0F : -side * (1F - wingSlide) * 7F));
                    pose.translate(0F, -pivotY, 0F);

                    pillar(pose, collector, state, width, height, depth, inner, side > 0);

                    if (inner && morph > 0.34F) {
                        float eyeOpen = smooth(Math.clamp((morph - 0.34F) / 0.24F, 0F, 1F)) * (1F - roll);
                        float u = side < 0 ? 0F : 0.5F;
                        eyes(pose, collector, state, side * 0.03F, 1.92F, depth / 2F + 0.0028F,
                            0.1875F, state.eyeSide * eyeOpen, u, u + 0.5F, -1);
                        pose.rotateDegrees(Axis.YP, 180F);
                        eyes(pose, collector, state, -side * 0.03F, 1.92F, depth / 2F + 0.0028F,
                            0.1875F, (1F - state.eyeSide) * eyeOpen, 0.5F - u, 1F - u, -1);
                    }
                    pose.popPose();
                }
            }
        }
        pose.popPose();
    }

    /** Batches all 6 faces of a stone pillar into 1 base block-material pass + 1 carved stone overlay pass. */
    private static void pillar(PoseStack pose, SubmitNodeCollector collector, State state,
                               float width, float height, float depth, boolean inner, boolean mirror) {
        TextureAtlasSprite[] sprites = state.sprites;
        int light = state.lightCoords;
        int color = state.hurt > 0F ? 0xFFFFB8B8 : -1;
        float hw = width * 0.5F;
        float hd = depth * 0.5F;

        // Each front + side wraps exactly one block (6 + 10 pixels).
        // The two left columns meet at U=1/0. Mirror the whole strip on the right.
        float front = inner ? 0F : depth;
        float flank = inner ? width : 0F;
        float frontStart = mirror ? front + width : front;
        float flankStart = mirror ? flank + depth : flank;
        float frontSpan = mirror ? -width : width;
        float flankSpan = mirror ? -depth : depth;

        // Pass 1: native block material from disguised block (stone, deepslate, ore, resource pack)
        collector.submitCustomGeometry(pose, RenderTypes.entityCutout(sprites[0].atlasLocation()), (matrix, out) -> {
            emitVerticalStrip(matrix, out, sprites[Direction.SOUTH.ordinal()], frontStart, frontSpan, height, color, light,
                -hw, hd, hw, hd, 0F, 0F, 1F);
            emitVerticalStrip(matrix, out, sprites[Direction.NORTH.ordinal()], frontStart, frontSpan, height, color, light,
                hw, -hd, -hw, -hd, 0F, 0F, -1F);
            emitVerticalStrip(matrix, out, sprites[Direction.EAST.ordinal()], flankStart, flankSpan, height, color, light,
                hw, hd, hw, -hd, 1F, 0F, 0F);
            emitVerticalStrip(matrix, out, sprites[Direction.WEST.ordinal()], flankStart, flankSpan, height, color, light,
                -hw, -hd, -hw, hd, -1F, 0F, 0F);
            emitCap(matrix, out, sprites[Direction.UP.ordinal()], frontStart, frontSpan, depth, height, color, light, true);
            emitCap(matrix, out, sprites[Direction.DOWN.ordinal()], frontStart, frontSpan, depth, 0F, color, light, false);
        });

        // Pass 2: carved stone architectural overlay (seams, bevels, chiseled bottom rune motifs)
        float eps = 0.0014F;
        float ohw = hw + eps;
        float ohd = hd + eps;
        float base = inner ? 16F : 0F;
        float fu0 = (base + (mirror ? 6F : 0F)) / OVL_W;
        float fu1 = (base + (mirror ? 0F : 6F)) / OVL_W;
        float su0 = (base + (mirror ? 6F : 16F)) / OVL_W;
        float su1 = (base + (mirror ? 16F : 6F)) / OVL_W;
        float vTop = 0F;
        float vBot = 43F / OVL_H;
        float cu0 = (inner ? 8F : 0F) / OVL_W;
        float cu1 = (inner ? 14F : 6F) / OVL_W;
        float cv0 = 44F / OVL_H;
        float cv1 = 54F / OVL_H;

        collector.submitCustomGeometry(pose, RenderTypes.entityTranslucent(OVERLAY), (matrix, out) -> {
            // SOUTH (+Z)
            emitOverlayQuad(matrix, out, -ohw, 0F, ohd, ohw, height, ohd, fu0, vTop, fu1, vBot, color, light, 0F, 0F, 1F);
            // NORTH (-Z)
            emitOverlayQuad(matrix, out, ohw, 0F, -ohd, -ohw, height, -ohd, fu0, vTop, fu1, vBot, color, light, 0F, 0F, -1F);
            // EAST (+X)
            emitOverlayQuad(matrix, out, ohw, 0F, ohd, ohw, height, -ohd, su0, vTop, su1, vBot, color, light, 1F, 0F, 0F);
            // WEST (-X)
            emitOverlayQuad(matrix, out, -ohw, 0F, -ohd, -ohw, height, ohd, su0, vTop, su1, vBot, color, light, -1F, 0F, 0F);
            // UP (+Y)
            float yTop = height + eps;
            out.addVertex(matrix, -ohw, yTop, ohd).setColor(color).setUv(cu0, cv1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, 1F, 0F);
            out.addVertex(matrix, ohw, yTop, ohd).setColor(color).setUv(cu1, cv1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, 1F, 0F);
            out.addVertex(matrix, ohw, yTop, -ohd).setColor(color).setUv(cu1, cv0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, 1F, 0F);
            out.addVertex(matrix, -ohw, yTop, -ohd).setColor(color).setUv(cu0, cv0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, 1F, 0F);
            // DOWN (-Y)
            float yBot = -eps;
            out.addVertex(matrix, -ohw, yBot, -ohd).setColor(color).setUv(cu0, cv1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, -1F, 0F);
            out.addVertex(matrix, ohw, yBot, -ohd).setColor(color).setUv(cu1, cv1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, -1F, 0F);
            out.addVertex(matrix, ohw, yBot, ohd).setColor(color).setUv(cu1, cv0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, -1F, 0F);
            out.addVertex(matrix, -ohw, yBot, ohd).setColor(color).setUv(cu0, cv0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, -1F, 0F);
        });
    }

    private static void emitOverlayQuad(
        PoseStack.Pose matrix,
        VertexConsumer out,
        float x0, float y0, float z0,
        float x1, float y1, float z1,
        float u0, float vTop, float u1, float vBot,
        int color, int light,
        float nx, float ny, float nz
    ) {
        out.addVertex(matrix, x0, y0, z0).setColor(color).setUv(u0, vBot)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, nx, ny, nz);
        out.addVertex(matrix, x1, y0, z1).setColor(color).setUv(u1, vBot)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, nx, ny, nz);
        out.addVertex(matrix, x1, y1, z1).setColor(color).setUv(u1, vTop)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, nx, ny, nz);
        out.addVertex(matrix, x0, y1, z0).setColor(color).setUv(u0, vTop)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, nx, ny, nz);
    }

    private static void emitVerticalStrip(
        PoseStack.Pose matrix,
        VertexConsumer out,
        TextureAtlasSprite sprite,
        float start,
        float faceWidth,
        float height,
        int color,
        int light,
        float x0,
        float z0,
        float x1,
        float z1,
        float nx,
        float ny,
        float nz
    ) {
        float u0 = sprite.getU(start);
        float u1 = sprite.getU(start + faceWidth);
        for (float y = 0F; y < height; y += 1F) {
            float top = Math.min(height, y + 1F);
            float v0 = sprite.getV(1F - (top - y));
            float v1 = sprite.getV1();
            out.addVertex(matrix, x0, y, z0).setColor(color).setUv(u0, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, nx, ny, nz);
            out.addVertex(matrix, x1, y, z1).setColor(color).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, nx, ny, nz);
            out.addVertex(matrix, x1, top, z1).setColor(color).setUv(u1, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, nx, ny, nz);
            out.addVertex(matrix, x0, top, z0).setColor(color).setUv(u0, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, nx, ny, nz);
        }
    }

    private static void emitCap(
        PoseStack.Pose matrix,
        VertexConsumer out,
        TextureAtlasSprite sprite,
        float startU,
        float width,
        float depth,
        float y,
        int color,
        int light,
        boolean up
    ) {
        float hw = Math.abs(width) * 0.5F;
        float hd = depth * 0.5F;
        float u0 = sprite.getU(startU);
        float u1 = sprite.getU(startU + width);
        float v0 = sprite.getV(1F - depth);
        float v1 = sprite.getV1();
        if (up) {
            out.addVertex(matrix, -hw, y, hd).setColor(color).setUv(u0, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, 1F, 0F);
            out.addVertex(matrix, hw, y, hd).setColor(color).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, 1F, 0F);
            out.addVertex(matrix, hw, y, -hd).setColor(color).setUv(u1, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, 1F, 0F);
            out.addVertex(matrix, -hw, y, -hd).setColor(color).setUv(u0, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, 1F, 0F);
        } else {
            out.addVertex(matrix, -hw, y, -hd).setColor(color).setUv(u0, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, -1F, 0F);
            out.addVertex(matrix, hw, y, -hd).setColor(color).setUv(u1, v1)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, -1F, 0F);
            out.addVertex(matrix, hw, y, hd).setColor(color).setUv(u1, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, -1F, 0F);
            out.addVertex(matrix, -hw, y, hd).setColor(color).setUv(u0, v0)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(matrix, 0F, -1F, 0F);
        }
    }

    private static void cube(PoseStack pose, SubmitNodeCollector collector, State state,
                             float x, float y, float z, float width, float height, float depth) {
        pose.pushPose();
        pose.translate(x - width / 2F, y, z - depth / 2F);
        pose.scale(width, height, depth);
        collector.submitMovingBlock(pose, state.movingBlockRenderState, state.outlineColor);
        pose.popPose();
    }

    private static void eyes(PoseStack matrices, SubmitNodeCollector collector, State state,
                             float x, float y, float z, float halfWidth, float openness, float u0, float u1, int tint) {
        if (openness <= 0.03F) return;
        int light = state.lightCoords;
        float halfHeight = 0.125F * smooth(openness);
        collector.submitCustomGeometry(matrices, RenderTypes.entityTranslucent(EYES), (pose, consumer) -> {
            consumer.addVertex(pose, x - halfWidth, y - halfHeight, z).setColor(tint).setUv(u0, 1F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
            consumer.addVertex(pose, x + halfWidth, y - halfHeight, z).setColor(tint).setUv(u1, 1F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
            consumer.addVertex(pose, x + halfWidth, y + halfHeight, z).setColor(tint).setUv(u1, 0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
            consumer.addVertex(pose, x - halfWidth, y + halfHeight, z).setColor(tint).setUv(u0, 0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 0, 1);
        });
    }

    /** Crisp melee curve: brief pullback anticipation -> explosive lunge -> heavy recovery. */
    private static float attackCurve(float t) {
        if (t <= 0F || t >= 1F) return 0F;
        if (t < 0.25F) return -0.28F * smooth(t / 0.25F);
        if (t < 0.50F) return Mth.lerp(smooth((t - 0.25F) / 0.25F), -0.28F, 1.15F);
        return 1.15F * (1F - smooth((t - 0.50F) / 0.50F));
    }

    private static float bell(float value, float start, float end) {
        if (value <= start || value >= end) return 0F;
        float pulse = Mth.sin(((value - start) / (end - start)) * Mth.PI);
        return pulse * pulse;
    }

    private static float smooth(float input) {
        float t = Math.clamp(input, 0F, 1F);
        return t * t * t * (t * (t * 6F - 15F) + 10F);
    }

    static final class State extends FallingBlockRenderState {
        TextureAtlasSprite[] sprites;
        int hitSide;
        byte mode;
        float yaw, open, stride, moving, attack, hurt, death, eyeOffset, eyeY, eyeSide, eyeBlink, faceShade, roll, spin, morph;
    }
}
