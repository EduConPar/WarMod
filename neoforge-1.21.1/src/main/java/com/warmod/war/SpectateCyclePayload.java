package com.warmod.war;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.resources.ResourceLocation;

public record SpectateCyclePayload(int direction) implements CustomPacketPayload {
   public static final Type<SpectateCyclePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "spectate_cycle"));
   public static final StreamCodec<RegistryFriendlyByteBuf, SpectateCyclePayload> CODEC = StreamCodec.composite(
      ByteBufCodecs.VAR_INT, SpectateCyclePayload::direction, SpectateCyclePayload::new
   );

   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
