package com.warmod.classes;

import com.warmod.i18n.Msg;
import com.warmod.WarMod;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Lo de Create que no basta con ser ingeniero: hace falta, además, haber comprado el árbol de otra clase.
 *
 * <p>Es la mitad técnica de la magia y de la forja. Encantar con Create (Enchantment Industry) es de un
 * ingeniero que sabe de magia, así que pide el árbol del mago; la línea de Create de la forja —la brasa,
 * el aceite y el plano— es de un ingeniero que sabe de armas, y pide el del guerrero. Con los dos árboles se
 * tienen las dos cosas. Un mago o un guerrero de verdad no entran: esto sigue siendo cosa de ingenieros.
 *
 * <p>Vale para las tres cosas a la vez —fabricar a mano, usar el objeto y tocar el bloque—, al revés que
 * el resto de Create, que cualquiera puede usar. Se decide por namespace (de la config, para un addon
 * entero) o por etiqueta, objeto a objeto:
 *
 * <table>
 *   <tr><td>{@code warmod:ingeniero_arbol_<clase>}</td><td>objetos</td></tr>
 *   <tr><td>{@code warmod:ingeniero_arbol_<clase>_blocks}</td><td>bloques</td></tr>
 * </table>
 *
 * <p>Con los árboles de habilidades apagados no hay árbol que comprar, así que queda en «solo el ingeniero».
 */
public final class TreeGates {
   /** Los árboles que pueden hacer falta. El del ingeniero no: eso ya lo pide ser ingeniero. */
   private static final List<PlayerClass> TREES = List.of(PlayerClass.MAGE, PlayerClass.WARRIOR);

   private static final Map<PlayerClass, TagKey<Item>> ITEMS = new EnumMap<>(PlayerClass.class);
   private static final Map<PlayerClass, TagKey<Block>> BLOCKS = new EnumMap<>(PlayerClass.class);
   private static final Map<PlayerClass, Set<String>> NAMESPACES = new EnumMap<>(PlayerClass.class);

   static {
      for (PlayerClass tree : TREES) {
         String path = "ingeniero_arbol_" + tree.id;
         ITEMS.put(tree, TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, path)));
         BLOCKS.put(tree, TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, path + "_blocks")));
         NAMESPACES.put(tree, Set.of());
      }
   }

   private TreeGates() {
   }

   /** Se llama al arrancar el servidor con lo que diga la config. */
   public static void configure(List<String> mageNamespaces, List<String> warriorNamespaces) {
      NAMESPACES.put(PlayerClass.MAGE, lower(mageNamespaces));
      NAMESPACES.put(PlayerClass.WARRIOR, lower(warriorNamespaces));
      WarMod.LOGGER.info("Clases: ingeniero con árbol de mago para {}; con árbol de guerrero para {}",
         NAMESPACES.get(PlayerClass.MAGE), NAMESPACES.get(PlayerClass.WARRIOR));
   }

   /** El árbol que pide ese objeto, si pide alguno. */
   public static Optional<PlayerClass> of(ItemStack stack) {
      if (stack.isEmpty()) {
         return Optional.empty();
      }

      for (PlayerClass tree : TREES) {
         if (stack.is(ITEMS.get(tree))) {
            return Optional.of(tree);
         }
      }

      return byNamespace(BuiltInRegistries.ITEM.getKey(stack.getItem()));
   }

   /** El árbol que pide ese bloque, si pide alguno. */
   public static Optional<PlayerClass> of(BlockState state) {
      for (PlayerClass tree : TREES) {
         if (state.is(BLOCKS.get(tree))) {
            return Optional.of(tree);
         }
      }

      return byNamespace(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
   }

   /**
    * ¿Le deja? Sin clase todavía, sí —como en todas las reglas de clase—; si no, tiene que ser ingeniero y
    * tener ese árbol.
    */
   public static boolean allows(ServerPlayer player, PlayerClass tree) {
      Optional<PlayerClass> actual = ClassStore.get(player.getUUID());
      if (actual.isEmpty()) {
         return true;
      }

      if (actual.get() != PlayerClass.ENGINEER) {
         return false;
      }

      return !WarMod.config.enableSkillTrees || com.warmod.skills.SkillManager.hasAccess(player, tree);
   }

   /** Para {@code /clase info}: qué ha entrado de cada árbol. */
   public static String summary(PlayerClass tree) {
      int items = BuiltInRegistries.ITEM.getTag(ITEMS.get(tree)).map(net.minecraft.core.HolderSet.Named::size).orElse(0);
      int blocks = BuiltInRegistries.BLOCK.getTag(BLOCKS.get(tree)).map(net.minecraft.core.HolderSet.Named::size).orElse(0);
      List<String> list = new java.util.ArrayList<>(NAMESPACES.get(tree));
      list.sort(String::compareTo);
      return (list.isEmpty() ? Msg.raw("warmod.ui.tree_gates.1") : String.join(", ", list))
         + " + " + items + Msg.raw("warmod.ui.tree_gates.2") + blocks + Msg.raw("warmod.ui.tree_gates.3");
   }

   public static List<PlayerClass> trees() {
      return TREES;
   }

   private static Optional<PlayerClass> byNamespace(ResourceLocation id) {
      if (id == null) {
         return Optional.empty();
      }

      for (PlayerClass tree : TREES) {
         if (NAMESPACES.get(tree).contains(id.getNamespace())) {
            return Optional.of(tree);
         }
      }

      return Optional.empty();
   }

   private static Set<String> lower(List<String> ids) {
      Set<String> out = new HashSet<>();
      if (ids != null) {
         ids.forEach(id -> out.add(id.toLowerCase(Locale.ROOT)));
      }

      return Set.copyOf(out);
   }
}
