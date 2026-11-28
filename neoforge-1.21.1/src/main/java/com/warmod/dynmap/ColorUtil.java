package com.warmod.dynmap;

import java.util.OptionalInt;

public final class ColorUtil {
   private ColorUtil() {
   }

   public static OptionalInt parse(String input) {
      if (input == null) {
         return OptionalInt.empty();
      } else {
         String hex = input.startsWith("#") ? input.substring(1) : input;
         return !hex.matches("[0-9a-fA-F]{6}") ? OptionalInt.empty() : OptionalInt.of(Integer.parseInt(hex, 16));
      }
   }

   public static String toHex(int rgb) {
      return String.format("#%06X", rgb & 16777215);
   }
}
