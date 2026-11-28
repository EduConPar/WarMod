package com.warmod.party;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Dónde están los demás miembros de tu party que comparten dimensión contigo: lo que pinta la barra de
 * localización. Es el sustituto del paquete de waypoints de la 1.21.6, que en la 1.21.1 no existe.
 *
 * <p>Va la posición de los ojos. El cliente la usa tal cual si ese jugador está lejos; si lo tiene
 * cargado, prefiere su posición interpolada, que se mueve suave entre paquete y paquete.
 */
public record PartyLocatorPayload(List<Point> points) implements CustomPacketPayload {
   public static final Type<PartyLocatorPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "party_locator"));

   public record Point(UUID id, double x, double y, double z) {
      static final StreamCodec<RegistryFriendlyByteBuf, Point> CODEC = StreamCodec.composite(
         UUIDUtil.STREAM_CODEC, Point::id,
         ByteBufCodecs.DOUBLE, Point::x,
         ByteBufCodecs.DOUBLE, Point::y,
         ByteBufCodecs.DOUBLE, Point::z,
         Point::new
      );
   }

   public static final StreamCodec<RegistryFriendlyByteBuf, PartyLocatorPayload> CODEC = StreamCodec.composite(
      Point.CODEC.apply(ByteBufCodecs.list(PartyBook.MAX_MEMBERS)), PartyLocatorPayload::points, PartyLocatorPayload::new
   );

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
