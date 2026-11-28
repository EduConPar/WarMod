package com.warmod.compat;

import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.IPresetSpellContainer;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/**
 * Lo único de warMod que toca las clases de Iron's Spellbooks de verdad, y por eso vive aislado aquí.
 *
 * <p>El resto del mod habla con ese mod por id de registro —el atributo de maná, las armaduras, las
 * mesas— y funciona igual si no está instalado. Inscribir hechizos en un libro no se puede hacer así:
 * el contenedor de hechizos es un componente cuyo formato es suyo, y escribirlo a mano sería inventar
 * su serialización y que dejara de encajar en la próxima versión sin un solo error de compilación.
 *
 * <p>Así que esta clase sí se compila contra su API (jar {@code compileOnly}, ver build.gradle) y a
 * cambio <b>no se puede tocar si el mod no está</b>: cargarla lanzaría {@link NoClassDefFoundError}.
 * Quien la llame tiene que comprobar antes {@link com.warmod.WarMod#ironsSpellbooksLoaded}. Es el
 * mismo trato que {@link SereneSeasonsCompat}.
 */
public final class SpellbookCompat {
   private SpellbookCompat() {
   }

   /** ¿Ese objeto es un libro de hechizos con huecos propios? */
   public static boolean isSpellbook(ItemStack stack) {
      return stack.getItem() instanceof IPresetSpellContainer;
   }

   /**
    * Inscribe hasta {@code wanted} hechizos distintos de nivel 1, elegidos al azar.
    *
    * @return cuántos se inscribieron de verdad, que puede ser menos de los pedidos si el libro tiene
    *         menos huecos o si el sorteo se queda sin candidatos.
    */
   public static int inscribeRandomStarters(ItemStack book, int wanted, RandomSource random) {
      return inscribeStarters(book, List.of(), wanted, random);
   }

   /**
    * Inscribe primero los hechizos elegidos y completa al azar hasta {@code wanted}.
    *
    * <p>Los elegidos se toman tal cual vienen: quien llama ya ha comprobado que estaban entre los que
    * se le ofrecieron (ver {@link #offer}). Un id que no exista se salta, y su hueco lo rellena el sorteo.
    *
    * @return cuántos se inscribieron de verdad
    */
   public static int inscribeStarters(ItemStack book, List<String> chosen, int wanted, RandomSource random) {
      if (wanted <= 0 || !(book.getItem() instanceof IPresetSpellContainer preset)) {
         return 0;
      }

      // Un libro recién creado no trae componente de contenedor todavía, y getOrCreate devolvería uno
      // genérico de un solo hueco en vez de los seis del Ironbound Tome. Esto lo crea con su tamaño.
      preset.initializeSpellContainer(book);

      List<AbstractSpell> order = new ArrayList<>();
      for (String id : chosen) {
         AbstractSpell spell = SpellRegistry.getSpell(ResourceLocation.parse(id));
         if (spell != null && spell != SpellRegistry.none() && !order.contains(spell)) {
            order.add(spell);
         }
      }

      List<AbstractSpell> pool = starterPool();
      pool.removeAll(order);
      Collections.shuffle(pool, new java.util.Random(random.nextLong()));
      order.addAll(pool);

      ISpellContainerMutable container = ISpellContainer.getOrCreate(book).mutableCopy();
      int added = 0;
      for (AbstractSpell spell : order) {
         if (added >= wanted) {
            break;
         }

         // locked = false: son suyos, y puede cambiarlos en una mesa de inscripción cuando quiera.
         if (container.addSpell(spell, 1, false)) {
            added++;
         }
      }

      if (added > 0) {
         ISpellContainer.set(book, container.toImmutable());
      }

      return added;
   }

   /**
    * Los hechizos entre los que elige el mago: {@code count} sacados de la misma lista que el sorteo.
    *
    * <p>Con la misma semilla sale siempre la misma lista, que es lo que permite comprobar en el servidor
    * una elección hecha en la pantalla del cliente sin tener que guardar qué se le enseñó.
    */
   public static List<String> offer(long seed, int count) {
      List<AbstractSpell> pool = starterPool();
      Collections.shuffle(pool, new java.util.Random(seed));
      List<String> out = new ArrayList<>();
      for (AbstractSpell spell : pool.subList(0, Math.min(count, pool.size()))) {
         out.add(spell.getSpellResource().toString());
      }

      return out;
   }

   /**
    * Los hechizos <b>comunes</b> a nivel 1, que es como el propio mod marca lo que es material de
    * principiante: la rareza de un hechizo sube con su nivel, pero algunos arrancan ya en raro o épico
    * —un agujero negro no es un hechizo de salida aunque se ponga a nivel 1—. Se saltan los que el
    * servidor tenga desactivados en la config de Iron's Spellbooks.
    *
    * <p>En orden estable: el registro no promete ninguno, y sin esto dos servidores con los mismos mods
    * podrían sortear distinto con la misma semilla.
    */
   private static List<AbstractSpell> starterPool() {
      List<AbstractSpell> pool = new ArrayList<>();
      for (AbstractSpell spell : SpellRegistry.getEnabledSpells()) {
         if (spell != SpellRegistry.none() && spell.getMinLevel() <= 1 && spell.getRarity(1) == SpellRarity.COMMON) {
            pool.add(spell);
         }
      }

      pool.sort((a, b) -> a.getSpellResource().compareTo(b.getSpellResource()));
      return pool;
   }

   /** Cuántos hechizos hay en el sorteo. Solo para el log, para saber si el filtro dejó algo fuera. */
   public static int starterPoolSize() {
      return starterPool().size();
   }

   // --- hechizos aprendidos, por personaje -------------------------------------------------------

   /** Los hechizos que este personaje ha aprendido (los que piden aprenderse, como los eldritch). */
   public static net.minecraft.nbt.ListTag exportLearned(net.minecraft.server.level.ServerPlayer player) {
      net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
      io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData data =
         io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player).getSyncedData();
      for (AbstractSpell spell : SpellRegistry.REGISTRY) {
         if (spell.requiresLearning() && data.isSpellLearned(spell)) {
            list.add(net.minecraft.nbt.StringTag.valueOf(spell.getSpellResource().toString()));
         }
      }

      return list;
   }

   /** Olvida todo lo aprendido y le enseña exactamente esa lista (vacía = olvidarlo todo). */
   public static void restoreLearned(net.minecraft.server.level.ServerPlayer player, net.minecraft.nbt.ListTag list) {
      io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData data =
         io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player).getSyncedData();
      data.forgetAllSpells();
      for (int i = 0; i < list.size(); i++) {
         ResourceLocation id = ResourceLocation.tryParse(list.getString(i));
         AbstractSpell spell = id == null ? null : SpellRegistry.getSpell(id);
         if (spell != null && spell != SpellRegistry.none()) {
            data.learnSpell(spell);
         }
      }

      data.doSync();
   }
}
