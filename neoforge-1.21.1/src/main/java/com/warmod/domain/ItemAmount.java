package com.warmod.domain;

/**
 * Una cantidad de un objeto concreto, sin límite de pila.
 *
 * <p>{@link #item} es la pila de una unidad codificada en texto, con todos sus componentes: dos
 * espadas con distinto encantamiento son objetos distintos. Así los precios y los depósitos se pueden
 * sumar y comparar sin Minecraft, y 500 diamantes son una sola entrada y no ocho pilas.
 */
public class ItemAmount {
   public String item;
   public int count;

   public ItemAmount() {
   }

   public ItemAmount(String item, int count) {
      this.item = item;
      this.count = count;
   }

   public ItemAmount copy() {
      return new ItemAmount(this.item, this.count);
   }

   @Override
   public String toString() {
      return this.count + "×" + this.item;
   }
}
