package io.github.vanillaideas.client;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.arrow.PouchArrowItem;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.fletching.Fletching;
import io.github.vanillaideas.mimic.MimicPassages;
import io.github.vanillaideas.mixin.client.SweepRollAccessor;
import io.github.vanillaideas.moon.ScarletLights;
import io.github.vanillaideas.quiver.QuiverItem;
import io.github.vanillaideas.raider.RaiderTrades;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.particle.AttackSweepParticle;
import net.minecraft.client.particle.FlameParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.renderer.item.properties.conditional.ConditionalItemModelProperty;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import java.util.Objects;

public final class VanillaIdeasClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        LevelExtractionEvents.END_EXTRACTION.register(VanillaIdeasClient::adjustCameraOverlays);
        IdeasConfig.loadClient();
        io.github.vanillaideas.client.config.IdeasSettingsHome.registerNetworking();
        IdeasConfig.loadLocalServerDraft();
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
            IdeasConfig.Abilities.TYPE, (payload, context) -> IdeasConfig.acceptRemote(payload));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            IdeasConfig.clearRemoteFlags();
            MimicPassages.clearClientTracking();
        });
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> MimicPassages.onClientChunkLoad(chunk));
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> MimicPassages.onClientChunkUnload(chunk));
        MimicPassages.setClientDirtyCallback(packedPos -> {
            var mc = net.minecraft.client.Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.levelExtractor == null) return;
                int x = net.minecraft.core.BlockPos.getX(packedPos);
                int y = net.minecraft.core.BlockPos.getY(packedPos);
                int z = net.minecraft.core.BlockPos.getZ(packedPos);
                int sx = x >> 4, sy = y >> 4, sz = z >> 4;
                mc.levelExtractor.setSectionDirty(sx, sy, sz);
                if ((y & 15) == 0) mc.levelExtractor.setSectionDirty(sx, sy - 1, sz);
                if ((y & 15) == 15) mc.levelExtractor.setSectionDirty(sx, sy + 1, sz);
                if ((x & 15) == 0) mc.levelExtractor.setSectionDirty(sx - 1, sy, sz);
                if ((x & 15) == 15) mc.levelExtractor.setSectionDirty(sx + 1, sy, sz);
                if ((z & 15) == 0) mc.levelExtractor.setSectionDirty(sx, sy, sz - 1);
                if ((z & 15) == 15) mc.levelExtractor.setSectionDirty(sx, sy, sz + 1);
            });
        });
        ToolBeltSlotFrames.register();
        SnowyLeavesModels.register();
        registerMenuScreen(Fletching.MENU, FletchingScreen::new);
        registerMenuScreen(RaiderTrades.MENU, MerchantScreen::new);
        WornBannerLayer.register();
        SoulAmuletClient.register();
        FogClient.register();
        registerEntityRenderer(io.github.vanillaideas.fish.Crimsonfish.TYPE, CrimsonfishRenderer::new);
        EndersentRenderer.register();
        EndersentEyeRenderer.register();
        EndersentViewingLayer.register();
        EndersentEyeClient.register();
        StarRainClient.register();
        EndersentMusicController.register();
        EndersentShockwaveEffects.register();
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            if (FogClient.shadow() != null) {
                FogShadowModel.submit(context.poseStack(), context.levelState(), context.submitNodeCollector());
            }
            if (StarRainClient.isActive()) {
                StarRainClient.submit(context.poseStack(), context.levelState(), context.submitNodeCollector());
            }
        });
        BracerLayer.register();
        PunchyCompat.register();
        QuiverLayer.register();
        ToolBeltLayer.register();
        ToolBeltClient.register();
        QuiverHud.register();
        BloodMoonClient.register();
        BloodMoonMobRenderers.register();
        SpecialArrowRenderer.register();
        ClientTooltipComponentCallback.EVENT.register(tooltip -> {
            if (tooltip instanceof PouchArrowItem.PouchTooltip pouch) return new PouchArrowTooltip(pouch);
            if (tooltip instanceof QuiverItem.QuiverTooltip quiver) return new QuiverTooltipComponent(quiver);
            return null;
        });
        DiscProjectileClient.register();
        ItemTooltips.register();
        registerConditionalProperty(VanillaIdeas.id("real_knife_name"), RealKnifeName.CODEC);
        registerConditionalProperty(VanillaIdeas.id("endersent_eye_active"), EndersentEyeActiveProperty.CODEC);
        registerConditionalProperty(VanillaIdeas.id("endersent_eye_viewing"), EndersentEyeActiveProperty.VIEWING);
        registerConditionalProperty(VanillaIdeas.id("endersent_eye_search"), EndersentEyeActiveProperty.SEARCH);
        registerConditionalProperty(VanillaIdeas.id("quiver_filled"), QuiverFilledProperty.CODEC);
        EyeDetection.register();
        DiscClipSound.register();
        StoneMimicRenderer.register();
        DragonCrystalRenderer.register();
        RubyTrimModels.register();
        registerSweep(VanillaIdeas.SLASH, false);
        registerSweep(VanillaIdeas.RED_SLASH, true);
        ParticleProviderRegistry.getInstance().register(ScarletLights.FLAME, FlameParticle.Provider::new);
        ParticleProviderRegistry.getInstance().register(ScarletLights.LEVETHITE_FLAME, FlameParticle.Provider::new);
        ParticleProviderRegistry.getInstance().register(ScarletLights.DRAGON_FLAME, FlameParticle.Provider::new);
    }

    private static void registerSweep(SimpleParticleType type, boolean red) {
        ParticleProviderRegistry.getInstance().register(type, sprites -> {
            var vanilla = new AttackSweepParticle.Provider(red ? new SlowerSweepSprites(sprites) : sprites);
            return (options, level, x, y, z, dx, dy, dz, random) -> {
                var particle = (AttackSweepParticle) vanilla.createParticle(options, level, x, y, z, dx, dy, dz, random);
                var rotation = (SweepRollAccessor) particle;
                rotation.vanillaIdeas$setRoll((float) (Math.PI / 2));
                rotation.vanillaIdeas$setPreviousRoll((float) (Math.PI / 2));
                if (red) {
                    particle.setLifetime(particle.getLifetime() + 1);
                    particle.setColor(0.95F, 0.16F, 0.15F);
                } else {
                    particle.setColor(0.647F, 0.749F, 0.475F);
                }
                return particle;
            };
        });
    }

    @SuppressWarnings("unchecked")
    private static void registerConditionalProperty(
            Identifier id, MapCodec<? extends ConditionalItemModelProperty> codec) {
        Registry.register(
            (WritableRegistry<MapCodec<? extends ConditionalItemModelProperty>>) BuiltInClientRegistries.CONDITIONAL_ITEM_MODEL_PROPERTY_TYPE,
            id, codec);
    }

    @SuppressWarnings("unchecked")
    public static <T extends Entity> void registerEntityRenderer(EntityType<? extends T> type, EntityRendererProvider<T> provider) {
        var key = ResourceKey.create(ClientRegistries.ENTITY_RENDERER,
            Objects.requireNonNull(BuiltInRegistries.ENTITY_TYPE.getKey(type), () -> "Unregistered entity type: " + type));
        Registry.register((WritableRegistry<EntityRendererProvider<?>>) BuiltInClientRegistries.ENTITY_RENDERER, key, provider);
    }

    @SuppressWarnings("unchecked")
    public static <M extends AbstractContainerMenu, U extends Screen & MenuAccess<M>> void registerMenuScreen(
            MenuType<? extends M> type, MenuScreens.ScreenConstructor<M, U> constructor) {
        var key = ResourceKey.create(ClientRegistries.MENU_SCREEN,
            Objects.requireNonNull(BuiltInRegistries.MENU.getKey(type), () -> "Unregistered menu type: " + type));
        Registry.register((WritableRegistry<MenuScreens.ScreenConstructor<?, ?>>) BuiltInClientRegistries.MENU_SCREEN, key, constructor);
    }

    // Map the five-tick red sweep to vanilla's four-tick frame sequence.
    private record SlowerSweepSprites(SpriteSet vanilla) implements SpriteSet {
        @Override
        public TextureAtlasSprite get(int age, int lifetime) {
            return vanilla.get(age * (lifetime - 1) / lifetime, lifetime - 1);
        }

        @Override
        public TextureAtlasSprite get(RandomSource random) {
            return vanilla.get(random);
        }

        @Override
        public TextureAtlasSprite first() {
            return vanilla.first();
        }

        @Override
        public int size() {
            return vanilla.size();
        }
    }

    private static void adjustCameraOverlays(LevelExtractionContext context) {
        var camera = context.camera();
        if (camera.isPanoramicMode()) return;
        var levelState = context.levelState();
        var state = levelState.playerRenderState;
        if (EndersentEyeClient.isCameraActive()) {
            levelState.blockOutlineRenderState = null;
            state.blockOverlay = null;
            state.waterOverlay = null;
            state.isEyeInWater = false;
            state.isOnFire = false;
            state.isUnderWater = false;
            state.portalEffectIntensity = 0.0F;
            state.nauseaEffectIntensity = 0.0F;
        } else if (state.blockOverlay != null && state.hasPlayer && MimicPassages.hasClientPassages()
                && MimicPassages.isMarkedAt(context.level(), camera.blockPosition())) {
            state.blockOverlay = null;
        }
    }
}
