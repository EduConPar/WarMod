package com.warmod.mail;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Le pide al cliente que abra el chat con un texto ya escrito.
 *
 * <p>Vanilla solo sabe sugerir un comando al hacer clic en un texto del chat, no desde un menú. Con esto
 * un clic en el menú deja al jugador con {@code /correo ...} listo para completar.
 */
public record OpenChatPayload(String text) implements CustomPacketPayload {
   public static final Type<OpenChatPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "open_chat"));
   public static final StreamCodec<RegistryFriendlyByteBuf, OpenChatPayload> CODEC = StreamCodec.composite(
      ByteBufCodecs.STRING_UTF8, OpenChatPayload::text, OpenChatPayload::new
   );

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
