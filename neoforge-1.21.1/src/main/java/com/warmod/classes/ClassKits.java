package com.warmod.classes;

import com.warmod.WarMod;
import com.warmod.compat.SpellbookCompat;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * El equipo con el que arranca cada clase, una sola vez: al elegirla.
 *
 * <p>Los objetos se nombran por id de registro y no por constante de Java, que es lo que permite
 * repartir cosas de Iron's Spellbooks y de Create sin que warMod dependa de ellos para compilar. Lo
 * que no exista —porque ese mod no esté instalado— se salta con un aviso en el log; el jugador entra
 * igual, solo que con menos cosas.
 *
 * <p>El guerrero sale con cota de malla, un escudo y un arma a elegir, más cuatro piezas de Epic
 * Knights que no protegen: son solo el aspecto, y van al hueco cosmético. Es su único lujo, porque su
 * clase es «Minecraft de siempre» y adelantarle material de verdad sería justo lo contrario.
 */
public final class ClassKits {
   /** Lo que se viste. La armadura de mago va puesta, no suelta en el inventario. */
   private static final Map<PlayerClass, Map<EquipmentSlot, String>> WORN = new EnumMap<>(PlayerClass.class);
   /**
    * Lo que se viste en el hueco <i>cosmético</i>, por encima de la armadura de verdad.
    *
    * <p>Lo gestiona Cosmetic Armor Reworked. Sin ese mod no hay hueco donde ponerlo, así que la pieza
    * cae al inventario: se ve peor, pero no se pierde.
    */
   private static final Map<PlayerClass, Map<EquipmentSlot, String>> COSMETIC = new EnumMap<>(PlayerClass.class);
   /** Lo que se entrega al inventario. */
   private static final Map<PlayerClass, List<String>> CARRIED = new EnumMap<>(PlayerClass.class);
   /**
    * Candidatos de los que se entrega <b>uno solo</b>, sorteado.
    *
    * <p>El guerrero elige arma, no recibe seis. Se sortea entre las que existan de verdad en el
    * servidor: si Epic Fight no está, el sorteo se queda con la espada de hierro en vez de fallar.
    */
   private static final Map<PlayerClass, List<String>> ONE_OF = new EnumMap<>(PlayerClass.class);

   static {
      WORN.put(
         PlayerClass.MAGE,
         Map.of(
            EquipmentSlot.HEAD, "irons_spellbooks:wandering_magician_helmet",
            EquipmentSlot.CHEST, "irons_spellbooks:wandering_magician_chestplate",
            EquipmentSlot.LEGS, "irons_spellbooks:wandering_magician_leggings",
            EquipmentSlot.FEET, "irons_spellbooks:wandering_magician_boots"
         )
      );
      // El Ironbound Tome es el libro de hechizos de hierro; su id de registro no se parece a su
      // nombre en pantalla, así que conviene no "corregirlo".
      CARRIED.put(PlayerClass.MAGE, List.of("irons_spellbooks:iron_spell_book"));

      CARRIED.put(PlayerClass.ENGINEER, List.of("create:wrench", "create:goggles", "create:brown_toolbox"));

      // Cota de malla entera: es la armadura que no se puede fabricar, así que es un buen regalo de
      // salida sin adelantarle el hierro.
      WORN.put(
         PlayerClass.WARRIOR,
         Map.of(
            EquipmentSlot.HEAD, "minecraft:chainmail_helmet",
            EquipmentSlot.CHEST, "minecraft:chainmail_chestplate",
            EquipmentSlot.LEGS, "minecraft:chainmail_leggings",
            EquipmentSlot.FEET, "minecraft:chainmail_boots"
         )
      );
      // Y encima, el aspecto de caballero. Va al hueco cosmético, así que se ve por delante de la
      // cota sin quitarle un punto de defensa: es todo el sentido de que estas piezas no protejan.
      COSMETIC.put(
         PlayerClass.WARRIOR,
         Map.of(
            EquipmentSlot.HEAD, "magistuarmory:norman_helmet",
            EquipmentSlot.CHEST, "magistuarmory:lamellar_chestplate",
            EquipmentSlot.LEGS, "magistuarmory:pantyhose",
            EquipmentSlot.FEET, "magistuarmory:gambeson_boots"
         )
      );
      CARRIED.put(PlayerClass.WARRIOR, List.of("magistuarmory:iron_roundshield"));
      ONE_OF.put(
         PlayerClass.WARRIOR,
         List.of(
            "minecraft:iron_sword",
            "epicfight:iron_longsword",
            "epicfight:iron_greatsword",
            "epicfight:iron_tachi",
            "epicfight:iron_spear",
            "epicfight:iron_dagger"
         )
      );
   }

   private ClassKits() {
   }

   /**
    * @param chosen id del arma elegida en el menú, o null para dar la primera disponible. Se valida
    *               contra la lista ofrecida: viene de un clic, y un clic viene del cliente.
    */
   public static void give(ServerPlayer player, PlayerClass playerClass, String chosen) {
      give(player, playerClass, chosen, List.of());
   }

   /** @param spells hechizos elegidos para el tomo del mago, ya comprobados; vacía para sortearlos */
   public static void give(ServerPlayer player, PlayerClass playerClass, String chosen, List<String> spells) {
      WORN.getOrDefault(playerClass, Map.of())
         .forEach((slot, id) -> resolve(id).ifPresent(item -> wear(player, slot, item)));

      COSMETIC.getOrDefault(playerClass, Map.of())
         .forEach((slot, id) -> resolve(id).ifPresent(item -> wearCosmetic(player, slot, item)));

      // El arma que haya elegido. Se comprueba que sea de verdad una de las ofrecidas: esto llega de
      // un clic en un menú, y un menú es cliente.
      List<String> offered = ONE_OF.getOrDefault(playerClass, List.of());
      if (!offered.isEmpty()) {
         String wanted = chosen != null && offered.contains(chosen) ? chosen : null;
         if (wanted == null) {
            // Sin elección válida —por ejemplo desde `/clase equipo`— se da la primera que exista.
            wanted = choices(playerClass).isEmpty() ? null : offered.stream().filter(id -> resolveQuiet(id).isPresent()).findFirst().orElse(null);
         }

         if (wanted != null) {
            resolveQuiet(wanted).ifPresent(item -> player.getInventory().placeItemBackInInventory(new ItemStack(item)));
         }
      }

      for (String id : CARRIED.getOrDefault(playerClass, List.of())) {
         resolve(id).ifPresent(item -> {
            ItemStack stack = new ItemStack(item);
            decorate(stack, playerClass, player, spells);
            player.getInventory().placeItemBackInInventory(stack);
         });
      }
   }

   /**
    * Los retoques que no caben en «un objeto de este id». Hoy solo hay uno: el tomo del mago no sale
    * en blanco, sino con los hechizos de nivel 1 que eligió, completados al azar si faltan.
    *
    * <p>La llamada va detrás de la comprobación de {@code ironsSpellbooksLoaded} y dentro de un
    * try/catch a propósito: {@link SpellbookCompat} se compila contra las clases de ese mod y cargarla
    * sin él instalado revienta. Es el mismo trato que el compat de Serene Seasons.
    */
   private static void decorate(ItemStack stack, PlayerClass playerClass, ServerPlayer player, List<String> spells) {
      if (playerClass != PlayerClass.MAGE || !WarMod.ironsSpellbooksLoaded) {
         return;
      }

      int wanted = WarMod.config == null ? 0 : WarMod.config.mageStartingSpells;
      if (wanted <= 0) {
         return;
      }

      try {
         if (!SpellbookCompat.isSpellbook(stack)) {
            return;
         }

         int added = SpellbookCompat.inscribeStarters(stack, spells, wanted, player.getRandom());
         if (added < wanted) {
            WarMod.LOGGER.warn(
               "Clases: se pidieron {} hechizos iniciales para el mago y solo entraron {} (el sorteo tiene {} candidatos)",
               wanted,
               added,
               SpellbookCompat.starterPoolSize()
            );
         }
      } catch (Throwable t) {
         // Que falle la inscripción no puede costarle el libro al jugador: se lo lleva vacío.
         WarMod.LOGGER.error("Clases: no se pudieron inscribir los hechizos iniciales en el tomo del mago", t);
      }
   }

   /**
    * Viste la pieza en el hueco cosmético. Si ese mod no está, o el hueco ya tenía algo, se la queda
    * el jugador en el inventario en vez de desaparecer.
    */
   private static void wearCosmetic(ServerPlayer player, EquipmentSlot slot, Item item) {
      if (!com.warmod.compat.CosmeticArmorCompat.wear(player, slot, new ItemStack(item))) {
         player.getInventory().placeItemBackInInventory(new ItemStack(item));
      }
   }

   /**
    * Viste la pieza, pero solo si el hueco está libre: si el jugador ya llevaba algo ahí —porque un
    * admin le cambió la clase a mitad de partida— sustituirlo sería tirarle la armadura al suelo.
    */
   private static void wear(ServerPlayer player, EquipmentSlot slot, Item item) {
      if (player.getItemBySlot(slot).isEmpty()) {
         player.setItemSlot(slot, new ItemStack(item));
      } else {
         player.getInventory().placeItemBackInInventory(new ItemStack(item));
      }
   }

   /**
    * Las armas entre las que puede elegir esa clase, ya resueltas y solo las que existen en este
    * servidor. Vacía si no elige nada.
    */
   public static List<Item> choices(PlayerClass playerClass) {
      List<Item> out = new java.util.ArrayList<>();
      for (String id : ONE_OF.getOrDefault(playerClass, List.of())) {
         resolveQuiet(id).ifPresent(out::add);
      }

      return out;
   }

   /** Los ids en el mismo orden que {@link #choices}, para saber qué se ha clicado. */
   public static List<String> choiceIds(PlayerClass playerClass) {
      List<String> out = new java.util.ArrayList<>();
      for (String id : ONE_OF.getOrDefault(playerClass, List.of())) {
         if (resolveQuiet(id).isPresent()) {
            out.add(id);
         }
      }

      return out;
   }

   /** Como {@link #resolve} pero sin quejarse: aquí faltar es normal, para eso hay varios candidatos. */
   private static java.util.Optional<Item> resolveQuiet(String id) {
      Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
      return item == Items.AIR ? java.util.Optional.empty() : java.util.Optional.of(item);
   }

   private static java.util.Optional<Item> resolve(String id) {
      Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
      if (item == Items.AIR) {
         WarMod.LOGGER.warn("Clases: el objeto {} del equipo inicial no existe; falta el mod que lo trae", id);
         return java.util.Optional.empty();
      }

      return java.util.Optional.of(item);
   }
}
