package com.warmod.fancymenu;

import com.warmod.api.CharacterPreview;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Los huecos de personaje del jugador, para la pantalla de selección de FancyMenu (ver {@link CharacterPreview}). */
public record CharacterSlotsPayload(List<CharacterPreview> slots) implements CustomPacketPayload {
   public static final Type<CharacterSlotsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "character_slots"));
   public static final StreamCodec<RegistryFriendlyByteBuf, CharacterSlotsPayload> CODEC = StreamCodec.composite(
      CharacterPreview.CODEC.apply(ByteBufCodecs.list()), CharacterSlotsPayload::slots, CharacterSlotsPayload::new
   );

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
