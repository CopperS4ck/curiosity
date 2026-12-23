package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.vanillaideas.bracer.Bracers;
import io.github.vanillaideas.gauntlet.Gauntlets;
import net.fabricmc.fabric.api.client.rendering.v1.InvalidateRenderStateCallback;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

@SuppressWarnings("UnstableApiUsage")
public final class BracerLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    public static final RenderStateDataKey<Integer> BRACER_ARMS = RenderStateDataKey.create(() -> "Curiosity bracer arms");
    public static final RenderStateDataKey<Integer> BRACER_FOIL_ARMS = RenderStateDataKey.create(() -> "Enchanted bracer arms");
    public static final RenderStateDataKey<Integer> GAUNTLET_ARMS = RenderStateDataKey.create(() -> "Curiosity gauntlet arms");
    public static final RenderStateDataKey<Float> MAIN_GUARD = RenderStateDataKey.create(() -> "Main hand guard progress");
    public static final RenderStateDataKey<Float> OFF_GUARD = RenderStateDataKey.create(() -> "Offhand guard progress");
    public static final RenderStateDataKey<Float> LEFT_GUARD = RenderStateDataKey.create(() -> "Left arm bracer guard");
    public static final RenderStateDataKey<Float> RIGHT_GUARD = RenderStateDataKey.create(() -> "Right arm bracer guard");
    public static final RenderStateDataKey<Float> BRUTE_GUARD = RenderStateDataKey.create(() -> "Brute guard progress");
    public static final int LEFT = 1;
    public static final int RIGHT = 2;
    private static final ItemStackRenderState WORN_MODEL = new ItemStackRenderState();
    private static final ItemStackRenderState WORN_FOIL_MODEL = new ItemStackRenderState();
    private static final ItemStackRenderState GAUNTLET_MODEL = new ItemStackRenderState();
    private static Vec3 modelCenter = Vec3.ZERO;
    private static Vec3 gauntletCenter = Vec3.ZERO;
    private static boolean needsBake = true;
    public static volatile float firstPersonMainGuard;
    public static volatile float firstPersonOffGuard;

    private BracerLayer(AvatarRenderer<?> renderer) {
        super(renderer);
    }

    public static void register() {
        InvalidateRenderStateCallback.EVENT.register(() -> needsBake = true);
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatar) {
                helper.register(new BracerLayer(avatar));
                BracerArmArmor.prepare(context);
            }
        });
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state,
                       float yRot, float xRot) {
        int arms = state.getDataOrDefault(BRACER_ARMS, 0);
        int gauntletArms = state.getDataOrDefault(GAUNTLET_ARMS, 0);
        if ((arms == 0 && gauntletArms == 0) || state.isInvisible) {
            return;
        }
        boolean armored = !state.chestEquipment.is(Items.ELYTRA)
            && HumanoidArmorLayer.shouldRender(state.chestEquipment, EquipmentSlot.CHEST);
        int foilArms = state.getDataOrDefault(BRACER_FOIL_ARMS, 0);
        if ((arms & LEFT) != 0) {
            submitToArm(pose, collector, light, getParentModel().leftArm, HumanoidArm.LEFT, state, armored, (foilArms & LEFT) != 0);
        }
        if ((arms & RIGHT) != 0) {
            submitToArm(pose, collector, light, getParentModel().rightArm, HumanoidArm.RIGHT, state, armored, (foilArms & RIGHT) != 0);
        }
        if ((gauntletArms & LEFT) != 0) {
            submitGauntletToArm(pose, collector, light, getParentModel().leftArm, HumanoidArm.LEFT, state, armored, true);
        }
        if ((gauntletArms & RIGHT) != 0) {
            submitGauntletToArm(pose, collector, light, getParentModel().rightArm, HumanoidArm.RIGHT, state, armored, true);
        }
    }

    private static void ensureBaked() {
        if (!needsBake) {
            return;
        }
        var resolver = Minecraft.getInstance().getItemModelResolver();
        resolver.updateForTopItem(WORN_MODEL, new ItemStack(Bracers.GOLDEN_BRACER),
            ItemDisplayContext.NONE, null, null, 0);
        var enchanted = new ItemStack(Bracers.GOLDEN_BRACER);
        enchanted.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        resolver.updateForTopItem(WORN_FOIL_MODEL, enchanted, ItemDisplayContext.NONE, null, null, 0);
        modelCenter = WORN_MODEL.getModelBoundingBox().getCenter();
        resolver.updateForTopItem(GAUNTLET_MODEL, new ItemStack(Gauntlets.NETHERITE_GAUNTLET),
            ItemDisplayContext.NONE, null, null, 0);
        gauntletCenter = GAUNTLET_MODEL.getModelBoundingBox().getCenter();
        needsBake = false;
    }

    public static void submitToArm(PoseStack pose, SubmitNodeCollector collector, int light, ModelPart animatedArm,
                                   HumanoidArm side, AvatarRenderState state, boolean armored, boolean foil) {
        ensureBaked();
        submitModelToArm(foil ? WORN_FOIL_MODEL : WORN_MODEL, modelCenter, pose, collector, light, animatedArm, side, state, armored, 4.0F, 1.01F);
    }

    public static void submitGauntletToArm(PoseStack pose, SubmitNodeCollector collector, int light, ModelPart animatedArm,
                                           HumanoidArm side, AvatarRenderState state, boolean armored) {
        submitGauntletToArm(pose, collector, light, animatedArm, side, state, armored, false);
    }

    private static void submitGauntletToArm(PoseStack pose, SubmitNodeCollector collector, int light, ModelPart animatedArm,
                                            HumanoidArm side, AvatarRenderState state, boolean armored, boolean thirdPerson) {
        ensureBaked();
        submitModelToArm(GAUNTLET_MODEL, gauntletCenter, pose, collector, light, animatedArm, side, state, armored,
            thirdPerson ? 8.2F : 7.3F, thirdPerson ? 1.17F : 1.01F);
    }

    private static void submitModelToArm(ItemStackRenderState modelState, Vec3 center, PoseStack pose,
                                         SubmitNodeCollector collector, int light, ModelPart animatedArm,
                                         HumanoidArm side, AvatarRenderState state, boolean armored, float yOffsetPx, float unarmoredScale) {
        boolean slim = state.skin.model() == PlayerModelType.SLIM;
        float sign = side == HumanoidArm.RIGHT ? -1.0F : 1.0F;
        float depthScale = armored ? 1.24F : unarmoredScale;
        float widthScale = depthScale - (slim ? 0.2F : 0.0F);
        pose.pushPose();
        animatedArm.translateAndRotate(pose);
        pose.translate(sign * (slim ? 0.5F : 1.0F) / 16.0F, yOffsetPx / 16.0F, 0.0F);
        pose.scale(widthScale, 1.0F, depthScale);
        pose.rotateDegrees(Axis.XP, 180.0F);
        pose.rotateDegrees(Axis.YP, sign * 90.0F);
        pose.translate(-center.x, -center.y, -center.z);
        modelState.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
        pose.popPose();
    }

    /** Tracks smooth guard raise/lower progress across frames for third-person entities. */
    public static final class GuardBlend {
        private float previousAge;
        private float progress;

        public GuardBlend(float age) {
            this.previousAge = age;
        }

        public float advance(float age, boolean guarding, float raiseTicks, float lowerTicks) {
            float delta = Math.clamp(age - previousAge, 0.0F, 1.0F);
            previousAge = age;
            float step = delta / (guarding ? raiseTicks : lowerTicks);
            progress = Math.clamp(progress + (guarding ? step : -step), 0.0F, 1.0F);
            return progress;
        }
    }

    /** Tracks left and right arm guard animation blends for an avatar entity. */
    public static final class ArmGuardBlends {
        public final GuardBlend left;
        public final GuardBlend right;

        public ArmGuardBlends(float age) {
            this.left = new GuardBlend(age);
            this.right = new GuardBlend(age);
        }
    }
}
