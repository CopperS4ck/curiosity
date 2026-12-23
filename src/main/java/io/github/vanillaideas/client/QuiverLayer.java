package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.belt.ToolBelts;
import io.github.vanillaideas.quiver.Quivers;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/** Draws the equipped Blockbench quiver and its visible arrows. */
@SuppressWarnings("UnstableApiUsage")
@Environment(EnvType.CLIENT)
public final class QuiverLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
    public static final RenderStateDataKey<Boolean> WORN = RenderStateDataKey.create(() -> "Worn quiver");
    public static final RenderStateDataKey<Integer> ARROW_COUNT = RenderStateDataKey.create(() -> "Quiver arrow count");

    // Client-only snapshot. Editing a belt replaces its immutable CONTAINER component.
    private record BeltView(ItemContainerContents contents, ItemStack quiver) {}
    private static final AttachmentType<BeltView> BELT_VIEW =
        AttachmentRegistry.create(VanillaIdeas.id("client_belt_view"));

    /** Read-only for extraction and HUD. Inventory operations must use Quivers.findEquippedQuiver. */
    public static ItemStack displayQuiver(LivingEntity entity, ItemStack belt) {
        ItemStack legs = entity.getItemBySlot(EquipmentSlot.LEGS);
        var contents = belt.get(DataComponents.CONTAINER);
        var view = entity.getAttached(BELT_VIEW);
        if (contents == null || contents.size() <= ToolBelts.SLOT_QUIVER || legs.is(Quivers.QUIVER)) {
            if (view != null) entity.removeAttached(BELT_VIEW);
            return legs.is(Quivers.QUIVER) ? legs : ItemStack.EMPTY;
        }
        if (view == null || view.contents() != contents) {
            view = new BeltView(contents, ToolBelts.getQuiverFromBelt(belt));
            entity.setAttached(BELT_VIEW, view);
        }
        return view.quiver();
    }

    private static final RenderType QUIVER_RENDER_TYPE =
        RenderTypes.entityCutout(VanillaIdeas.id("textures/entity/quiver.png"));

    private QuiverLayer(AvatarRenderer<?> parent) {
        super(parent);
    }

    static void register() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatar) {
                helper.register(new QuiverLayer(avatar));
            }
        });
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
        if (!state.getDataOrDefault(WORN, false) || state.isInvisible) {
            return;
        }
        int totalArrows = state.getDataOrDefault(ARROW_COUNT, 0);
        boolean rightMain = state.mainArm == HumanoidArm.RIGHT;
        ModelPart leg = rightMain ? getParentModel().leftLeg : getParentModel().rightLeg;
        float sideX = rightMain ? 0.245F : -0.245F;
        float side = rightMain ? 1F : -1F;

        pose.pushPose();
        getParentModel().root().translateAndRotate(pose);
        leg.translateAndRotate(pose);
        // Blockbench pivot (13.82, 11.76, 3.88) relative to the left leg (9.9, 12, 8).
        pose.translate(sideX, 0.015F, -0.2575F);
        pose.rotateDegrees(Axis.ZP, -2.96382F * side);
        pose.rotateDegrees(Axis.YP, -4.16863F * side);
        pose.rotateDegrees(Axis.XP, 55.53852F);
        QuiverMesh.submit(pose, collector, QUIVER_RENDER_TYPE, light, totalArrows);
        pose.popPose();
    }
}
