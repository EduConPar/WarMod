package com.warmod.fancymenu;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * No lleva nada y no se manda nunca: el cliente que lo tiene registrado es uno que sabe pintar el libro
 * de la compañía por sí mismo, y así el servidor lo distingue de los anteriores (ver
 * {@link MenuMirror#NATIVE_BOOK}).
 */
public record NativeBookPayload() implements CustomPacketPayload {
   public static final Type<NativeBookPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "native_book"));
   public static final StreamCodec<RegistryFriendlyByteBuf, NativeBookPayload> CODEC = StreamCodec.unit(new NativeBookPayload());

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
