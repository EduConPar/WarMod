package com.warmod.classes;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Pide al cliente que abra la pantalla de FancyMenu de elegir clase, por su nombre. */
public record OpenClassScreenPayload(String gui) implements CustomPacketPayload {
   public static final Type<OpenClassScreenPayload> TYPE =
      new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "open_class_screen"));
   public static final StreamCodec<RegistryFriendlyByteBuf, OpenClassScreenPayload> CODEC =
      StreamCodec.composite(ByteBufCodecs.STRING_UTF8, OpenClassScreenPayload::gui, OpenClassScreenPayload::new);

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
