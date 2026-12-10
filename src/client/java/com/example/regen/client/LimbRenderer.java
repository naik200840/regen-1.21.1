package com.example.regen.client;

import com.example.regen.LimbEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/** Renders a detached limb using the owner's current player skin. */
public class LimbRenderer extends EntityRenderer<LimbEntity> {
    private static final String[] PART_NAMES = {"right_arm", "left_arm", "right_leg", "left_leg"};
    private static final ResourceLocation DEFAULT_SKIN = ResourceLocation.withDefaultNamespace(
            "textures/entity/player/wide/steve.png");

    private final PlayerModel<AbstractClientPlayer> model;

    public LimbRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.model = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
    }

    @Override
    public void render(LimbEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);

        int limb = Math.max(0, Math.min(3, entity.getLimb()));
        ModelPart part = switch (limb) {
            case 0 -> model.rightArm;
            case 1 -> model.leftArm;
            case 2 -> model.rightLeg;
            default -> model.leftLeg;
        };
        part.resetPose();
        part.setPos(0.0F, 0.0F, 0.0F);

        float spin = entity.tickCount + partialTick;
        if (entity.onGround()) {
            part.setRotation((float) (Math.PI / 2.0), (float) Math.toRadians(entity.getYRot()), 0.0F);
        } else {
            part.setRotation(spin * 0.42F,
                    (float) Math.toRadians(entity.getYRot()) + spin * 0.31F,
                    (float) Math.sin(spin * 0.7F) * 0.28F);
        }

        ResourceLocation skin = DEFAULT_SKIN;
        Entity owner = entity.level().getEntity(entity.getOwnerId());
        if (owner instanceof AbstractClientPlayer player) {
            PlayerSkin playerSkin = player.getSkin();
            if (playerSkin != null) skin = playerSkin.texture();
        }

        poseStack.pushPose();
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        poseStack.translate(0.0F, -0.125F, 0.0F);
        part.render(poseStack, buffer.getBuffer(RenderType.entityCutout(skin)),
                packedLight, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(LimbEntity entity) {
        Entity owner = entity.level().getEntity(entity.getOwnerId());
        if (owner instanceof AbstractClientPlayer player && player.getSkin() != null) {
            return player.getSkin().texture();
        }
        return DEFAULT_SKIN;
    }
}
