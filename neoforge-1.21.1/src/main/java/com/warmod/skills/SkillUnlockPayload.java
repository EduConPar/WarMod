package com.warmod.skills;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * El cliente pide desbloquear una habilidad al hacer clic en ella.
 *
 * <p>Es solo una petición: el servidor vuelve a comprobarlo todo —clase, requisitos, grupo de elección
 * y puntos— y contesta con el estado nuevo, así que un cliente trucado no consigue nada.
 */
public record SkillUnlockPayload(String treeId, String nodeId) implements CustomPacketPayload {
   public static final Type<SkillUnlockPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "skill_unlock"));
   public static final StreamCodec<RegistryFriendlyByteBuf, SkillUnlockPayload> CODEC = StreamCodec.composite(
      ByteBufCodecs.STRING_UTF8, SkillUnlockPayload::treeId,
      ByteBufCodecs.STRING_UTF8, SkillUnlockPayload::nodeId,
      SkillUnlockPayload::new
   );

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
