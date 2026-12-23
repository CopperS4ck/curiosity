package io.github.vanillaideas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.Items;

public final class BracerArmArmor {
    private static Model.Simple WIDE_LEFT;
    private static Model.Simple WIDE_RIGHT;
    private static Model.Simple SLIM_LEFT;
    private static Model.Simple SLIM_RIGHT;
    private static EquipmentLayerRenderer renderer;

    private BracerArmArmor() {}

    static void prepare(EntityRendererProvider.Context context) {
        if (renderer == context.getEquipmentRenderer()) {
            return;
        }
        renderer = context.getEquipmentRenderer();
        var wide = context.bakeLayer(ModelLayers.PLAYER_ARMOR.chest());
        var slim = context.bakeLayer(ModelLayers.PLAYER_SLIM_ARMOR.chest());
        WIDE_LEFT = bake(wide.getChild("left_arm"));
        WIDE_RIGHT = bake(wide.getChild("right_arm"));
        SLIM_LEFT = bake(slim.getChild("left_arm"));
        SLIM_RIGHT = bake(slim.getChild("right_arm"));
    }

    public static boolean submit(PoseStack pose, SubmitNodeCollector collector, int light, ModelPart animatedArm,
                                 HumanoidArm side, AvatarRenderState avatar) {
        var chest = avatar.chestEquipment;
        var equippable = chest.get(DataComponents.EQUIPPABLE);
        if (renderer == null || chest.is(Items.ELYTRA) || equippable == null
            || equippable.slot() != EquipmentSlot.CHEST || equippable.assetId().isEmpty()) {
            return false;
        }

        boolean right = side == HumanoidArm.RIGHT;
        boolean slim = avatar.skin.model() == PlayerModelType.SLIM;
        var sleeve = slim ? (right ? SLIM_RIGHT : SLIM_LEFT) : (right ? WIDE_RIGHT : WIDE_LEFT);
        pose.pushPose();
        animatedArm.translateAndRotate(pose);
        renderer.renderLayers(EquipmentClientInfo.LayerType.HUMANOID, equippable.assetId().orElseThrow(),
            sleeve, Unit.INSTANCE, chest, pose, collector, light, 0);
        pose.popPose();
        return true;
    }

    private static Model.Simple bake(ModelPart arm) {
        arm.setInitialPose(PartPose.ZERO);
        arm.resetPose();
        return new Model.Simple(arm, RenderTypes::entityCutout);
    }
}
