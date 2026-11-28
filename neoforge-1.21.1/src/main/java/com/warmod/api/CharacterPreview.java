package com.warmod.api;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * Lo que se enseña de un hueco de personaje en la pantalla de selección: si está bloqueado, vacío u
 * ocupado, y de un personaje, su clase, su nivel y lo que lleva puesto.
 *
 * <p>Las piezas son las que <i>se ven</i>: la cosmética si la hay y si no la armadura, que es lo que
 * dibuja el busto.
 *
 * @param slot  el número del hueco, desde 1 (el de {@code /personaje usar})
 * @param state {@link #LOCKED}, {@link #EMPTY} o {@link #TAKEN}
 * @param classId id de la clase, vacío si no tiene
 * @param level el nivel del personaje (hoy, sus puntos de habilidad ganados)
 */
public record CharacterPreview(
   int slot, String state, String classId, int level,
   ItemStack head, ItemStack chest, ItemStack legs, ItemStack feet, ItemStack mainHand, ItemStack offHand
) {
   public static final String LOCKED = "bloqueado";
   public static final String EMPTY = "vacio";
   public static final String TAKEN = "ocupado";

   public static CharacterPreview locked(int slot) {
      return new CharacterPreview(slot, LOCKED, "", 0, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
   }

   public static CharacterPreview empty(int slot) {
      return new CharacterPreview(slot, EMPTY, "", 0, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
   }

   public static final StreamCodec<RegistryFriendlyByteBuf, CharacterPreview> CODEC = StreamCodec.of(
      (buf, preview) -> {
         ByteBufCodecs.VAR_INT.encode(buf, preview.slot());
         ByteBufCodecs.STRING_UTF8.encode(buf, preview.state());
         ByteBufCodecs.STRING_UTF8.encode(buf, preview.classId());
         ByteBufCodecs.VAR_INT.encode(buf, preview.level());
         for (ItemStack stack : new ItemStack[]{preview.head(), preview.chest(), preview.legs(), preview.feet(), preview.mainHand(), preview.offHand()}) {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, stack);
         }
      },
      buf -> new CharacterPreview(
         ByteBufCodecs.VAR_INT.decode(buf),
         ByteBufCodecs.STRING_UTF8.decode(buf),
         ByteBufCodecs.STRING_UTF8.decode(buf),
         ByteBufCodecs.VAR_INT.decode(buf),
         ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
         ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
         ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
         ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
         ItemStack.OPTIONAL_STREAM_CODEC.decode(buf),
         ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)
      )
   );
}
