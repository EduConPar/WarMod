package com.warmod.client.book;

import com.mojang.blaze3d.platform.NativeImage;
import com.warmod.WarMod;
import com.warmod.client.MenuPalette;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/**
 * El pincel del libro de la compañía. Todo se pinta en «unidades» con el origen en el centro de la
 * pantalla: una unidad es un píxel de interfaz (menos si la ventana es pequeña y hay que encoger el
 * libro) y un téxel del arte ocupa 1,5 unidades, como en las maquetas.
 *
 * <p>Es de modo inmediato: cada fotograma la página dice qué pinta y qué zonas se pueden pulsar
 * ({@link #hit}); un clic busca la última zona que lo contiene.
 */
public final class Ui {
   /** Unidades por téxel del arte. */
   public static final float T = 1.5F;
   public static final int INK = 0x3A2A1A;
   public static final int INK_SOFT = 0x6B4A2A;
   public static final int INK_FAINT = 0x8A6A48;
   private static final int[] MC_COLORS = {
      0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
      0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
   };
   private static final Map<String, Tex> TEXTURES = new HashMap<>();

   /** Una zona que se puede pulsar, con lo que hace y la nota que sale al pasar el ratón. */
   public record Hit(float x, float y, float w, float h, Runnable action, List<String> tip) {
      boolean contains(float px, float py) {
         return px >= this.x && px < this.x + this.w && py >= this.y && py < this.y + this.h;
      }
   }

   private record Tex(ResourceLocation id, int w, int h) {
   }

   /** Un trozo de texto de un solo color. */
   private record Run(String text, int color) {
   }

   public GuiGraphics g;
   public final Font font = Minecraft.getInstance().font;
   /** El ratón, en unidades. */
   public float mx;
   public float my;
   /** Unidades → píxeles de interfaz. */
   public float scale = 1.0F;
   public float cx;
   public float cy;
   /** Con un aviso encima, lo de debajo ni se ilumina ni se pulsa. */
   public boolean live = true;
   public final List<Hit> hits = new ArrayList<>();
   private List<String> tip;

   /** Empieza un fotograma: coloca el origen en el centro y encoge si la ventana no da para el libro. */
   public void begin(GuiGraphics graphics, int width, int height, int mouseX, int mouseY) {
      this.g = graphics;
      this.scale = Math.min(1.0F, Math.min(height / 262.0F, width / 420.0F));
      this.cx = width / 2.0F;
      this.cy = height / 2.0F;
      this.mx = (mouseX - this.cx) / this.scale;
      this.my = (mouseY - this.cy) / this.scale;
      this.live = true;
      this.hits.clear();
      this.tip = null;
      graphics.pose().pushPose();
      graphics.pose().translate(this.cx, this.cy, 0.0F);
      graphics.pose().scale(this.scale, this.scale, 1.0F);
   }

   /**
    * Sube lo que se pinte a partir de aquí: en 1.21.1 los objetos y las figuras se pintan con fondo, y
    * lo que va encima de ellos (un aviso, una nota) tiene que ir más arriba o quedaría tapado.
    */
   public void lift(float z) {
      this.g.pose().translate(0.0F, 0.0F, z);
   }

   public void end() {
      this.g.pose().popPose();
   }

   // --- texturas --------------------------------------------------------------------------------------

   private static Tex tex(String path) {
      return TEXTURES.computeIfAbsent(path, p -> {
         ResourceLocation id = ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, "textures/gui/libro/" + p + ".png");
         try (InputStream in = Minecraft.getInstance().getResourceManager().open(id); NativeImage image = NativeImage.read(in)) {
            return new Tex(id, image.getWidth(), image.getHeight());
         } catch (java.io.IOException | RuntimeException e) {
            WarMod.LOGGER.error("Falta la textura del libro {}", id, e);
            return new Tex(id, 1, 1);
         }
      });
   }

   public static void forgetTextures() {
      TEXTURES.clear();
   }

   /** Ancho de una textura a su tamaño natural, en unidades. */
   public static float w(String path) {
      return tex(path).w * T;
   }

   public static float h(String path) {
      return tex(path).h * T;
   }

   /** Una textura a su tamaño natural. */
   public void img(String path, float x, float y) {
      this.img(path, x, y, -1);
   }

   public void img(String path, float x, float y, int argb) {
      Tex t = tex(path);
      this.g.pose().pushPose();
      this.g.pose().translate(x, y, 0.0F);
      this.g.pose().scale(T, T, 1.0F);
      com.mojang.blaze3d.systems.RenderSystem.enableBlend();
      this.g.setColor((argb >> 16 & 0xFF) / 255.0F, (argb >> 8 & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F, (argb >>> 24) / 255.0F);
      this.g.blit(t.id, 0, 0, 0.0F, 0.0F, t.w, t.h, t.w, t.h);
      this.g.setColor(1.0F, 1.0F, 1.0F, 1.0F);
      this.g.pose().popPose();
   }

   /** Una textura estirada a esa medida. */
   public void img(String path, float x, float y, float w, float h) {
      Tex t = tex(path);
      this.g.pose().pushPose();
      this.g.pose().translate(x, y, 0.0F);
      this.g.pose().scale(w / t.w, h / t.h, 1.0F);
      this.g.blit(t.id, 0, 0, 0.0F, 0.0F, t.w, t.h, t.w, t.h);
      this.g.pose().popPose();
   }

   /** Un trozo de una textura, de izquierda a derecha, a su tamaño natural (una barra a medio llenar). */
   public void imgPart(String path, float x, float y, float fraction) {
      Tex t = tex(path);
      int w = Math.max(0, Math.min(t.w, Math.round(t.w * fraction)));
      this.g.pose().pushPose();
      this.g.pose().translate(x, y, 0.0F);
      this.g.pose().scale(T, T, 1.0F);
      this.g.blit(t.id, 0, 0, 0.0F, 0.0F, w, t.h, t.w, t.h);
      this.g.pose().popPose();
   }

   /** Nueve trozos: las esquinas no se estiran. Medidas en unidades; el borde, en téxeles. */
   public void nine(String path, float x, float y, float w, float h, int border) {
      Tex t = tex(path);
      int tw = Math.round(w / T);
      int th = Math.round(h / T);
      int b = border;
      int[][] xs = {{0, b, 0, b}, {b, t.w - b, b, tw - b}, {t.w - b, t.w, tw - b, tw}};
      int[][] ys = {{0, b, 0, b}, {b, t.h - b, b, th - b}, {t.h - b, t.h, th - b, th}};
      this.g.pose().pushPose();
      this.g.pose().translate(x, y, 0.0F);
      this.g.pose().scale(T, T, 1.0F);
      for (int[] cx : xs) {
         for (int[] cy : ys) {
            int dw = cx[3] - cx[2];
            int dh = cy[3] - cy[2];
            if (dw > 0 && dh > 0) {
               this.g.blit(t.id, cx[2], cy[2], dw, dh, (float)cx[0], (float)cy[0], cx[1] - cx[0], cy[1] - cy[0], t.w, t.h);
            }
         }
      }

      this.g.pose().popPose();
   }

   public void rect(float x, float y, float w, float h, int argb) {
      this.g.pose().pushPose();
      this.g.pose().translate(x, y, 0.0F);
      this.g.pose().scale(w / 16.0F, h / 16.0F, 1.0F);
      this.g.fill(0, 0, 16, 16, argb);
      this.g.pose().popPose();
   }

   /** Sombra blanda debajo de una caja: unas cuantas capas cada vez más anchas y más tenues. */
   public void shadow(float x, float y, float w, float h, int layers, int alpha) {
      for (int i = layers; i >= 1; i--) {
         this.rect(x - i, y - i + 2, w + i * 2, h + i * 2, (alpha / layers) << 24);
      }
   }

   public void item(ItemStack stack, float x, float y, float size) {
      if (stack.isEmpty()) {
         return;
      }

      this.g.pose().pushPose();
      this.g.pose().translate(x, y, 0.0F);
      this.g.pose().scale(size / 16.0F, size / 16.0F, 1.0F);
      this.g.renderItem(stack, 0, 0);
      this.g.pose().popPose();
   }

   // --- texto -----------------------------------------------------------------------------------------

   /** Parte un texto con códigos § (los de Minecraft y los de la paleta de warMod) en trozos de un color. */
   private static List<Run> runs(String text, int base) {
      List<Run> out = new ArrayList<>();
      StringBuilder current = new StringBuilder();
      int color = base;
      for (int i = 0; i < text.length(); i++) {
         char c = text.charAt(i);
         if (c == '§' && i + 1 < text.length()) {
            char code = Character.toLowerCase(text.charAt(++i));
            int next = color;
            if (code == '#' && i + 6 < text.length()) {
               // El color de un estilo, que flat() deja como §#RRGGBB.
               try {
                  next = Integer.parseInt(text.substring(i + 1, i + 7), 16);
               } catch (NumberFormatException e) {
                  next = base;
               }

               i += 6;
               if (next != color) {
                  if (current.length() > 0) {
                     out.add(new Run(current.toString(), color));
                     current.setLength(0);
                  }

                  color = next;
               }

               continue;
            }

            int mc = "0123456789abcdef".indexOf(code);
            int own = MenuPalette.CODES.indexOf(code);
            if (mc >= 0) {
               next = MC_COLORS[mc];
            } else if (own >= 0) {
               int palette = MenuPalette.color(own);
               next = palette < 0 ? base : palette;
            } else if (code == 'r') {
               next = base;
            }

            if (next != color) {
               if (current.length() > 0) {
                  out.add(new Run(current.toString(), color));
                  current.setLength(0);
               }

               color = next;
            }

            continue;
         }

         current.append(c);
      }

      if (current.length() > 0) {
         out.add(new Run(current.toString(), color));
      }

      return out;
   }

   public static String plain(String text) {
      return text.replaceAll("§#[0-9A-Fa-f]{6}", "").replaceAll("§.", "");
   }

   /** Un texto del juego como cadena: el color de cada estilo queda como {@code §#RRGGBB}. */
   public static String flat(net.minecraft.network.chat.Component component) {
      StringBuilder out = new StringBuilder();
      component.visit((style, piece) -> {
         net.minecraft.network.chat.TextColor color = style.getColor();
         out.append(color == null ? "§r" : String.format("§#%06X", color.getValue() & 0xFFFFFF)).append(piece);
         return java.util.Optional.empty();
      }, net.minecraft.network.chat.Style.EMPTY);
      String text = out.toString();
      return text.startsWith("§r") ? text.substring(2) : text;
   }

   /** El primer color que lleva un texto, o -1. */
   public static int firstColor(String text) {
      List<Run> runs = runs(text, -1);
      return runs.isEmpty() ? -1 : runs.get(0).color;
   }

   public float width(String text, float scale) {
      return this.font.width(plain(text)) * scale;
   }

   /** Sobre el pergamino los colores claros del chat no se leen: se oscurecen. */
   public static int ink(int rgb) {
      int r = rgb >> 16 & 0xFF;
      int gr = rgb >> 8 & 0xFF;
      int b = rgb & 0xFF;
      float lum = 0.299F * r + 0.587F * gr + 0.114F * b;
      if (lum <= 120.0F) {
         return rgb;
      }

      float k = 105.0F / lum;
      return (int)(r * k) << 16 | (int)(gr * k) << 8 | (int)(b * k);
   }

   /** Una línea. align: 0 izquierda, 1 centro, 2 derecha (dentro de width). Corta con «…» lo que no quepa. */
   public void text(String text, float x, float y, int color, float scale, int align, float width, boolean shadow, boolean darken) {
      String shown = text;
      if (width > 0 && this.width(shown, scale) > width) {
         // Primero se encoge un poco; si ni así cabe, se corta.
         scale = Math.max(scale * 0.75F, width / Math.max(1, this.font.width(plain(shown))));
         if (this.width(shown, scale) > width + 0.01F) {
            int first = firstColor(shown);
            String cut = this.font.plainSubstrByWidth(plain(shown), Math.max(0, (int)(width / scale) - this.font.width("…"))) + "…";
            shown = first < 0 ? cut : String.format("§#%06X", first) + cut;
         }
      }

      float tw = this.width(shown, scale);
      float left = align == 1 ? x + (width - tw) / 2.0F : align == 2 ? x + width - tw : x;
      this.g.pose().pushPose();
      this.g.pose().translate(left, y, 0.0F);
      this.g.pose().scale(scale, scale, 1.0F);
      int at = 0;
      for (Run run : runs(shown, color)) {
         int rgb = darken ? ink(run.color) : run.color;
         if (shadow) {
            this.g.drawString(this.font, run.text, at + 1, 1, 0x66000000, false);
         }

         this.g.drawString(this.font, run.text, at, 0, 0xFF000000 | rgb, false);
         at += this.font.width(run.text);
      }

      this.g.pose().popPose();
   }

   public void text(String text, float x, float y, int color) {
      this.text(text, x, y, color, 1.0F, 0, 0, false, true);
   }

   public void center(String text, float x, float y, float width, int color, float scale) {
      this.text(text, x, y, color, scale, 1, width, false, true);
   }

   /** Parte en líneas a ese ancho, respetando los saltos y arrastrando el color de una línea a otra. */
   public List<String> wrap(String text, float width, float scale) {
      List<String> out = new ArrayList<>();
      int room = Math.max(8, (int)(width / scale));
      for (String paragraph : text.split("\n", -1)) {
         StringBuilder line = new StringBuilder();
         String carried = "";
         for (String word : paragraph.split(" ")) {
            String candidate = line.length() == 0 ? word : line + " " + word;
            if (this.font.width(plain(candidate)) > room && line.length() > 0) {
               out.add(carried + line);
               carried = lastCode(carried + line);
               line = new StringBuilder(word);
            } else {
               line = new StringBuilder(candidate);
            }
         }

         out.add(carried + line);
      }

      return out;
   }

   private static String lastCode(String text) {
      int at = text.lastIndexOf('§');
      if (at < 0 || at + 1 >= text.length()) {
         return "";
      }

      return text.charAt(at + 1) == '#' && at + 8 <= text.length() ? text.substring(at, at + 8) : text.substring(at, at + 2);
   }

   /** Texto en varias líneas. @return lo que ocupa de alto */
   public float paragraph(String text, float x, float y, float width, int color, float scale, boolean centered, int maxLines) {
      List<String> lines = this.wrap(text, width, scale);
      int shown = Math.min(lines.size(), maxLines);
      for (int i = 0; i < shown; i++) {
         this.text(lines.get(i), x, y + i * 10.0F * scale, color, scale, centered ? 1 : 0, width, false, true);
      }

      return shown * 10.0F * scale;
   }

   // --- ratón -----------------------------------------------------------------------------------------

   public boolean over(float x, float y, float w, float h) {
      return this.live && this.mx >= x && this.mx < x + w && this.my >= y && this.my < y + h;
   }

   /** Declara una zona que se pulsa. @return si el ratón está encima */
   public boolean hit(float x, float y, float w, float h, Runnable action, List<String> tip) {
      if (!this.live) {
         return false;
      }

      this.hits.add(new Hit(x, y, w, h, action, tip));
      boolean over = this.over(x, y, w, h);
      if (over && tip != null && !tip.isEmpty()) {
         this.tip = tip;
      }

      return over;
   }

   /** La zona que hay bajo el ratón: la última declarada, que es la que se pintó encima. */
   public Hit hitAt(float px, float py) {
      for (int i = this.hits.size() - 1; i >= 0; i--) {
         if (this.hits.get(i).contains(px, py)) {
            return this.hits.get(i);
         }
      }

      return null;
   }

   /**
    * Un botón a su tamaño natural con el texto centrado. Sin acción sale apagado (la textura
    * {@code _off} si existe).
    */
   public boolean button(String tex, float x, float y, String label, float labelScale, Runnable action, List<String> tip) {
      float w = w(tex);
      float h = h(tex);
      boolean over = action != null && this.over(x, y, w, h);
      String path = action == null ? tex + "_off" : over ? tex + "_hover" : tex;
      this.img(exists(path) ? path : tex, x, y);
      float scale = Math.min(labelScale, (w - 8.0F) / Math.max(1, this.font.width(plain(label))));
      this.text(label, x, y + (h - 8.0F * scale) / 2.0F, action == null ? 0xB8B4AC : 0xFFFFFF, scale, 1, w, action != null, false);
      if (action != null) {
         this.hit(x, y, w, h, action, tip);
      } else if (tip != null && this.over(x, y, w, h)) {
         this.tip = tip;
      }

      return over;
   }

   private static final Map<String, Boolean> EXISTS = new HashMap<>();

   public static boolean exists(String path) {
      return EXISTS.computeIfAbsent(path, p -> Minecraft.getInstance().getResourceManager()
         .getResource(ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, "textures/gui/libro/" + p + ".png")).isPresent());
   }

   public void setTip(List<String> lines) {
      this.tip = lines;
   }

   /** La nota de pergamino junto al ratón, lo último que se pinta. */
   public void drawTip(float limitRight, float limitBottom) {
      if (this.tip == null || this.tip.isEmpty()) {
         return;
      }

      this.lift(400.0F);

      List<String> lines = new ArrayList<>();
      for (String line : this.tip) {
         if (!plain(line).isBlank() || !lines.isEmpty()) {
            lines.addAll(this.wrap(line, 170.0F, 1.0F));
         }
      }

      while (!lines.isEmpty() && plain(lines.get(lines.size() - 1)).isBlank()) {
         lines.remove(lines.size() - 1);
      }

      if (lines.isEmpty()) {
         return;
      }

      float w = 12.0F;
      for (String line : lines) {
         w = Math.max(w, this.width(line, 1.0F) + 12.0F);
      }

      float h = lines.size() * 10.0F + 8.0F;
      float x = Math.min(this.mx + 10.0F, limitRight - w);
      float y = Math.min(this.my + 10.0F, limitBottom - h);
      this.shadow(x, y, w, h, 3, 90);
      this.nine("general/libro_nota", x, y, w, h, 3);
      for (int i = 0; i < lines.size(); i++) {
         this.text(lines.get(i), x + 6.0F, y + 5.0F + i * 10.0F, i == 0 ? INK : INK_SOFT, 1.0F, 0, 0, false, true);
      }
   }

   public static void clickSound() {
      Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
   }

   public static void send(String command) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player != null) {
         minecraft.player.connection.sendCommand(command);
      }
   }
}
