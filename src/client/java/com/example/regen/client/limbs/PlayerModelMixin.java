package com.example.regen.client.limbs;

import com.example.regen.Limbs;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
    @Inject(method = "setupAnim", at = @At("TAIL"))
    private void regen$limbs(LivingEntity entity, float limbSwing, float limbSwingAmount,
                             float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
        if (!(entity instanceof Player player)) return;
        PlayerModel<?> model = (PlayerModel<?>) (Object) this;
        ModelPart[] parts = {model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        for (int i = 0; i < parts.length; i++) {
            float pulse = Limbs.growthPulse(player.getId(), i);
            float thickness = 1.0F + pulse * 0.045F;
            parts[i].xScale = thickness;
            parts[i].yScale = Limbs.scale(player.getId(), i);
            parts[i].zScale = thickness;
            if (pulse != 0.0F) parts[i].zRot += pulse * 0.035F;
        }

        float lying = Limbs.lying(player.getId());
        if (lying > 0.0F && lying < 1.0F) {
            float push = (float) Math.sin(Math.PI * lying);
            model.rightArm.xRot -= 1.4F * push;
            model.leftArm.xRot -= 1.4F * push;
        } else if (lying >= 1.0F) {
            float swing = (float) Math.sin(limbSwing * 0.6F)
                    * Math.min(1.0F, limbSwingAmount * 4.0F) * 0.7F;
            model.rightArm.xRot = -2.5F + swing;
            model.leftArm.xRot = -2.5F - swing;
        }
    }
}
