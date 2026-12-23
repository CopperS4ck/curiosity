package io.github.vanillaideas;

import io.github.vanillaideas.arrow.ModArrows;
import io.github.vanillaideas.bracer.Bracers;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.fletching.Fletching;
import io.github.vanillaideas.gauntlet.Gauntlets;
import io.github.vanillaideas.moon.BloodMoon;
import io.github.vanillaideas.raider.RaiderContent;
import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.player.ItemEvents;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.FireworkRocketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class VanillaIdeas implements ModInitializer {
    public static final String ID = "vanilla_ideas";
    private static final ResourceKey<Item> FANG_KEY =
        ResourceKey.create(Registries.ITEM, id("venom_fang"));
    public static final Item VENOM_FANG = Registry.register(
        BuiltInRegistries.ITEM, FANG_KEY, new VenomFang(new Item.Properties().setId(FANG_KEY).durability(32).enchantable(22)));
    public static final SoundEvent REAL_KNIFE = Registry.register(
        BuiltInRegistries.SOUND_EVENT, id("real_knife"), SoundEvent.createVariableRangeEvent(id("real_knife")));
    public static final SimpleParticleType SLASH = Registry.register(
        BuiltInRegistries.PARTICLE_TYPE, id("vertical_sweep"), FabricParticleTypes.simple(true));
    public static final SimpleParticleType RED_SLASH = Registry.register(
        BuiltInRegistries.PARTICLE_TYPE, id("red_vertical_sweep"), FabricParticleTypes.simple(true));

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ID, path);
    }

    public static Item registerItem(String name, Function<Item.Properties, Item> factory) {
        var key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(new Item.Properties().setId(key)));
    }

    public static Block registerBlock(ResourceKey<Block> key, Block template, Function<BlockBehaviour.Properties, Block> factory) {
        var properties = BlockBehaviour.Properties.ofFullCopy(template).setId(key);
        return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties));
    }

    @Override
    public void onInitialize() {
        IdeasConfig.register();
        ItemEvents.USE.register((level, player, hand) -> {
            if (player.isFallFlying() && player.getItemInHand(hand).getItem() instanceof FireworkRocketItem
                && (level.dimension() == Level.OVERWORLD || level.dimension() == Level.NETHER)
                && IdeasConfig.forPlayer(player, IdeasConfig.Feature.RESTRICT_ELYTRA_FIREWORKS)) {
                return InteractionResult.PASS;
            }
            return null; // Only null continues to Item.use in ItemEvents.USE.
        });
        FangCrafting.register();
        Fletching.register();
        ModArrows.register();
        Bracers.register();
        Gauntlets.register();
        BloodMoon.register();
        io.github.vanillaideas.weather.FogWeather.register();
        io.github.vanillaideas.weather.StarRain.register();
        io.github.vanillaideas.fish.Crimsonfish.register();
        RaiderContent.register();
        io.github.vanillaideas.endersent.EndersentContent.register();
        io.github.vanillaideas.worldgen.SnowmanStructure.register();
        io.github.vanillaideas.block.CoralProtection.register();
        io.github.vanillaideas.block.PaintingBrush.register();
        io.github.vanillaideas.block.GardenBlocks.register();
        io.github.vanillaideas.disc.DiscProjectile.register();
        io.github.vanillaideas.lead.ScarletLeads.register();
        io.github.vanillaideas.mimic.StoneMimics.register();
        io.github.vanillaideas.crystal.DragonCrystals.register();
        io.github.vanillaideas.quiver.Quivers.register();
        io.github.vanillaideas.belt.ToolBelts.register();
        registerSulfurCubeMilk();
        VanillaIdeasTab.register();
    }

    private static void registerSulfurCubeMilk() {
        net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!(entity instanceof net.minecraft.world.entity.monster.cubemob.SulfurCube cube) || player.isSpectator()) {
                return InteractionResult.PASS;
            }
            net.minecraft.world.item.ItemStack stack = player.getItemInHand(hand);
            if (!stack.is(net.minecraft.world.item.Items.MILK_BUCKET)) {
                return InteractionResult.PASS;
            }
            boolean enabled = IdeasConfig.forPlayer(player,
                IdeasConfig.Feature.SULFUR_CUBE_POTIONS);
            if (level.isClientSide()) {
                return enabled ? InteractionResult.SUCCESS : InteractionResult.PASS;
            }
            boolean hasInfinite = false;
            for (var effect : cube.getActiveEffects()) {
                if (effect.isInfiniteDuration()) {
                    hasInfinite = true;
                    break;
                }
            }
            if ((enabled || hasInfinite) && cube.removeAllEffects()) {
                player.setItemInHand(hand, net.minecraft.world.item.ItemUtils.createFilledResult(
                    stack, player, net.minecraft.world.item.Items.BUCKET.getDefaultInstance()));
                return InteractionResult.SUCCESS_SERVER;
            }
            return InteractionResult.PASS;
        });
    }
}
