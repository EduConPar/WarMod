package com.warmod.skills;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Lo que lleva el jugador en los árboles: su clase, los puntos libres, los árboles de otras clases que
 * ha comprado y lo desbloqueado en todos.
 *
 * @param classId  vacío si aún no tiene clase.
 * @param treeCost lo que cuesta abrir el árbol de otra clase en este servidor.
 * @param unlocked habilidades desbloqueadas como {@code árbol/habilidad}.
 * @param open     abrir la ventana al llegar; lo usa {@code /habilidades}.
 */
public record SkillStatePayload(String classId, int points, int treeCost, List<String> extraTrees, List<String> unlocked, boolean open)
   implements CustomPacketPayload {
   public static final String SEPARATOR = "/";

   public static final Type<SkillStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "skill_state"));
   public static final StreamCodec<RegistryFriendlyByteBuf, SkillStatePayload> CODEC = StreamCodec.composite(
      ByteBufCodecs.STRING_UTF8, SkillStatePayload::classId,
      ByteBufCodecs.VAR_INT, SkillStatePayload::points,
      ByteBufCodecs.VAR_INT, SkillStatePayload::treeCost,
      ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), SkillStatePayload::extraTrees,
      ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), SkillStatePayload::unlocked,
      ByteBufCodecs.BOOL, SkillStatePayload::open,
      SkillStatePayload::new
   );

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
