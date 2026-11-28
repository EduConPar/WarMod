package com.warmod.classes;

import java.util.Optional;

/**
 * La clase del jugador tal y como la conoce su propio cliente.
 *
 * <p>Es solo una copia para pintar el HUD: quien decide de verdad es el servidor. Si un cliente
 * mintiera aquí no se saltaría ninguna restricción, solo vería su barra de maná de otra manera.
 *
 * <p>No lleva nada de cliente en los tipos a propósito, para que el paquete y el mixin puedan
 * referenciarla sin arrastrar clases que en un servidor dedicado no existen.
 */
public final class ClassClientState {
   private static volatile PlayerClass current;

   private ClassClientState() {
   }

   public static void set(PlayerClass playerClass) {
      current = playerClass;
   }

   /** Se olvida al salir del servidor, para no llevarse la clase de una partida a otra. */
   public static void clear() {
      current = null;
   }

   public static Optional<PlayerClass> current() {
      return Optional.ofNullable(current);
   }

   public static boolean is(PlayerClass playerClass) {
      return current == playerClass;
   }
}
