package com.example.regen;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Full snapshot of a player's temporary limb and wound state.
 * Values are elapsed milliseconds, or -1 when that slot is inactive.
 */
public record LimbStatePayload(int entityId, int[] lostElapsed, int[] tornElapsed, int[] limbDamage)
        implements CustomPacketPayload {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Regen.MOD_ID, "limb_state");
    public static final Type<LimbStatePayload> TYPE = new Type<>(ID);

    public static final StreamCodec<RegistryFriendlyByteBuf, LimbStatePayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, payload) -> {
                        buf.writeVarInt(payload.entityId());
                        for (int value : payload.lostElapsed()) buf.writeVarInt(value);
                        for (int value : payload.tornElapsed()) buf.writeVarInt(value);
                        for (int value : payload.limbDamage()) buf.writeVarInt(value);
                    },
                    buf -> {
                        int entityId = buf.readVarInt();
                        int[] lost = new int[4];
                        int[] torn = new int[Limbs.SPOTS];
                        int[] damage = new int[4];
                        for (int i = 0; i < lost.length; i++) lost[i] = buf.readVarInt();
                        for (int i = 0; i < torn.length; i++) torn[i] = buf.readVarInt();
                        for (int i = 0; i < damage.length; i++) damage[i] = buf.readVarInt();
                        return new LimbStatePayload(entityId, lost, torn, damage);
                    });

    public LimbStatePayload {
        if (lostElapsed == null || lostElapsed.length != 4) {
            throw new IllegalArgumentException("lostElapsed must contain 4 values");
        }
        if (tornElapsed == null || tornElapsed.length != Limbs.SPOTS) {
            throw new IllegalArgumentException("tornElapsed must contain " + Limbs.SPOTS + " values");
        }
        if (limbDamage == null || limbDamage.length != 4) {
            throw new IllegalArgumentException("limbDamage must contain 4 values");
        }
        lostElapsed = lostElapsed.clone();
        tornElapsed = tornElapsed.clone();
        limbDamage = limbDamage.clone();
    }

    @Override
    public int[] lostElapsed() {
        return lostElapsed.clone();
    }

    @Override
    public int[] tornElapsed() {
        return tornElapsed.clone();
    }

    @Override
    public int[] limbDamage() {
        return limbDamage.clone();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
