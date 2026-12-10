package com.example.regen;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

// Сервер сообщает клиентам о повреждении и передаёт точный возраст события.
public record LimbEventPayload(int entityId, int kind, int index, int elapsed) implements CustomPacketPayload {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Regen.MOD_ID, "limb_event");
    public static final CustomPacketPayload.Type<LimbEventPayload> TYPE = new CustomPacketPayload.Type<>(ID);
    public static final StreamCodec<RegistryFriendlyByteBuf, LimbEventPayload> STREAM_CODEC =
        StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LimbEventPayload::entityId,
            ByteBufCodecs.VAR_INT, LimbEventPayload::kind,
            ByteBufCodecs.VAR_INT, LimbEventPayload::index,
            ByteBufCodecs.VAR_INT, LimbEventPayload::elapsed,
            LimbEventPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
