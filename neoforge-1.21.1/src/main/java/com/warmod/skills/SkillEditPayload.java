package com.warmod.skills;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Un cambio del editor de árboles, hecho desde la pantalla: mover una casilla, enlazarla con otra,
 * crearla, borrarla o guardar.
 *
 * <p>Va como un JSON pequeño y no como veinte paquetes distintos porque las operaciones son muchas y
 * cambian a menudo; el servidor lo lee, comprueba que quien lo manda tiene permisos y lo aplica.
 */
public record SkillEditPayload(String operation) implements CustomPacketPayload {
   public static final Type<SkillEditPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "skill_edit"));
   public static final StreamCodec<RegistryFriendlyByteBuf, SkillEditPayload> CODEC =
      StreamCodec.composite(ByteBufCodecs.stringUtf8(4096), SkillEditPayload::operation, SkillEditPayload::new);

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
