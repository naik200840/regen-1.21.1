package com.example.regen.client;

import com.example.regen.LimbEventPayload;
import com.example.regen.LimbStatePayload;
import com.example.regen.Limbs;
import com.example.regen.ModEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

public class RegenClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ModEntities.LIMB, LimbRenderer::new);
        AnatomyHologramHud.register();

        ClientPlayNetworking.registerGlobalReceiver(LimbEventPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (payload.kind() == 0) Limbs.markLost(payload.entityId(), payload.index(), payload.elapsed());
                    else if (payload.kind() == 1) Limbs.markTorn(payload.entityId(), payload.index(), payload.elapsed());
                    else if (payload.kind() == 2) Limbs.setLimbDamage(payload.entityId(), payload.index(), payload.elapsed());
                }));

        ClientPlayNetworking.registerGlobalReceiver(LimbStatePayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    Limbs.applySnapshot(payload.entityId(), payload.lostElapsed(), payload.tornElapsed());
                    Limbs.setLimbDamageSnapshot(payload.entityId(), payload.limbDamage());
                }));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> Limbs.clearAll());
        ClientTickEvents.END_CLIENT_TICK.register(RegenClient::tickVisualEffects);

        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
            if (renderer instanceof PlayerRenderer playerRenderer) {
                helper.register(new WoundLayer(playerRenderer));
            }
        });
    }

    private static void tickVisualEffects(Minecraft client) {
        if (client.level == null || client.player == null || client.level.getGameTime() % 3 != 0) return;

        Player viewer = client.player;
        for (Player target : client.level.players()) {
            if (target.isInvisible() || target.distanceToSqr(viewer) > 24.0 * 24.0) continue;

            int entityId = target.getId();
            int wounds = Limbs.activeWounds(entityId);
            if (wounds > 0 && target.tickCount % 12 == 0) {
                double x = target.getX() + (client.level.random.nextDouble() - 0.5) * 0.42;
                double y = target.getY() + 0.88 + client.level.random.nextDouble() * 0.48;
                double z = target.getZ() + (client.level.random.nextDouble() - 0.5) * 0.34;
                client.level.addParticle(ParticleTypes.DAMAGE_INDICATOR, x, y, z, 0.0, 0.015, 0.0);
            }

            for (int limb = 0; limb < 4; limb++) {
                long age = Limbs.age(entityId, limb);
                if (age >= Limbs.TOTAL) continue;

                double side = (limb == 0 || limb == 2) ? -0.19 : 0.19;
                double height = limb < 2 ? 1.28 : 0.58;
                double x = target.getX() + side + (client.level.random.nextDouble() - 0.5) * 0.12;
                double y = target.getY() + height + client.level.random.nextDouble() * 0.16;
                double z = target.getZ() + (client.level.random.nextDouble() - 0.5) * 0.16;

                if (age < 900 && target.tickCount % 6 == 0) {
                    client.level.addParticle(ParticleTypes.CRIT, x, y, z, 0.0, 0.025, 0.0);
                } else if (age >= Limbs.STUMP && target.tickCount % 8 == 0) {
                    client.level.addParticle(ParticleTypes.DAMAGE_INDICATOR,
                            x, y, z, (client.level.random.nextDouble() - 0.5) * 0.012,
                            -0.035, (client.level.random.nextDouble() - 0.5) * 0.012);
                }
            }
        }
    }

    private static class WoundLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
        WoundLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
            super(parent);
        }

        private void draw(String name, PoseStack poseStack, MultiBufferSource buffers,
                          int light, AbstractClientPlayer player) {
            ResourceLocation texture = ResourceLocation.fromNamespaceAndPath(
                    "regen", "textures/entity/" + name + ".png");
            renderColoredCutoutModel(getParentModel(), texture, poseStack, buffers, light, player, -1);
        }

        @Override
        public void render(PoseStack poseStack, MultiBufferSource buffers, int light,
                           AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
                           float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
            int id = player.getId();
            for (int spot = 0; spot < Limbs.SPOTS; spot++) {
                int stage = Limbs.tornStage(id, spot);
                if (stage > 0) draw("torn" + spot + "_" + stage, poseStack, buffers, light, player);
            }

            float health = player.getHealth() / Math.max(1.0F, player.getMaxHealth());
            int stage = health < 0.35F ? 3 : health < 0.65F ? 2 : health < 0.95F ? 1 : 0;
            if (stage > 0) draw("wounds" + stage, poseStack, buffers, light, player);
        }
    }
}
