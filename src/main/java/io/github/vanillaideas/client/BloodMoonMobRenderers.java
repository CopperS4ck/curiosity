package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.moon.BloodMoonMobs;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.monster.zombie.BabyZombieModel;
import net.minecraft.client.model.monster.zombie.BabyDrownedModel;
import net.minecraft.client.model.monster.zombie.DrownedModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.DrownedRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ZombieRenderer;
import net.minecraft.client.renderer.entity.layers.DrownedOuterLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.ZombieRenderState;
import net.minecraft.resources.Identifier;

public final class BloodMoonMobRenderers {
    private static final ModelLayerLocation BLOOD_ZOMBIE_LAYER = new ModelLayerLocation(VanillaIdeas.id("blood_zombie"), "main");
    private static final ModelLayerLocation BLOOD_ZOMBIE_BABY_LAYER = new ModelLayerLocation(VanillaIdeas.id("blood_zombie_baby"), "main");
    private static final ModelLayerLocation BLOOD_DROWNED_OUTER = new ModelLayerLocation(VanillaIdeas.id("blood_drowned"), "outer");
    private static final ModelLayerLocation BLOOD_DROWNED_BABY_OUTER = new ModelLayerLocation(VanillaIdeas.id("blood_drowned_baby"), "outer");
    private static final Identifier ZOMBIE = texture("blood_zombie");
    private static final Identifier BABY_ZOMBIE = texture("blood_zombie_baby");
    private static final Identifier DROWNED = texture("blood_drowned");
    private static final Identifier BABY_DROWNED = texture("blood_drowned_baby");
    private static final Identifier OUTER_LAYER = texture("blood_drowned_outer_layer");
    private static final Identifier BABY_OUTER_LAYER = texture("blood_drowned_outer_layer_baby");

    private BloodMoonMobRenderers() {}

    static void register() {
        ModelLayerRegistry.registerModelLayer(BLOOD_ZOMBIE_LAYER,
            () -> LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0.0F), 64, 64));
        ModelLayerRegistry.registerModelLayer(BLOOD_ZOMBIE_BABY_LAYER,
            () -> BabyZombieModel.createBodyLayer(CubeDeformation.NONE));
        ModelLayerRegistry.registerModelLayer(BLOOD_DROWNED_OUTER,
            () -> LayerDefinition.create(HumanoidModel.createMesh(new CubeDeformation(0.25F), 0.0F), 64, 64));
        ModelLayerRegistry.registerModelLayer(BLOOD_DROWNED_BABY_OUTER,
            () -> BabyDrownedModel.createBodyLayer(new CubeDeformation(0.25F)));
        VanillaIdeasClient.registerEntityRenderer(BloodMoonMobs.BLOOD_ZOMBIE, Zombie::new);
        VanillaIdeasClient.registerEntityRenderer(BloodMoonMobs.BLOOD_DROWNED, Drowned::new);
    }

    private static Identifier texture(String name) {
        return VanillaIdeas.id("textures/entity/zombie/" + name + ".png");
    }

    private static final class Zombie extends ZombieRenderer {
        private Zombie(EntityRendererProvider.Context context) {
            super(context, BLOOD_ZOMBIE_LAYER, BLOOD_ZOMBIE_BABY_LAYER,
                ModelLayers.ZOMBIE_ARMOR, ModelLayers.ZOMBIE_BABY_ARMOR);
        }

        @Override
        public Identifier getTextureLocation(ZombieRenderState state) {
            return state.isBaby ? BABY_ZOMBIE : ZOMBIE;
        }
    }

    private static final class Drowned extends DrownedRenderer {
        private Drowned(EntityRendererProvider.Context context) {
            super(context);
            // The vanilla overlay model can be overridden together with its green material.
            layers.removeIf(DrownedOuterLayer.class::isInstance);
            addLayer(new ScarletOuterLayer(this, context));
        }

        @Override
        public Identifier getTextureLocation(ZombieRenderState state) {
            return state.isBaby ? BABY_DROWNED : DROWNED;
        }
    }

    private static final class ScarletOuterLayer extends RenderLayer<ZombieRenderState, DrownedModel> {
        private final DrownedModel adult;
        private final DrownedModel baby;

        private ScarletOuterLayer(Drowned renderer, EntityRendererProvider.Context context) {
            super(renderer);
            adult = new DrownedModel(context.bakeLayer(BLOOD_DROWNED_OUTER));
            baby = new BabyDrownedModel(context.bakeLayer(BLOOD_DROWNED_BABY_OUTER));
        }

        @Override
        public void submit(PoseStack pose, SubmitNodeCollector collector, int light, ZombieRenderState state, float yaw, float pitch) {
            coloredCutoutModelCopyLayerRender(state.isBaby ? baby : adult, state.isBaby ? BABY_OUTER_LAYER : OUTER_LAYER,
                pose, collector, light, state, -1, 1);
        }
    }
}
