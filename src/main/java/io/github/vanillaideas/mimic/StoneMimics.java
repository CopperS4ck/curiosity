package io.github.vanillaideas.mimic;

import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.Commands;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

public final class StoneMimics {
    private static final ResourceKey<EntityType<?>> KEY = ResourceKey.create(Registries.ENTITY_TYPE, VanillaIdeas.id("stone_mimic"));
    public static final EntityType<StoneMimic> TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
        EntityType.Builder.<StoneMimic>of(StoneMimic::new, MobCategory.MONSTER).sized(0.98F, 2.85F)
            .clientTrackingRange(5).updateInterval(3).build(KEY));
    public static final Item HIDE = VanillaIdeas.registerItem("mimic_hide", MimicPassages.HideItem::new);
    public static final Item EGG = VanillaIdeas.registerItem("stone_mimic_spawn_egg", p -> new SpawnEggItem(p.spawns(TYPE)));
    public static final TagKey<Block> ROCK = TagKey.create(Registries.BLOCK, VanillaIdeas.id("mimic_rocks"));
    public static final TagKey<Block> ORE = TagKey.create(Registries.BLOCK, VanillaIdeas.id("mimic_ores"));
    public static final SoundEvent BREATH = sound("breath");
    public static final SoundEvent REVEAL = sound("reveal");
    public static final SoundEvent ROLL = sound("roll");
    public static final SoundEvent CLANG = sound("clang");
    public static final SoundEvent BURROW = sound("burrow");
    public static final SoundEvent ATTACK = sound("attack");
    public static final SoundEvent HURT = sound("hurt");
    public static final SoundEvent DEATH = sound("death");

    private StoneMimics() {}

    private static SoundEvent sound(String name) {
        var id = VanillaIdeas.id("stone_mimic." + name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void register() {
        MimicPassages.register();
        FabricDefaultAttributeRegistry.register(TYPE, StoneMimic.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, 60).add(Attributes.ATTACK_DAMAGE, 8)
            .add(Attributes.MOVEMENT_SPEED, 0.19).add(Attributes.FOLLOW_RANGE, 54)
            .add(Attributes.KNOCKBACK_RESISTANCE, 0.42));
        SpawnPlacements.register(TYPE, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
            StoneMimic::canSpawn);
        BiomeModifications.addSpawn(BiomeSelectors.foundInOverworld(), MobCategory.MONSTER, TYPE, 3, 1, 1);
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
            level instanceof ServerLevel server ? wakeAt(server, player, pos) : InteractionResult.PASS);
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (player.getItemInHand(hand).is(Items.BRUSH)) {
                var result = MimicPassages.restore(player, level, hit.getBlockPos());
                if (result != InteractionResult.PASS) return result;
            }
            return level instanceof ServerLevel server ? wakeAt(server, player, hit.getBlockPos()) : InteractionResult.PASS;
        });
    }

    private static InteractionResult wakeAt(ServerLevel level, Player player, BlockPos pos) {
        if (player.isSpectator() || !level.mayInteract(player, pos)) return InteractionResult.PASS;
        var state = level.getBlockState(pos);
        if (!state.is(ROCK) && !state.is(ORE)) return InteractionResult.PASS;
        if (level.getEntitiesOfClass(StoneMimic.class, new AABB(pos).inflate(1.5),
            mimic -> mimic.revealFromBlock(level, pos, player)).isEmpty()) return InteractionResult.PASS;
        return InteractionResult.FAIL;
    }
}
