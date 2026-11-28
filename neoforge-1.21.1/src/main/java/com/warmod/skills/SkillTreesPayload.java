package com.warmod.skills;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Los árboles, para que el cliente pueda pintarlos.
 *
 * <p>Van en el mismo JSON del datapack (ver {@link SkillTrees}) y se mandan al entrar y cada vez que
 * se recargan los datapacks. Con ellos va cuánto vale cada punto de cada estadística según la config
 * del servidor, para que el recuadro de una habilidad diga «+5 % de daño» y no solo «+1 fuerza».
 *
 * <p>El límite de 32 767 caracteres que traen por defecto las cadenas se queda corto para el árbol del
 * mago, así que se sube: sigue muy lejos del megabyte que admite un paquete de cliente.
 */
public record SkillTreesPayload(String trees, String scaling) implements CustomPacketPayload {
   private static final int MAX_JSON = 1 << 18;

   public static final Type<SkillTreesPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "skill_trees"));
   public static final StreamCodec<RegistryFriendlyByteBuf, SkillTreesPayload> CODEC = StreamCodec.composite(
      ByteBufCodecs.stringUtf8(MAX_JSON), SkillTreesPayload::trees,
      ByteBufCodecs.stringUtf8(MAX_JSON), SkillTreesPayload::scaling,
      SkillTreesPayload::new
   );

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
