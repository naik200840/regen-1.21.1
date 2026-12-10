package com.example.regen.client.limbs;

import net.minecraft.client.model.PlayerModel;

import java.util.Map;
import java.util.WeakHashMap;

/** Stores the entity id for the PlayerModel currently being animated/rendered. */
public final class PlayerModelPoseState {
    private static final Map<PlayerModel<?>, Integer> PLAYER_IDS = new WeakHashMap<>();

    private PlayerModelPoseState() {
    }

    public static synchronized void set(PlayerModel<?> model, int entityId) {
        PLAYER_IDS.put(model, entityId);
    }

    public static synchronized int get(PlayerModel<?> model) {
        return PLAYER_IDS.getOrDefault(model, -1);
    }
}
