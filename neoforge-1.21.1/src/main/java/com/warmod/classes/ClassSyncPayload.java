package com.warmod.classes;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Le dice al cliente qué clase tiene, para lo poco que necesita saberlo.
 *
 * <p>La clase vive en el servidor y casi todas las restricciones se resuelven allí, así que esto no
 * existía. Hace falta para el HUD: la barra de maná de Iron's Spellbooks se dibuja en el cliente, y
 * que esté siempre puesta para el mago y solo cuando hace falta para los demás es una decisión que
 * hay que tomar en cada fotograma, donde no se puede preguntar al servidor.
 *
 * <p>Va con el id de texto y no con el {@code ordinal()} del enum por lo mismo que el fichero de
 * guardado: reordenar el enum no puede convertir a los magos en guerreros. La cadena vacía significa
 * «todavía sin clase».
 */
public record ClassSyncPayload(String classId) implements CustomPacketPayload {
   public static final Type<ClassSyncPayload> TYPE =
      new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "player_class"));
   public static final StreamCodec<RegistryFriendlyByteBuf, ClassSyncPayload> CODEC =
      StreamCodec.composite(ByteBufCodecs.STRING_UTF8, ClassSyncPayload::classId, ClassSyncPayload::new);

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
