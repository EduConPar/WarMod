package com.warmod.company;

import com.mojang.serialization.Dynamic;
import com.warmod.WarMod;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;

/**
 * Pilas de objetos a texto y de vuelta, para guardarlas en el JSON del estado.
 *
 * <p>Pasa por el códec de {@link ItemStack} en vez de anotar id y cantidad a mano porque lo guardado
 * puede llevar encantamientos, nombre o cualquier otro componente, y perderlos al guardar sería
 * robarle a alguien. Es la misma técnica que usan las recompensas del mod bounty.
 */
public final class StackCodec {
   private StackCodec() {
   }

   /** Una casilla vacía se guarda como cadena vacía. */
   public static String encode(ItemStack stack, HolderLookup.Provider registries) {
      if (stack.isEmpty()) {
         return "";
      }

      RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
      Tag encoded = ItemStack.CODEC.encodeStart(ops, stack).getOrThrow();
      return encoded instanceof CompoundTag compound ? NbtUtils.structureToSnbt(compound) : "";
   }

   public static ItemStack decode(String encoded, HolderLookup.Provider registries) {
      if (encoded == null || encoded.isEmpty()) {
         return ItemStack.EMPTY;
      }

      try {
         CompoundTag nbt = NbtUtils.snbtToStructure(encoded);
         RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
         return ItemStack.CODEC.parse(new Dynamic<>(ops, nbt)).result().orElse(ItemStack.EMPTY);
      } catch (Exception e) {
         // Una pila ilegible no debe tumbar el almacén entero: se pierde esa y se sigue.
         WarMod.LOGGER.error("No se pudo leer una pila guardada; se omite", e);
         return ItemStack.EMPTY;
      }
   }

   public static List<String> encodeAll(List<ItemStack> stacks, HolderLookup.Provider registries) {
      List<String> out = new ArrayList<>(stacks.size());
      for (ItemStack stack : stacks) {
         out.add(encode(stack, registries));
      }

      return out;
   }

   public static List<ItemStack> decodeAll(List<String> encoded, HolderLookup.Provider registries) {
      List<ItemStack> out = new ArrayList<>(encoded.size());
      for (String line : encoded) {
         out.add(decode(line, registries));
      }

      return out;
   }
}
