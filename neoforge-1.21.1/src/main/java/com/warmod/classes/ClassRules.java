package com.warmod.classes;

import com.warmod.i18n.Msg;
import com.warmod.WarMod;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Quién puede usar qué. Es la parte del sistema pensada para crecer sin tocar Java.
 *
 * <p>Cada clase tiene tres etiquetas en {@code data/warmod/tags/}, y el reparto entre ellas responde a
 * que <i>usar</i>, <i>fabricar</i> y <i>tocar un bloque</i> son restricciones distintas y no siempre
 * van juntas: el ingeniero es el único que fabrica cosas de Create, pero cualquiera puede subirse a
 * un tren ya construido.
 *
 * <table>
 *   <tr><td>{@code warmod:<clase>_only}</td><td>objetos</td><td>solo esa clase puede empuñarlos o vestirlos</td></tr>
 *   <tr><td>{@code warmod:<clase>_craft_only}</td><td>objetos</td><td>solo esa clase puede fabricarlos a mano</td></tr>
 *   <tr><td>{@code warmod:<clase>_blocks}</td><td>bloques</td><td>solo esa clase puede interactuar con ellos</td></tr>
 * </table>
 *
 * <p>Añadir un objeto exclusivo más adelante es meter su id en el JSON que toque —del mod o de un
 * datapack del servidor, que tiene prioridad—, sin recompilar nada.
 *
 * <p>La única regla que no cabe en una etiqueta es la de Create: son miles de objetos repartidos por
 * un puñado de mods y sin nada que los agrupe, así que esa va por namespace (ver {@link CreateFamily}).
 */
public final class ClassRules {
   private static final Map<PlayerClass, TagKey<Item>> USE = new EnumMap<>(PlayerClass.class);
   private static final Map<PlayerClass, TagKey<Item>> CRAFT = new EnumMap<>(PlayerClass.class);
   private static final Map<PlayerClass, TagKey<Block>> BLOCKS = new EnumMap<>(PlayerClass.class);
   /**
    * Armadura que solo vale para verse: se lleva en el hueco cosmético, nunca en el de armadura.
    *
    * <p>No va por clase, va por objeto, así que no entra en los mapas de arriba. La rellenan las
    * piezas de Epic Knights, que se quedaron sin receta y sin protección y existen solo para el
    * aspecto (ver {@code data/warmod/tags/item/armadura_cosmetica.json}).
    */
   public static final TagKey<Item> COSMETIC_ARMOUR = itemTag("armadura_cosmetica");

   static {
      for (PlayerClass playerClass : PlayerClass.values()) {
         USE.put(playerClass, itemTag(playerClass.id + "_only"));
         CRAFT.put(playerClass, itemTag(playerClass.id + "_craft_only"));
         BLOCKS.put(playerClass, blockTag(playerClass.id + "_blocks"));
      }
   }

   private ClassRules() {
   }

   /**
    * ¿Es una pieza que solo sirve de adorno?
    *
    * <p>Se pregunta por la etiqueta y no por el mod que la trae: así el servidor puede sumar piezas
    * de otro sitio a la misma regla sin tocar código.
    */
   public static boolean isCosmeticArmour(ItemStack stack) {
      return !stack.isEmpty() && stack.is(COSMETIC_ARMOUR);
   }

   /** La clase a la que pertenece en exclusiva empuñar o vestir ese objeto, si es de alguna. */
   public static Optional<PlayerClass> useOwner(ItemStack stack) {
      if (stack.isEmpty()) {
         return Optional.empty();
      }

      for (Map.Entry<PlayerClass, TagKey<Item>> entry : USE.entrySet()) {
         if (stack.is(entry.getValue())) {
            return Optional.of(entry.getKey());
         }
      }

      return Optional.empty();
   }

   /**
    * La clase a la que pertenece en exclusiva <i>fabricar</i> ese objeto.
    *
    * <p>Manda la etiqueta: si alguien mete un objeto de Create en {@code warmod:mage_craft_only}, ese
    * objeto pasa a ser del mago pese al namespace. La regla por namespace solo decide lo que las
    * etiquetas no mencionan, que es el 99,9 % del catálogo de Create.
    */
   public static Optional<PlayerClass> craftOwner(ItemStack stack) {
      if (stack.isEmpty()) {
         return Optional.empty();
      }

      for (Map.Entry<PlayerClass, TagKey<Item>> entry : CRAFT.entrySet()) {
         if (stack.is(entry.getValue())) {
            return Optional.of(entry.getKey());
         }
      }

      ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
      if (id != null && CreateFamily.contains(id.getNamespace())) {
         return Optional.of(PlayerClass.ENGINEER);
      }

      return Optional.empty();
   }

   /** La clase a la que pertenece en exclusiva interactuar con ese bloque, si es de alguna. */
   public static Optional<PlayerClass> blockOwner(BlockState state) {
      for (Map.Entry<PlayerClass, TagKey<Block>> entry : BLOCKS.entrySet()) {
         if (state.is(entry.getValue())) {
            return Optional.of(entry.getKey());
         }
      }

      return Optional.empty();
   }

   /**
    * La clase de un jugador, venga de donde venga.
    *
    * <p>El servidor la tiene en {@link ClassStore} y el cliente en {@link ClassClientState}, y hay
    * comprobaciones —abrir el libro de habilidades, por ejemplo— que ocurren en los dos lados. Esto
    * evita que cada sitio tenga que acordarse de en cuál está.
    *
    * <p>Que el cliente responda por sí mismo no debilita nada: lo que decide de verdad siempre se
    * vuelve a comprobar en el servidor.
    */
   public static Optional<PlayerClass> of(net.minecraft.world.entity.player.Player player) {
      if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
         return ClassStore.get(serverPlayer.getUUID());
      }

      return ClassClientState.current();
   }

   /**
    * ¿Le está permitido a esa clase? Un jugador todavía sin clase no tiene nada prohibido: está
    * viendo el menú de elección y no debería quedarse encerrado por culpa de lo que lleve encima.
    */
   public static boolean allows(Optional<PlayerClass> owner, PlayerClass actual) {
      return owner.isEmpty() || owner.get() == actual;
   }

   /**
    * Cuántos objetos y bloques tiene reservados esa clase ahora mismo.
    *
    * <p>Existe porque una etiqueta que no resuelve no da error: una entrada con {@code required:false}
    * que apunte a un mod que no está —o a una ruta mal escrita— se salta en silencio y la restricción
    * simplemente no se aplica. Con esto, {@code /clase info} enseña si lo que se editó ha entrado.
    */
   public static String summary(PlayerClass playerClass) {
      return count(BuiltInRegistries.ITEM, USE.get(playerClass)) + Msg.raw("warmod.ui.class_rules.1")
         + count(BuiltInRegistries.ITEM, CRAFT.get(playerClass)) + Msg.raw("warmod.ui.class_rules.2")
         + count(BuiltInRegistries.BLOCK, BLOCKS.get(playerClass)) + Msg.raw("warmod.ui.class_rules.3");
   }

   /** Cuántas piezas cosméticas ha resuelto la etiqueta, para que {@code /clase info} lo enseñe. */
   public static int cosmeticArmourCount() {
      return count(BuiltInRegistries.ITEM, COSMETIC_ARMOUR);
   }

   private static <T> int count(net.minecraft.core.Registry<T> registry, TagKey<T> tag) {
      return registry.getTag(tag).map(net.minecraft.core.HolderSet.Named::size).orElse(0);
   }

   private static TagKey<Item> itemTag(String path) {
      return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, path));
   }

   private static TagKey<Block> blockTag(String path) {
      return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, path));
   }
}
