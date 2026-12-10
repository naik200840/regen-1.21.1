package com.example.regen;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

public final class LimbSync {
    private LimbSync() {
    }

    // Отправляет событие самому игроку и всем, кто сейчас его отслеживает.
    public static void send(ServerPlayer player, int kind, int index) {
        long age = kind == 0 ? Limbs.age(player.getId(), index) : Limbs.tornAge(player.getId(), index);
        int elapsed = age == Long.MAX_VALUE ? 0 : (int) Math.min(Integer.MAX_VALUE, Math.max(0L, age));
        LimbEventPayload payload = new LimbEventPayload(player.getId(), kind, index, elapsed);
        ServerPlayNetworking.send(player, payload);
        for (ServerPlayer other : PlayerLookup.tracking(player)) {
            if (other != player) ServerPlayNetworking.send(other, payload);
        }
    }

    /** Sends the current limb trauma percentage to the player and its trackers. */
    public static void sendLimbDamage(ServerPlayer player, int limb) {
        int percent = Limbs.limbDamagePercent(player.getId(), limb);
        LimbEventPayload payload = new LimbEventPayload(player.getId(), 2, limb, percent);
        ServerPlayNetworking.send(player, payload);
        for (ServerPlayer other : PlayerLookup.tracking(player)) {
            if (other != player) ServerPlayNetworking.send(other, payload);
        }
    }

    public static void sendSnapshot(ServerPlayer subject, ServerPlayer recipient) {
        int[] lost = new int[4];
        int[] torn = new int[Limbs.SPOTS];
        int[] damage = new int[4];

        for (int i = 0; i < lost.length; i++) {
            long age = Limbs.age(subject.getId(), i);
            lost[i] = age >= Limbs.TOTAL ? -1 : (int) Math.min(Integer.MAX_VALUE, age);
        }
        for (int i = 0; i < torn.length; i++) {
            long age = Limbs.tornAge(subject.getId(), i);
            torn[i] = age >= Limbs.TORN_TIME ? -1 : (int) Math.min(Integer.MAX_VALUE, age);
        }
        for (int i = 0; i < damage.length; i++) damage[i] = Limbs.limbDamagePercent(subject.getId(), i);

        ServerPlayNetworking.send(recipient, new LimbStatePayload(subject.getId(), lost, torn, damage));
    }

    /** Refreshes snapshots for the player and everyone currently tracking them. */
    public static void syncTracking(ServerPlayer subject) {
        sendSnapshot(subject, subject);
        for (ServerPlayer watcher : PlayerLookup.tracking(subject)) {
            if (watcher != subject) sendSnapshot(subject, watcher);
        }
    }
}
