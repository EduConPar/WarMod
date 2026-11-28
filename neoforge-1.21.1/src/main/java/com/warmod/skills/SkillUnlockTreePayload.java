package com.warmod.skills;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** El cliente pide comprar el árbol de otra clase. Como con las habilidades, el servidor lo comprueba todo. */
public record SkillUnlockTreePayload(String treeId) implements CustomPacketPayload {
   public static final Type<SkillUnlockTreePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "skill_unlock_tree"));
   public static final StreamCodec<RegistryFriendlyByteBuf, SkillUnlockTreePayload> CODEC =
      StreamCodec.composite(ByteBufCodecs.STRING_UTF8, SkillUnlockTreePayload::treeId, SkillUnlockTreePayload::new);

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
