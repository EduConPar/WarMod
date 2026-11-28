package com.warmod.classes;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Los hechizos que se le ofrecen al jugador para elegir los del mago, por id de registro y en el orden
 * de las casillas: la primera es la 1 de {@code /clase elegir mago}.
 */
public record ClassOfferPayload(List<String> spells) implements CustomPacketPayload {
   public static final Type<ClassOfferPayload> TYPE =
      new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "class_offer"));
   public static final StreamCodec<RegistryFriendlyByteBuf, ClassOfferPayload> CODEC =
      StreamCodec.composite(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), ClassOfferPayload::spells, ClassOfferPayload::new);

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
