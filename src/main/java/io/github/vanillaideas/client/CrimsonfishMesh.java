package io.github.vanillaideas.client;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.core.Direction;

import java.util.Set;

final class CrimsonfishMesh {
    private CrimsonfishMesh() {}

    static LayerDefinition layer() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("body", CubeListBuilder.create()
            .texOffs(0, 0).addBox(-2F, -2F, -3F, 4F, 4F, 9F),
            PartPose.offset(0F, 22F, 0F));
        root.addOrReplaceChild("head", CubeListBuilder.create()
            .texOffs(27, 0).addBox(-1.5F, -1.5F, -4F, 3F, 3F, 4F),
            PartPose.offset(0F, 22F, -3F));
        root.addOrReplaceChild("dorsal", CubeListBuilder.create()
            .texOffs(42, 0).addBox(0F, -1F, -2F, 0F, 1F, 6F, Set.of(Direction.EAST, Direction.WEST))
            .texOffs(55, 0).addBox(0F, -2F, -0.5F, 0F, 1F, 4F, Set.of(Direction.EAST, Direction.WEST))
            .texOffs(0, 14).addBox(0F, -3F, 1.5F, 0F, 1F, 2F, Set.of(Direction.EAST, Direction.WEST)),
            PartPose.offset(0F, 20F, 0F));
        root.addOrReplaceChild("tail", CubeListBuilder.create()
            .texOffs(5, 14).addBox(0F, -1F, 2F, 0F, 2F, 2F, Set.of(Direction.EAST, Direction.WEST))
            .texOffs(10, 14).addBox(0F, -3F, 2.5F, 0F, 2F, 2F, Set.of(Direction.EAST, Direction.WEST))
            .texOffs(15, 14).addBox(0F, 1F, 2.5F, 0F, 2F, 2F, Set.of(Direction.EAST, Direction.WEST))
            .texOffs(20, 14).addBox(0F, -3F, 4.5F, 0F, 1F, 1F, Set.of(Direction.EAST, Direction.WEST))
            .texOffs(23, 14).addBox(0F, 2F, 4.5F, 0F, 1F, 1F, Set.of(Direction.EAST, Direction.WEST))
            .texOffs(26, 14).addBox(0F, -1F, 0F, 0F, 2F, 2F, Set.of(Direction.EAST, Direction.WEST)),
            PartPose.offset(0F, 22F, 6F));
        root.addOrReplaceChild("left_fin", CubeListBuilder.create()
            .texOffs(31, 14).addBox(0F, 0F, 0F, 2F, 0F, 2F, Set.of(Direction.DOWN, Direction.UP)),
            PartPose.offsetAndRotation(2F, 23F, -1F, 0F, 0F, (float) (Math.PI / 4)));
        root.addOrReplaceChild("right_fin", CubeListBuilder.create()
            .texOffs(40, 14).addBox(-2F, 0F, 0F, 2F, 0F, 2F, Set.of(Direction.DOWN, Direction.UP)),
            PartPose.offsetAndRotation(-2F, 23F, -1F, 0F, 0F, (float) (-Math.PI / 4)));
        return LayerDefinition.create(mesh, 64, 64);
    }
}
