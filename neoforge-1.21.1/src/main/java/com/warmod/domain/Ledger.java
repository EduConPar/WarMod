package com.warmod.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cuentas con listas de {@link ItemAmount}: sumar, ver si alcanza, cuánto falta y apartar.
 *
 * <p>Todo lo que mueve objetos entre depósitos y bandejas pasa por aquí, que es lo que se prueba sin
 * Minecraft: un fallo en estas cuentas es un duplicado o un robo.
 */
public final class Ledger {
   private Ledger() {
   }

   /** Junta las entradas del mismo objeto y quita las vacías. */
   public static List<ItemAmount> merge(Collection<ItemAmount> amounts) {
      Map<String, Integer> totals = new LinkedHashMap<>();
      for (ItemAmount amount : amounts) {
         if (amount != null && amount.item != null && amount.count > 0) {
            totals.merge(amount.item, amount.count, Integer::sum);
         }
      }

      List<ItemAmount> out = new ArrayList<>();
      totals.forEach((item, count) -> out.add(new ItemAmount(item, count)));
      return out;
   }

   public static int count(Collection<ItemAmount> pool, String item) {
      return pool.stream().filter(a -> item.equals(a.item)).mapToInt(a -> a.count).sum();
   }

   public static int total(Collection<ItemAmount> pool) {
      return pool.stream().mapToInt(a -> Math.max(0, a.count)).sum();
   }

   /** Suma {@code added} a {@code pool}, que queda fusionado. */
   public static void add(List<ItemAmount> pool, Collection<ItemAmount> added) {
      List<ItemAmount> all = new ArrayList<>(pool);
      all.addAll(added);
      List<ItemAmount> merged = merge(all);
      pool.clear();
      pool.addAll(merged);
   }

   public static boolean covers(Collection<ItemAmount> pool, Collection<ItemAmount> need) {
      return missing(pool, need).isEmpty();
   }

   /** Lo que le falta a {@code pool} para cubrir {@code need}. */
   public static List<ItemAmount> missing(Collection<ItemAmount> pool, Collection<ItemAmount> need) {
      List<ItemAmount> out = new ArrayList<>();
      for (ItemAmount wanted : merge(need)) {
         int lacking = wanted.count - count(pool, wanted.item);
         if (lacking > 0) {
            out.add(new ItemAmount(wanted.item, lacking));
         }
      }

      return out;
   }

   /** Lo que sobra en {@code pool} por encima de {@code need}. */
   public static List<ItemAmount> surplus(Collection<ItemAmount> pool, Collection<ItemAmount> need) {
      List<ItemAmount> out = new ArrayList<>();
      for (ItemAmount held : merge(pool)) {
         int extra = held.count - count(need, held.item);
         if (extra > 0) {
            out.add(new ItemAmount(held.item, extra));
         }
      }

      return out;
   }

   /**
    * Saca {@code need} de {@code pool}. Si no alcanza no toca nada.
    *
    * @return lo sacado, o null si no alcanzaba
    */
   public static List<ItemAmount> take(List<ItemAmount> pool, Collection<ItemAmount> need) {
      if (!covers(pool, need)) {
         return null;
      }

      List<ItemAmount> wanted = merge(need);
      List<ItemAmount> left = new ArrayList<>();
      for (ItemAmount held : merge(pool)) {
         int remaining = held.count - count(wanted, held.item);
         if (remaining > 0) {
            left.add(new ItemAmount(held.item, remaining));
         }
      }

      pool.clear();
      pool.addAll(left);
      return wanted;
   }

   /** Vacía {@code pool} y devuelve lo que tenía. */
   public static List<ItemAmount> drain(List<ItemAmount> pool) {
      List<ItemAmount> out = merge(pool);
      pool.clear();
      return out;
   }
}
