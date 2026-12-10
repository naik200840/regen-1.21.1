package com.example.regen.client.limbs;

import com.example.regen.Limbs;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.PlayerModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AgeableListModel.class)
public abstract class AgeableListModelMixin {
    @Inject(method = "renderToBuffer", at = @At("HEAD"))
    private void regen$pushLyingPose(PoseStack poseStack, VertexConsumer buffer,
                                     int packedLight, int packedOverlay, int color, CallbackInfo ci) {
        if (!((Object) this instanceof PlayerModel<?> playerModel)) return;

        int entityId = PlayerModelPoseState.get(playerModel);
        float k = Limbs.lying(entityId);

        // Match the old root ModelPart transform, but apply it around the complete
        // player model so head, body, limbs and skin overlays move together.
        // Push even at k=0 so the matching RETURN injection always pops safely.
        poseStack.pushPose();
        poseStack.translate(0.0D, 22.0D * k / 16.0D, -6.0D * k / 16.0D);
        poseStack.mulPose(Axis.XP.rotation(k * (float) (Math.PI / 2.0D)));
    }

    @Inject(method = "renderToBuffer", at = @At("RETURN"))
    private void regen$popLyingPose(PoseStack poseStack, VertexConsumer buffer,
                                    int packedLight, int packedOverlay, int color, CallbackInfo ci) {
        if (!((Object) this instanceof PlayerModel<?> playerModel)) return;

        poseStack.popPose();
    }
}
