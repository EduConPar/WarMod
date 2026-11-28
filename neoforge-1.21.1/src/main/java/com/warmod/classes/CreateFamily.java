package com.warmod.classes;

import com.warmod.WarMod;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModInfo;

/**
 * Qué namespaces cuentan como «cosas de Create» para la restricción del ingeniero.
 *
 * <p><b>No hay una lista escrita a mano.</b> Create y sus derivados no comparten ninguna etiqueta que
 * los agrupe, y son miles de objetos; enumerarlos sería trabajo perdido que además caduca en cuanto
 * se añade un addon. Lo que sí es cierto de todos ellos es que declaran a {@code create} como
 * dependencia obligatoria, así que la familia se deduce del grafo de dependencias que FML ya tiene
 * cargado: {@code create} más todo lo que dependa de él, directa o indirectamente.
 *
 * <p>Con el modpack de este servidor (2026-09-27) eso da 17: {@code create} y {@code aeronautics},
 * {@code aeroworks}, {@code create_abyss}, {@code create_dragons_plus}, {@code create_enchantment_industry},
 * {@code create_high_seas}, {@code create_radar}, {@code create_submarine}, {@code createbigcannons},
 * {@code createbionics}, {@code createfood}, {@code createrailwaysnavigator}, {@code offroad},
 * {@code pipeorgans}, {@code railways} y {@code simulated}; y recogerá solo cualquier addon que se añada
 * más adelante. Se deja fuera {@code sable}, que pese al
 * nombre es una librería de render de la que Create no depende ni depende de Create.
 *
 * <p>Las dependencias {@code required} bastan. Una {@code optional} es casi siempre «si está, me integro
 * con él» —lo que hacen Supplementaries o Exposure—, y eso no convierte a nadie en un addon. Pero hay
 * addons de verdad que declaran a Create como opcional, como <i>Create: Food</i>; a esos se les reconoce
 * además por el nombre, que es la convención de toda la familia: el id empieza por {@code create} o el
 * nombre visible por «Create». Si alguno entra y no debe, se saca con {@code engineerCraftExclude}.
 */
public final class CreateFamily {
   /** El mod raíz. Todo lo que dependa de él, a cualquier profundidad, entra en la familia. */
   private static final String ROOT = "create";

   private static Set<String> namespaces = Set.of();

   private CreateFamily() {
   }

   /**
    * Se calcula una vez, al arrancar. La lista de mods no cambia en caliente, así que no hay nada que
    * recalcular después.
    *
    * @param override si no está vacía, se usa tal cual y no se mira el grafo de dependencias. Es la
    *                 puerta de atrás para un addon raro que no declare a Create, o para acotar la
    *                 restricción a mano.
    * @param exclude  mods que la detección metería y no deben entrar
    */
   public static void detect(List<String> override, List<String> exclude) {
      if (override != null && !override.isEmpty()) {
         Set<String> forced = new HashSet<>();
         override.forEach(id -> forced.add(id.toLowerCase(Locale.ROOT)));
         namespaces = Set.copyOf(forced);
         WarMod.LOGGER.info("Clases: namespaces de Create fijados a mano en la config: {}", sorted());
         return;
      }

      if (!ModList.get().isLoaded(ROOT)) {
         namespaces = Set.of();
         WarMod.LOGGER.info("Clases: Create no está instalado; el ingeniero no tiene nada exclusivo que fabricar");
         return;
      }

      // modId -> lo que ese mod exige. El grafo se recorre del revés (quién depende de quién), así
      // que primero hay que tenerlo entero: no se puede decidir sobre un mod sin haber visto el resto.
      Map<String, Set<String>> requires = new HashMap<>();
      for (IModInfo mod : ModList.get().getMods()) {
         Set<String> deps = new HashSet<>();
         boolean namedCreate = namedLikeAddon(mod);
         for (IModInfo.ModVersion dependency : mod.getDependencies()) {
            // La opcional solo cuenta en quien se llama como un addon: ver el comentario de la clase.
            if (dependency.getType() == IModInfo.DependencyType.REQUIRED
               || namedCreate && dependency.getType() == IModInfo.DependencyType.OPTIONAL) {
               deps.add(dependency.getModId());
            }
         }

         requires.put(mod.getModId(), deps);
      }

      Set<String> family = new HashSet<>();
      family.add(ROOT);

      // Punto fijo: cada vuelta mete a los que dependen de alguien que ya está dentro, y al meter a
      // uno hay que volver a mirar a los demás por si dependían de él. Termina porque la familia solo
      // crece y está acotada por el número de mods.
      Deque<String> pending = new ArrayDeque<>();
      pending.add(ROOT);
      while (!pending.isEmpty()) {
         String inside = pending.removeFirst();
         requires.forEach((modId, deps) -> {
            if (deps.contains(inside) && family.add(modId)) {
               pending.addLast(modId);
            }
         });
      }

      if (exclude != null) {
         exclude.forEach(id -> {
            if (!id.equalsIgnoreCase(ROOT)) {
               family.remove(id.toLowerCase(Locale.ROOT));
            }
         });
      }

      namespaces = Set.copyOf(family);
      WarMod.LOGGER.info("Clases: Create y {} derivados detectados: {}", family.size() - 1, sorted());
   }

   /** ¿Se llama como un addon de Create? {@code createfood}, «Create: Food», «Create Big Cannons»… */
   private static boolean namedLikeAddon(IModInfo mod) {
      String id = mod.getModId().toLowerCase(Locale.ROOT);
      String name = mod.getDisplayName() == null ? "" : mod.getDisplayName().toLowerCase(Locale.ROOT);
      return !id.equals(ROOT) && (id.startsWith(ROOT) || name.startsWith(ROOT));
   }

   /** ¿Ese namespace es de Create o de un addon suyo? */
   public static boolean contains(String namespace) {
      return namespaces.contains(namespace);
   }

   public static boolean isEmpty() {
      return namespaces.isEmpty();
   }

   /** Los namespaces en orden, para el log y para {@code /clase info}. */
   public static String sorted() {
      List<String> list = new ArrayList<>(namespaces);
      list.sort(String::compareTo);
      return String.join(", ", list);
   }
}
