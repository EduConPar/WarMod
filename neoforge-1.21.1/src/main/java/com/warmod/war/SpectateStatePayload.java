package com.warmod.war;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.ResourceLocation;

public record SpectateStatePayload(boolean active, int targetId) implements CustomPacketPayload {
   public static final Type<SpectateStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "spectate_state"));
   public static final StreamCodec<RegistryFriendlyByteBuf, SpectateStatePayload> CODEC = StreamCodec.composite(
      ByteBufCodecs.BOOL, SpectateStatePayload::active, ByteBufCodecs.VAR_INT, SpectateStatePayload::targetId, SpectateStatePayload::new
   );

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
