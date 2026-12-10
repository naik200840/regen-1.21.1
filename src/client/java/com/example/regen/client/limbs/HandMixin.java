package com.example.regen.client.limbs;

import com.example.regen.Limbs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hides a missing first-person arm until it has regrown. */
@Mixin(PlayerRenderer.class)
public class HandMixin {
    @Inject(method = "renderRightHand", at = @At("HEAD"), cancellable = true)
    private void regen$right(PoseStack poseStack, MultiBufferSource buffers, int light,
                             AbstractClientPlayer player, CallbackInfo ci) {
        if (Minecraft.getInstance().player == player && Limbs.scale(player.getId(), 0) < 1.0F) ci.cancel();
    }

    @Inject(method = "renderLeftHand", at = @At("HEAD"), cancellable = true)
    private void regen$left(PoseStack poseStack, MultiBufferSource buffers, int light,
                            AbstractClientPlayer player, CallbackInfo ci) {
        if (Minecraft.getInstance().player == player && Limbs.scale(player.getId(), 1) < 1.0F) ci.cancel();
    }
}
