package com.warmod.client.book;

import static com.warmod.client.book.Book.click;
import static com.warmod.client.book.Book.stack;
import static com.warmod.client.book.Book.tr;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * Redactar una oferta de contrato como una página más del libro. Es el cofre de verdad, como el almacén:
 * las casillas del precio y las del inventario son las suyas, recolocadas, así que el precio se marca
 * soltando objetos encima. Lo demás (tipo, pago, guerra o periodo y nota) va con {@code /pantalla texto}.
 */
public final class BookOfferScreen extends AbstractContainerScreen<AbstractContainerMenu> {
   private static final int HALF_WIDTH = 204;
   private static final int HALF_HEIGHT = 128;
   private static final int PITCH = 16;
   private static final int RIGHT_X = 10;
   private static final int PRICE_Y = -80;
   private static final int INVENTORY_Y = -30;
   private static final int HOTBAR_Y = 22;
   private static final int PRICE_FIRST = 18;
   private static final int PRICE_LAST = 35;
   private static final int BACK = 45;
   private static final int SUMMARY = 49;
   private static final int SEND = 53;
   private static final int WINE = 0x8F2347;
   private static final String STATE = "warmod_oferta";
   private static final String[] TYPES = {"BATTLE", "PERMANENT", "ERRAND"};
   private static final String[] PAYMENTS = {"UPFRONT", "HELD"};
   private static final String[] PERIODS = {"1", "3", "7", "14", "30"};
   private final Ui ui = new Ui();
   private final Field note = new Field(200);
   private boolean typing;
   /** La acción de la barra de la nota: el único clic que no deja de escribir. */
   private final Runnable focusNote = () -> this.typing = true;

   public BookOfferScreen(AbstractContainerMenu menu, Inventory inventory, Component title) {
      super(menu, inventory, title);
      this.imageWidth = HALF_WIDTH * 2;
      this.imageHeight = HALF_HEIGHT * 2;
      this.note.known = null;
      for (int i = 0; i < menu.slots.size(); i++) {
         Slot slot = menu.slots.get(i);
         int x = -10000;
         int y = -10000;
         if (i >= PRICE_FIRST && i <= PRICE_LAST) {
            x = RIGHT_X + (i - PRICE_FIRST) % 9 * PITCH;
            y = PRICE_Y + (i - PRICE_FIRST) / 9 * PITCH;
         } else if (i >= 54 && i < 81) {
            x = RIGHT_X + (i - 54) % 9 * PITCH;
            y = INVENTORY_Y + (i - 54) / 9 * PITCH;
         } else if (i >= 81) {
            x = RIGHT_X + (i - 81) % 9 * PITCH;
            y = HOTBAR_Y;
         }

         slot.x = x + HALF_WIDTH;
         slot.y = y + HALF_HEIGHT;
      }
   }

   @Override
   protected void renderBg(GuiGraphics graphics, float partial, int mouseX, int mouseY) {
      Ui ui = this.ui;
      ui.begin(graphics, this.width, this.height, mouseX, mouseY);
      graphics.pose().translate(this.leftPos + HALF_WIDTH - ui.cx, this.topPos + HALF_HEIGHT - ui.cy, 0.0F);
      if (Book.nation) {
         Book.frameNation(ui, "contratos", true);
         NationPages.colonyBar(ui);
      } else {
         Book.frame(ui, "contratos", false, true);
      }

      String raw = Book.data(stack(SUMMARY), STATE);
      String[] state = raw == null ? new String[0] : raw.split("\\|");
      if (state.length >= 6) {
         this.terms(state);
         this.price(state[0].equals("PERMANENT"));
      }

      ui.end();
   }

   /** La hoja de la izquierda: qué se ofrece y cómo se paga. */
   private void terms(String[] state) {
      Ui ui = this.ui;
      String type = state[0];
      boolean permanent = type.equals("PERMANENT");
      Book.heading(ui, tr(state[4].equals("1") ? "offer.counter" : "offer.new"), -147, -101, 135, WINE);
      ui.center(Ui.plain(Book.name(SUMMARY)).trim(), -147, -83, 135, Ui.INK_SOFT, 0.7F);
      this.label(tr("offer.type"), -70);
      this.chips(-62, TYPES, "offer.type.", "tipo ", type);
      ui.paragraph(tr("offer.type." + type.toLowerCase(java.util.Locale.ROOT) + ".desc"), -147, -41, 135, Ui.INK_SOFT, 0.7F, false, 3);
      if (permanent) {
         this.label(tr("offer.period"), -17);
         this.chips(-9, PERIODS, null, "periodo ", state[2]);
         ui.text(tr("offer.period.desc"), -147, 12, Ui.INK_SOFT, 0.7F, 0, 135, false, true);
      } else {
         this.label(tr("offer.payment"), -17);
         this.chips(-9, PAYMENTS, "offer.payment.", "pago ", state[1]);
         ui.paragraph(tr("offer.payment." + state[1].toLowerCase(java.util.Locale.ROOT) + ".desc"), -147, 12, 135, Ui.INK_SOFT, 0.7F, false, 2);
      }

      if (type.equals("BATTLE")) {
         this.label(tr("offer.war"), 29);
         int wars = 0;
         try {
            wars = Integer.parseInt(state[3]);
         } catch (NumberFormatException ignored) {
            // Sin cuenta, sin flechas.
         }

         if (wars == 0) {
            ui.center(tr("offer.war.none"), -104, 29, 88, 0x8A1E14, 0.75F);
         } else {
            String war = Book.data(stack(SUMMARY), STATE + "_guerra");
            ui.center(war == null ? "" : Ui.plain(war), -104, 29, 88, Ui.INK, 0.75F);
            if (wars > 1) {
               boolean left = ui.hit(-114, 25, 10, 13, () -> Ui.send("pantalla texto guerra -1"), null);
               ui.img(left ? "general/libro_flecha_izq_hover" : "general/libro_flecha_izq", -112, 27, 6, 9.75F);
               boolean right = ui.hit(-16, 25, 10, 13, () -> Ui.send("pantalla texto guerra 1"), null);
               ui.img(right ? "general/libro_flecha_der_hover" : "general/libro_flecha_der", -14, 27, 6, 9.75F);
            }
         }
      }

      // La nota: lo que dé el servidor, salvo mientras se escribe.
      String server = Book.data(stack(SUMMARY), STATE + "_nota");
      if (server != null && !this.typing && !server.equals(this.note.known)) {
         this.note.text = server;
         this.note.known = server;
      }

      ui.img("roles/libro_barra_desc", -152, 41);
      this.note.draw(ui, -146, 41 + (21 - 8) / 2.0F, 132, tr("offer.note.hint"), Ui.INK, 0xA08A66, this.typing, false);
      ui.hit(-152, 41, 144, 21, this.focusNote, null);
      ui.button("general/libro_boton_marron_ancho", -152, 67, tr("back"), 1.0F, click(BACK), null);
      ui.button("correo/libro_boton_verde_ancho", -79, 67, tr("offer.send"), 1.0F, click(SEND),
         state[5].equals("1") && state[1].equals("HELD") && !permanent ? List.of(tr("offer.send.deposit")) : null);
   }

   /** La hoja de la derecha: las muestras del precio, el inventario de donde salen y cómo quedará el contrato. */
   private void price(boolean permanent) {
      Ui ui = this.ui;
      Book.heading(ui, tr(permanent ? "offer.price.period" : "offer.price"), RIGHT_X, -101, 144, WINE);
      ItemStack carried = this.menu.getCarried();
      for (int i = 0; i < this.menu.slots.size(); i++) {
         Slot slot = this.menu.slots.get(i);
         float x = slot.x - HALF_WIDTH;
         float y = slot.y - HALF_HEIGHT;
         if (x < -1000) {
            continue;
         }

         boolean over = ui.over(x, y, PITCH, PITCH);
         ui.img(over ? "almacen/libro_casilla_hover" : "almacen/libro_casilla", x, y, PITCH, PITCH);
         if (over && i <= PRICE_LAST && !carried.isEmpty()) {
            ui.setTip(List.of(tr("offer.price.tip.1", carried.getCount(), carried.getHoverName().getString()), tr("offer.price.tip.2"),
               tr("offer.price.tip.3")));
         }
      }

      ui.center(tr("offer.price.hint"), RIGHT_X, -45, 144, Ui.INK_FAINT, 0.6F);
      Book.separator(ui, RIGHT_X, -38, 144);
      ui.nine("general/libro_nota", RIGHT_X, 43, 144, 44, 3);
      ui.text(tr("offer.summary"), RIGHT_X + 5, 47, Ui.INK_FAINT, 0.7F, 0, 0, false, true);
      ui.paragraph(Ui.plain(String.join(" ", Book.lore(SUMMARY))).trim(), RIGHT_X + 5, 56, 134, Ui.INK, 0.75F, false, 4);
   }

   private void label(String text, float y) {
      this.ui.text(text, -147, y, Ui.INK_FAINT, 0.75F, 0, 0, false, true);
   }

   /**
    * Una fila de opciones: la elegida, en granate; las demás, de pergamino, y se eligen con un clic.
    *
    * @param names   la clave de sus nombres, o null si son días
    * @param command lo que se manda con {@code /pantalla texto}, seguido de la opción
    */
   private void chips(float y, String[] options, String names, String command, String chosen) {
      Ui ui = this.ui;
      float w = (136 - 2 * (options.length - 1)) / (float)options.length;
      for (int n = 0; n < options.length; n++) {
         String option = options[n];
         String text = names == null ? tr("offer.days", option) : tr(names + option.toLowerCase(java.util.Locale.ROOT));
         float x = -148 + n * (w + 2);
         float scale = Math.min(0.75F, (w - 7) / Math.max(1, ui.font.width(text)));
         float ty = y + (18 - 8 * scale) / 2.0F;
         if (option.equals(chosen)) {
            ui.nine("contratos/libro_boton_granate", x, y, w, 18, 4);
            ui.text(text, x, ty, 0xFFFFFF, scale, 1, w, true, false);
         } else {
            boolean over = ui.hit(x, y, w, 18, () -> Ui.send("pantalla texto " + command + option.toLowerCase(java.util.Locale.ROOT)), null);
            ui.nine(over ? "correo/libro_pestana_hover" : "correo/libro_pestana", x, y, w, 18, 4);
            ui.text(text, x, ty, Ui.INK, scale, 1, w, false, false);
         }
      }
   }

   /** Deja de escribir la nota y, si ha cambiado, la manda. */
   private void blur() {
      if (!this.typing) {
         return;
      }

      this.typing = false;
      String value = this.note.text.trim();
      if (!value.equals(this.note.known)) {
         this.note.known = value;
         Ui.send(value.isEmpty() ? "pantalla texto nota" : "pantalla texto nota " + value);
      }
   }

   @Override
   protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
   }

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
      super.render(graphics, mouseX, mouseY, partial);
      this.renderTooltip(graphics, mouseX, mouseY);
      // La nota del ratón va lo último, por encima de los objetos.
      graphics.pose().pushPose();
      graphics.pose().translate(this.leftPos + HALF_WIDTH, this.topPos + HALF_HEIGHT, 400.0F);
      this.ui.drawTip(this.width / 2.0F - 2, this.height / 2.0F - 2);
      graphics.pose().popPose();
   }

   @Override
   public boolean mouseClicked(double mouseX, double mouseY, int button) {
      float mx = (float)(mouseX - this.leftPos - HALF_WIDTH);
      float my = (float)(mouseY - this.topPos - HALF_HEIGHT);
      Ui.Hit hit = button == 0 && this.menu.getCarried().isEmpty() ? this.ui.hitAt(mx, my) : null;
      // Lo escrito sale antes que el clic: si no, «Enviar» llegaría al servidor antes que la nota.
      if (hit == null || hit.action() != this.focusNote) {
         this.blur();
      }

      if (hit != null) {
         if (hit.action() != null) {
            if (hit.action() != this.focusNote) {
               Ui.clickSound();
            }

            hit.action().run();
         }

         return true;
      }

      return super.mouseClicked(mouseX, mouseY, button);
   }

   @Override
   public boolean charTyped(char typed, int modifiers) {
      if (!this.typing) {
         return super.charTyped(typed, modifiers);
      }

      this.note.type(String.valueOf(typed));
      return true;
   }

   @Override
   public boolean keyPressed(int key, int scanCode, int modifiers) {
      if (!this.typing || key == GLFW.GLFW_KEY_ESCAPE) {
         return super.keyPressed(key, scanCode, modifiers);
      }

      // Escribiendo, las teclas son de la nota: la del inventario no cierra el libro.
      boolean control = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
      if (key == GLFW.GLFW_KEY_BACKSPACE) {
         this.note.backspace(control);
      } else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
         this.blur();
      } else if (control && key == GLFW.GLFW_KEY_V) {
         this.note.type(Minecraft.getInstance().keyboardHandler.getClipboard().replace('\n', ' '));
      }

      return true;
   }
}
