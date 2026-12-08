package com.warmod.classes;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Pide al cliente que abra la pantalla de elegir clase que pinta el propio warMod, con lo que hay para
 * elegir: las armas del guerrero y los hechizos que se le ofrecen al mago, por id de registro y en el
 * orden de sus casillas, y cuántos hechizos tiene que quedarse.
 */
public record NativeClassScreenPayload(List<String> weapons, List<String> spells, int picks) implements CustomPacketPayload {
   public static final Type<NativeClassScreenPayload> TYPE =
      new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "native_class_screen"));
   public static final StreamCodec<RegistryFriendlyByteBuf, NativeClassScreenPayload> CODEC = StreamCodec.composite(
      ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()),
      NativeClassScreenPayload::weapons,
      ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()),
      NativeClassScreenPayload::spells,
      ByteBufCodecs.VAR_INT,
      NativeClassScreenPayload::picks,
      NativeClassScreenPayload::new
   );

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
