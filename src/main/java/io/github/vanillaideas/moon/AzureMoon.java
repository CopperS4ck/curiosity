package io.github.vanillaideas.moon;

import com.mojang.serialization.Codec;
import io.github.vanillaideas.VanillaIdeas;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.SimpleBlockFeature;
import net.minecraft.world.level.levelgen.Heightmap;

@SuppressWarnings("UnstableApiUsage")
public final class AzureMoon {
    private static final TagKey<Block> GROWTH = TagKey.create(Registries.BLOCK, VanillaIdeas.id("azure_moon_growth"));
    private static final AttachmentType<MobEffectInstance> LUCK =
        AttachmentRegistry.create(VanillaIdeas.id("azure_moon_luck"));
    private static final AttachmentType<Boolean> SURFACE_SQUID =
        AttachmentRegistry.createPersistent(VanillaIdeas.id("azure_surface_squid"), Codec.BOOL);
    private static final AttachmentType<Boolean> TRIAL_MOB =
        AttachmentRegistry.createPersistent(VanillaIdeas.id("azure_trial_mob"), Codec.BOOL);
    private static final int BUFF_TICKS = 55;

    private AzureMoon() {}

    public static int tamingRoll(Mob pet, int rolled) {
        return rolled == 1 && active(pet.level()) ? 0 : rolled;
    }

    public static boolean active(Level level) {
        return level instanceof ServerLevel server && BloodMoon.moon(server) == BloodMoon.Moon.AZURE_MOON;
    }

    public static boolean ordinaryEnemy(Mob mob) {
        return isPotentialEnemy(mob) && !exemptFromTruce(mob);
    }

    public static boolean isPotentialEnemy(Mob mob) {
        return mob instanceof Enemy || mob.getType().getCategory() == MobCategory.MONSTER;
    }

    public static boolean exemptFromTruce(Mob mob) {
        return isBoss(mob.getType()) || mob.hasAttached(TRIAL_MOB)
            || mob instanceof Raider raider && raider.hasActiveRaid();
    }

    public static void markTrialMob(Mob mob) {
        mob.setAttached(TRIAL_MOB, true);
    }

    public static boolean isBoss(EntityType<?> type) {
        return type.builtInRegistryHolder().is(ConventionalEntityTypeTags.BOSSES);
    }

    public static boolean suppressSpawner(Level level, EntityType<?> type) {
        return type.getCategory() == MobCategory.MONSTER && active(level) && !isBoss(type);
    }

    static void refreshPlayers(ServerLevel level) {
        for (var player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) {
                continue;
            }
            var granted = grant(player, MobEffects.LUCK);
            if (granted != null) {
                player.setAttached(LUCK, granted);
            }
            var pos = player.blockPosition();
            if (pos.getY() >= level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ())
                && level.canSeeSky(pos)) {
                grant(player, MobEffects.REGENERATION);
            }
        }
    }

    private static MobEffectInstance grant(Player player, Holder<MobEffect> effect) {
        var existing = player.getEffect(effect);
        if (existing != null && (existing.getAmplifier() > 0 || existing.getDuration() > 5
            || !existing.isAmbient() || existing.isVisible() || existing.showIcon())) {
            return null;
        }
        player.addEffect(new MobEffectInstance(effect, BUFF_TICKS, 0, true, false, false));
        return player.getEffect(effect);
    }

    public static boolean hasFishingLuck(Player player) {
        var effect = player.getEffect(MobEffects.LUCK);
        return effect != null && effect == player.getAttached(LUCK) && effect.getAmplifier() == 0
            && effect.isAmbient() && !effect.isVisible() && !effect.showIcon();
    }

    public static void markSurfaceSquid(Mob mob) {
        mob.setAttached(SURFACE_SQUID, true);
    }

    public static boolean isSurfaceSquid(Mob mob) {
        return mob.getType() == net.minecraft.world.entity.EntityTypes.GLOW_SQUID && mob.hasAttached(SURFACE_SQUID);
    }

    public static void afterRandomTick(ServerLevel level, BlockPos pos, BlockState before, RandomSource random) {
        if (before.is(GROWTH)) {
            var current = level.getBlockState(pos);
            if (current.is(before.getBlock()) && current.isRandomlyTicking()) {
                current.randomTick(level, pos, random);
            }
        } else if (before.is(Blocks.GRASS_BLOCK) && random.nextInt(1400) == 0) {
            bloom(level, pos, random);
        }
    }

    private static void bloom(ServerLevel level, BlockPos ground, RandomSource random) {
        var pos = ground.above();
        if (!level.getBlockState(ground).is(Blocks.GRASS_BLOCK) || !level.isInsideBuildHeight(pos)
            || !level.isEmptyBlock(pos) || !level.canSeeSky(pos)) {
            return;
        }
        var features = level.getBiome(pos).value().getGenerationSettings().getBoneMealFeatures();
        if (features.isEmpty()) {
            return;
        }
        if (features.get(random.nextInt(features.size())) instanceof SimpleBlockFeature simple) {
            var flower = simple.toPlace().value().getState(level, random, pos);
            if ((flower.is(BlockTags.SMALL_FLOWERS) || flower.is(Blocks.PINK_PETALS) || flower.is(Blocks.WILDFLOWERS))
                && BuiltInRegistries.BLOCK.getKey(flower.getBlock()).getNamespace().equals("minecraft") && flower.canSurvive(level, pos)) {
                level.setBlockAndUpdate(pos, flower);
                if (simple.scheduleTick()) {
                    level.scheduleTick(pos, flower.getBlock(), 1);
                }
            }
        }
    }

    public static List<ItemStack> bonusHarvest(BlockState state, ServerLevel level, List<ItemStack> drops) {
        if (drops.isEmpty()) {
            return drops;
        }
        Item harvest = matureHarvest(state);
        if (harvest == null || level.getRandom().nextFloat() >= 0.25F) {
            return drops;
        }
        for (var drop : drops) {
            if (drop.is(harvest)) {
                var result = new ArrayList<>(drops);
                result.add(drop.copyWithCount(1));
                return result;
            }
        }
        return drops;
    }

    private static Item matureHarvest(BlockState state) {
        if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) {
            return crop == Blocks.WHEAT ? Items.WHEAT : crop == Blocks.BEETROOTS ? Items.BEETROOT : crop.asItem();
        }
        if (state.is(Blocks.SWEET_BERRY_BUSH) && state.getValue(SweetBerryBushBlock.AGE) == 3) {
            return Items.SWEET_BERRIES;
        }
        if (state.is(Blocks.NETHER_WART) && state.getValue(NetherWartBlock.AGE) == 3) {
            return Items.NETHER_WART;
        }
        if (state.is(Blocks.COCOA) && state.getValue(CocoaBlock.AGE) == 2) {
            return Items.COCOA_BEANS;
        }
        return null;
    }
}
