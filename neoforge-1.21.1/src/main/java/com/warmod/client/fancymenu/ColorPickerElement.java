package com.warmod.client.fancymenu;

import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import de.keksuccino.fancymenu.customization.variables.VariableHandler;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/**
 * Una rueda de color para FancyMenu: un cuadrado de saturación y brillo, una barra de tono a su
 * derecha y una franja abajo con el color elegido. Se arrastra con el ratón. El color, en hexadecimal
 * y sin almohadilla ({@code FF8800}), va a la variable {@code variable} (por defecto
 * {@code color_elegido}); y si esa variable cambia por otro lado —un cuadro de texto, un botón con un
 * color fijo—, la rueda se pone en ese color.
 */
public class ColorPickerElement extends AbstractElement {
   private static final int FRAME = 0xFF3A2A1A;

   public String variable = "color_elegido";
   private float hue;
   private float saturation = 1.0F;
   private float brightness = 1.0F;
   private String lastHex = "";
   private final Picker picker = new Picker();

   public ColorPickerElement(ElementBuilder<?, ?> builder) {
      super(builder);
   }

   @Override
   public List<GuiEventListener> getWidgetsToRegister() {
      return List.of(this.picker);
   }

   /**
    * ¿Recibe el ratón? FancyMenu no llama a {@link #render} cuando el elemento no se ve, así que esto se
    * mira en cada evento: si no, al cambiar de apartado la rueda seguiría cogiendo los clics de su zona.
    */
   private boolean live() {
      return !isEditor() && this.shouldRender();
   }

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
      this.follow();
      int x = this.getAbsoluteX();
      int y = this.getAbsoluteY();
      int w = this.getAbsoluteWidth();
      int h = this.getAbsoluteHeight();
      this.picker.setRectangle(w, h, x, y);
      Layout l = new Layout(x, y, w, h);

      // Cuadrado: cada columna, del blanco (izquierda) al tono puro (derecha), y hacia abajo al negro.
      graphics.fill(l.svX - 1, l.svY - 1, l.svX + l.svW + 1, l.svY + l.svH + 1, FRAME);
      for (int i = 0; i < l.svW; i++) {
         float s = l.svW <= 1 ? 1.0F : i / (float)(l.svW - 1);
         graphics.fillGradient(l.svX + i, l.svY, l.svX + i + 1, l.svY + l.svH, 0xFF000000 | hsv(this.hue, s, 1.0F), 0xFF000000);
      }

      // Barra de tono, de arriba abajo.
      graphics.fill(l.hueX - 1, l.svY - 1, l.hueX + l.hueW + 1, l.svY + l.svH + 1, FRAME);
      for (int j = 0; j < l.svH; j++) {
         float hh = l.svH <= 1 ? 0.0F : j / (float)(l.svH - 1);
         graphics.fill(l.hueX, l.svY + j, l.hueX + l.hueW, l.svY + j + 1, 0xFF000000 | hsv(hh, 1.0F, 1.0F));
      }

      // Las marcas: un cuadradito en el cuadrado y una raya en la barra.
      int mx = l.svX + Math.round(this.saturation * (l.svW - 1));
      int my = l.svY + Math.round((1.0F - this.brightness) * (l.svH - 1));
      graphics.fill(mx - 2, my - 2, mx + 3, my + 3, 0xFF000000);
      graphics.fill(mx - 1, my - 1, mx + 2, my + 2, 0xFFFFFFFF);
      int hy = l.svY + Math.round(this.hue * (l.svH - 1));
      graphics.fill(l.hueX - 2, hy - 1, l.hueX + l.hueW + 2, hy + 2, 0xFF000000);
      graphics.fill(l.hueX - 1, hy, l.hueX + l.hueW + 1, hy + 1, 0xFFFFFFFF);

      // Franja con el color elegido.
      graphics.fill(l.x - 1, l.previewY - 1, l.x + l.w + 1, l.previewY + l.previewH + 1, FRAME);
      graphics.fill(l.x, l.previewY, l.x + l.w, l.previewY + l.previewH, 0xFF000000 | hsv(this.hue, this.saturation, this.brightness));
   }

   /** Si la variable ha cambiado por otro lado y es un color, la rueda se pone en él. */
   private void follow() {
      String value = VariableHandler.getVariableValue(this.variable);
      if (value == null) {
         return;
      }

      String hex = value.trim().replace("#", "").toUpperCase(java.util.Locale.ROOT);
      if (hex.equals(this.lastHex) || !hex.matches("[0-9A-F]{6}")) {
         return;
      }

      this.lastHex = hex;
      int rgb = Integer.parseInt(hex, 16);
      float[] hsb = java.awt.Color.RGBtoHSB(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, null);
      // Un gris no tiene tono: se deja el que hubiera, para que la barra no salte.
      if (hsb[1] > 0.0F) {
         this.hue = hsb[0];
      }

      this.saturation = hsb[1];
      this.brightness = hsb[2];
   }

   private void write() {
      String hex = String.format("%06X", hsv(this.hue, this.saturation, this.brightness) & 0xFFFFFF);
      this.lastHex = hex;
      VariableHandler.setVariable(this.variable, hex);
   }

   private static int hsv(float h, float s, float v) {
      return java.awt.Color.HSBtoRGB(h, s, v) & 0xFFFFFF;
   }

   /** Dónde va cada parte dentro de la caja. */
   private static final class Layout {
      final int x, w, svX, svY, svW, svH, hueX, hueW, previewY, previewH;

      Layout(int x, int y, int w, int h) {
         this.x = x;
         this.w = w;
         this.hueW = Math.max(6, w / 8);
         this.previewH = Math.max(6, h / 8);
         int gap = 4;
         this.svX = x;
         this.svY = y;
         this.svW = Math.max(2, w - this.hueW - gap);
         this.svH = Math.max(2, h - this.previewH - gap);
         this.hueX = x + w - this.hueW;
         this.previewY = y + h - this.previewH;
      }
   }

   /** Lo que recibe el ratón: el clic dice si se arrastra en el cuadrado o en la barra. */
   private final class Picker extends AbstractWidget {
      private boolean onHue;

      Picker() {
         super(0, 0, 0, 0, Component.empty());
      }

      @Override
      public boolean mouseClicked(double mouseX, double mouseY, int button) {
         return ColorPickerElement.this.live() && super.mouseClicked(mouseX, mouseY, button);
      }

      @Override
      public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
         return ColorPickerElement.this.live() && super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
      }

      @Override
      public boolean mouseReleased(double mouseX, double mouseY, int button) {
         return ColorPickerElement.this.live() && super.mouseReleased(mouseX, mouseY, button);
      }

      @Override
      public boolean isMouseOver(double mouseX, double mouseY) {
         return ColorPickerElement.this.live() && super.isMouseOver(mouseX, mouseY);
      }

      @Override
      public void onClick(double mouseX, double mouseY) {
         Layout l = new Layout(this.getX(), this.getY(), this.getWidth(), this.getHeight());
         this.onHue = mouseX >= l.hueX - 2;
         this.pick(mouseX, mouseY, l);
      }

      @Override
      protected void onDrag(double mouseX, double mouseY, double dragX, double dragY) {
         this.pick(mouseX, mouseY, new Layout(this.getX(), this.getY(), this.getWidth(), this.getHeight()));
      }

      private void pick(double mouseX, double mouseY, Layout l) {
         float vy = (float)net.minecraft.util.Mth.clamp((mouseY - l.svY) / Math.max(1, l.svH - 1), 0.0, 1.0);
         if (this.onHue) {
            ColorPickerElement.this.hue = vy;
         } else {
            ColorPickerElement.this.saturation = (float)net.minecraft.util.Mth.clamp((mouseX - l.svX) / Math.max(1, l.svW - 1), 0.0, 1.0);
            ColorPickerElement.this.brightness = 1.0F - vy;
         }

         ColorPickerElement.this.write();
      }

      /** Al soltar, si la variable es de las que se mandan al servidor ({@code pantalla_texto_…}), se manda. */
      @Override
      public void onRelease(double mouseX, double mouseY) {
         com.warmod.client.MenuMirrorClient.commitVariable(ColorPickerElement.this.variable);
      }

      @Override
      public void playDownSound(SoundManager sounds) {
         // Sin clic: se arrastra a menudo.
      }

      @Override
      protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
         // Lo pinta el elemento.
      }

      @Override
      protected void updateWidgetNarration(NarrationElementOutput output) {
      }
   }
}
