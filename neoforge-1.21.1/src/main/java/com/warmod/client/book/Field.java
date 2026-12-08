package com.warmod.client.book;

import net.minecraft.Util;

/** Un cuadro de texto del libro: una línea, con el cursor siempre al final. */
public final class Field {
   public String text = "";
   public final int max;
   /** Lo último que se sabe que tiene el servidor, para no mandar lo que no ha cambiado. */
   public String known = "";
   /** Qué hacer al dejar el cuadro o pulsar Enter. */
   public Runnable commit;
   /** Solo letras y números de un color en hexadecimal. */
   public boolean hex;

   public Field(int max) {
      this.max = max;
   }

   public void type(String typed) {
      for (int i = 0; i < typed.length() && this.text.length() < this.max; i++) {
         char c = typed.charAt(i);
         if (c == '§' || c < ' ' || c == 127) {
            continue;
         }

         if (this.hex) {
            c = Character.toUpperCase(c);
            if ("0123456789ABCDEF".indexOf(c) < 0) {
               continue;
            }
         }

         this.text += c;
      }
   }

   public void backspace(boolean word) {
      if (this.text.isEmpty()) {
         return;
      }

      if (!word) {
         this.text = this.text.substring(0, this.text.length() - 1);
         return;
      }

      int at = this.text.stripTrailing().lastIndexOf(' ');
      this.text = at < 0 ? "" : this.text.substring(0, at + 1);
   }

   /** Pinta lo escrito (o la pista si está vacío) y el cursor si tiene el foco. */
   public void draw(Ui ui, float x, float y, float w, String hint, int color, int hintColor, boolean focused, boolean centered) {
      if (this.text.isEmpty() && !focused) {
         ui.text(hint, x, y, hintColor, 1.0F, centered ? 1 : 0, w, false, false);
         return;
      }

      // Si no cabe: escribiendo se ve el final, que es donde está el cursor; si no, el principio.
      String shown = this.text;
      if (!focused && ui.font.width(shown) > w - 2) {
         shown = ui.font.plainSubstrByWidth(shown, Math.max(0, (int)w - 2 - ui.font.width("…"))) + "…";
      }

      while (ui.font.width(shown) > w - 4 && shown.length() > 1) {
         shown = shown.substring(1);
      }

      float tw = ui.font.width(shown);
      float left = centered ? x + (w - tw) / 2.0F : x;
      ui.text(shown, left, y, color, 1.0F, 0, 0, false, false);
      if (focused && Util.getMillis() / 500L % 2L == 0L) {
         ui.rect(left + tw + 1.0F, y - 1.0F, 1.0F, 10.0F, 0xFF000000 | color);
      }
   }
}
