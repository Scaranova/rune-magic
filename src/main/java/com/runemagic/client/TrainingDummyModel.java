package com.runemagic.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.runemagic.ItemIds;
import com.runemagic.TrainingDummyEntity;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;

/** A sack of straw on a post, with a painted target and a brass collar. Texture: tools/art/generate.py. */
final class TrainingDummyModel extends EntityModel<TrainingDummyEntity> {

    static final ModelLayerLocation LAYER = new ModelLayerLocation(ResourceLocation.fromNamespaceAndPath(ItemIds.MOD, "training_dummy"), "main");

    private final ModelPart root, upper;

    TrainingDummyModel(ModelPart root) {
        this.root = root;
        this.upper = root.getChild("upper");
    }

    static LayerDefinition layer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("foot", CubeListBuilder.create().texOffs(0, 36).addBox(-6, -2, -6, 12, 2, 12), PartPose.offset(0, 24, 0));
        // everything above rocks about the top of the foot
        root.addOrReplaceChild("upper", CubeListBuilder.create()
                .texOffs(48, 12).addBox(-1, -12, -1, 2, 12, 2)
                .texOffs(0, 16).addBox(-5, -21, -3, 10, 12, 6)
                .texOffs(32, 27).addBox(-5.5f, -9.5f, -2.5f, 11, 2, 5)
                .texOffs(32, 0).addBox(-5, -22.5f, -2.5f, 10, 2, 5)
                .texOffs(32, 8).addBox(-12, -19, -1, 12, 2, 2)
                .texOffs(32, 8).mirror().addBox(0, -19, -1, 12, 2, 2).mirror(false)
                .texOffs(32, 12).addBox(-15, -20.5f, -2, 4, 5, 4)
                .texOffs(32, 12).addBox(11, -20.5f, -2, 4, 5, 4)
                .texOffs(0, 0).addBox(-4, -30, -4, 8, 8, 8), PartPose.offset(0, 22, 0));
        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public void setupAnim(TrainingDummyEntity e, float walk, float walkSpeed, float age, float headYaw, float headPitch) {
        // a blow rocks it back and forth on its post, dying away
        float partial = age - e.tickCount, t = e.hurtTime > 0 ? (e.hurtTime - partial) / Math.max(1, e.hurtDuration) : 0;
        float swing = t <= 0 ? 0 : (float) Math.sin((1 - t) * Math.PI * 3) * t;
        upper.xRot = -0.38f * swing;
        upper.zRot = 0.1f * swing;
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int colour) {
        root.render(pose, buffer, light, overlay, colour);
    }
}
