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
        int id = player.getId();

        // В 1.21.1 внешние слои скина — отдельные ModelPart,
        // поэтому масштабируем их вместе с соответствующими конечностями.
        ModelPart[][] limbParts = {
                {model.rightArm, model.rightSleeve},
                {model.leftArm, model.leftSleeve},
                {model.rightLeg, model.rightPants},
                {model.leftLeg, model.leftPants}
        };

        for (int i = 0; i < limbParts.length; i++) {
            float pulse = Limbs.growthPulse(id, i);
            float thickness = 1.0F + pulse * 0.045F;
            float length = Limbs.scale(id, i);
            for (ModelPart part : limbParts[i]) {
                part.xScale = thickness;
                part.yScale = length;
                part.zScale = thickness;
            }
            if (pulse != 0.0F) {
                limbParts[i][0].zRot += pulse * 0.035F;
            }
        }

        // Та же анимация, что в версии 26.3:
        // при потере обеих ног всё тело плавно ложится лицом вниз,
        // затем персонаж опирается на руки и ползёт.
        float k = Limbs.lying(id);
        // В 1.21.1 у Model нет root()/поля root: преобразуем все
        // верхнеуровневые части PlayerModel так, как если бы они были
        // дочерними элементами общего корня.
        float angle = k * (float) (Math.PI / 2.0);
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        ModelPart[] allParts = {
                model.head, model.hat, model.body, model.jacket,
                model.rightArm, model.leftArm, model.rightLeg, model.leftLeg,
                model.rightSleeve, model.leftSleeve, model.rightPants, model.leftPants
        };
        for (ModelPart part : allParts) {
            float oldY = part.y;
            float oldZ = part.z;
            part.y = oldY * cos - oldZ * sin + 22.0F * k;
            part.z = oldY * sin + oldZ * cos - 6.0F * k;
            part.xRot += angle;
        }

        // Руки поднимаются во время перехода в лежачее положение.
        if (k > 0.0F && k < 1.0F) {
            float push = (float) Math.sin(Math.PI * k);
            model.rightArm.xRot -= 1.4F * push;
            model.leftArm.xRot -= 1.4F * push;
        }

        // В лежачем положении руки работают как при ползании.
        if (k >= 1.0F) {
            float swing = (float) Math.sin(limbSwing * 0.6F)
                    * Math.min(1.0F, limbSwingAmount * 4.0F) * 0.7F;
            model.rightArm.xRot = -2.5F + swing;
            model.leftArm.xRot = -2.5F - swing;
        }
    }
}
