package com.warmod.client.book;

import static com.warmod.client.book.Book.tr;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;

/**
 * El almacén del nexo como una página más del libro. Es el cofre de verdad: el mismo menú, con las
 * casillas recolocadas sobre las dos páginas, así que coger, soltar y Mayús+clic van como siempre.
 */
public final class BookStorageScreen extends AbstractContainerScreen<AbstractContainerMenu> {
   private static final int CHEST_X = -151;
   private static final int INVENTORY_X = 10;
   private static final int TOP = -74;
   private static final int HOTBAR_Y = -12;
   private static final int PITCH = 16;
   /** La mitad del ancho que cuenta como «dentro»: el libro y sus pestañas. */
   private static final int HALF_WIDTH = 204;
   private static final int HALF_HEIGHT = 128;
   /** Las tres casillas donde se echa el material de la protección. */
   private static final int DEPOSIT_FIRST = 30;
   private static final int DEPOSIT_LAST = 32;
   private static final int DEPOSIT_X = -106;
   private static final int DEPOSIT_Y = 44;
   private static final int SLATE = 0x4A5A70;
   private final Ui ui = new Ui();

   /** ¿Es la protección de la nación en vez del almacén del nexo? */
   private final boolean protection;

   public BookStorageScreen(AbstractContainerMenu menu, Inventory inventory, Component title) {
      this(menu, inventory, title, false);
   }

   public BookStorageScreen(AbstractContainerMenu menu, Inventory inventory, Component title, boolean protection) {
      super(menu, inventory, title);
      this.protection = protection;
      this.imageWidth = HALF_WIDTH * 2;
      this.imageHeight = HALF_HEIGHT * 2;
      for (int i = 0; i < menu.slots.size(); i++) {
         Slot slot = menu.slots.get(i);
         int x;
         int y;
         if (i < 54 && protection) {
            // De la protección solo se tocan las casillas de depósito; lo demás son botones que aquí se pintan aparte.
            boolean deposit = i >= DEPOSIT_FIRST && i <= DEPOSIT_LAST;
            x = deposit ? DEPOSIT_X + (i - DEPOSIT_FIRST) * (PITCH + 4) : -10000;
            y = deposit ? DEPOSIT_Y : -10000;
         } else if (i < 54) {
            x = CHEST_X + i % 9 * PITCH;
            y = TOP + i / 9 * PITCH;
         } else if (i < 81) {
            x = INVENTORY_X + (i - 54) % 9 * PITCH;
            y = TOP + (i - 54) / 9 * PITCH;
         } else {
            x = INVENTORY_X + (i - 81) % 9 * PITCH;
            y = HOTBAR_Y;
         }

         slot.x = x + HALF_WIDTH;
         slot.y = y + HALF_HEIGHT;
      }
   }

   /** ¿Cabe el libro entero a su tamaño? Si no, se queda el cofre de siempre. */
   public static boolean fits(int width, int height) {
      return width >= 420 && height >= 262;
   }

   @Override
   protected void renderBg(GuiGraphics graphics, float partial, int mouseX, int mouseY) {
      Ui ui = this.ui;
      ui.begin(graphics, this.width, this.height, mouseX, mouseY);
      // Las casillas van en píxeles enteros desde la esquina; el arte, con ellas.
      graphics.pose().translate(this.leftPos + HALF_WIDTH - ui.cx, this.topPos + HALF_HEIGHT - ui.cy, 0.0F);
      if (this.protection) {
         this.protection();
         ui.drawTip(this.width / 2.0F / ui.scale - 2, this.height / 2.0F / ui.scale - 2);
         ui.end();
         return;
      }

      Book.frame(ui, "almacen", false);
      Book.heading(ui, tr("storage.title"), CHEST_X, -97, 144, 0xA0500F);
      Book.heading(ui, tr("storage.inventory"), INVENTORY_X, -97, 144, 0xA0500F);
      int used = 0;
      for (int i = 0; i < this.menu.slots.size(); i++) {
         Slot slot = this.menu.slots.get(i);
         float x = slot.x - HALF_WIDTH;
         float y = slot.y - HALF_HEIGHT;
         ui.img(ui.over(x, y, PITCH, PITCH) ? "almacen/libro_casilla_hover" : "almacen/libro_casilla", x, y, PITCH, PITCH);
         if (i < 54 && slot.hasItem()) {
            used++;
         }
      }

      Book.separator(ui, INVENTORY_X, -23, 144);
      Book.nexus(ui, Book.lastBanner, -148, 28, 20, 42);
      float textX = Book.lastBanner == null ? -148 : -122;
      String company = Ui.plain(Book.lastCompany);
      int color = Ui.firstColor(Book.lastCompany);
      if (!company.isEmpty()) {
         ui.text(company, textX, 34, color < 0 ? 0x6F2592 : color, 1.0F, 0, 144 - (textX + 148), false, true);
      }

      ui.text(tr("storage.used", used, 54), textX, 45, Ui.INK_SOFT, 0.7F, 0, -7 - textX, false, true);
      ui.text(tr("storage.hint"), textX, 54, Ui.INK_FAINT, 0.7F, 0, -7 - textX, false, true);
      if (this.minecraft != null && this.minecraft.player != null) {
         ui.text(this.minecraft.player.getName().getString(), INVENTORY_X + 2, 34, Ui.INK, 1.0F, 0, 140, false, true);
         ui.text(tr("storage.drop"), INVENTORY_X + 2, 45, Ui.INK_FAINT, 0.7F, 0, 140, false, true);
      }

      ui.end();
   }

   /** La protección: a la izquierda cómo está y dónde se echa el material; a la derecha, el inventario. */
   private void protection() {
      Ui ui = this.ui;
      Book.frameNation(ui, "proteccion");
      NationPages.colonyBar(ui);
      ui.nine("roles/libro_marco_lista", -155, -112, 147, 202, 8);
      String status = Book.name(4);
      int color = Ui.firstColor(status);
      Book.heading(ui, Ui.plain(status).trim(), -147, -101, 131, color < 0 ? SLATE : Ui.ink(color));
      float y = -78;
      for (String line : Book.lore(4)) {
         String text = Ui.plain(line).trim();
         if (text.isEmpty()) {
            y += 4;
            continue;
         }

         int ink = Ui.firstColor(line);
         y += ui.paragraph(text, -141, y, 119, ink < 0 ? Ui.INK_SOFT : Ui.ink(ink), 0.75F, true, 3) + 1;
         if (y > 6) {
            break;
         }
      }

      NationPages.wide(ui, NationPages.BROWN_BUTTON, -150, 10, 66, tr("protection.how"), null, Book.tip(8));
      NationPages.wide(ui, NationPages.BROWN_BUTTON, -79, 10, 66, tr("protection.table"), null, Book.tip(53));
      ui.center(Ui.plain(Book.name(22)).trim(), -147, 35, 131, SLATE, 0.8F);
      ui.center(tr("protection.drop"), -147, 64, 131, Ui.INK_FAINT, 0.7F);
      Book.heading(ui, tr("storage.inventory"), INVENTORY_X, -97, 144, SLATE);
      for (int i = 0; i < this.menu.slots.size(); i++) {
         Slot slot = this.menu.slots.get(i);
         float x = slot.x - HALF_WIDTH;
         float sy = slot.y - HALF_HEIGHT;
         if (x > -1000) {
            ui.img(ui.over(x, sy, PITCH, PITCH) ? "almacen/libro_casilla_hover" : "almacen/libro_casilla", x, sy, PITCH, PITCH);
         }
      }

      Book.separator(ui, INVENTORY_X, -23, 144);
      ui.paragraph(tr("protection.hint"), INVENTORY_X + 2, 34, 140, Ui.INK_FAINT, 0.75F, false, 4);
   }

   @Override
   protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
   }

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
      super.render(graphics, mouseX, mouseY, partial);
      this.renderTooltip(graphics, mouseX, mouseY);
   }

   @Override
   public boolean mouseClicked(double mouseX, double mouseY, int button) {
      if (button == 0 && this.menu.getCarried().isEmpty()) {
         float mx = (float)(mouseX - this.leftPos - HALF_WIDTH);
         float my = (float)(mouseY - this.topPos - HALF_HEIGHT);
         Ui.Hit hit = this.ui.hitAt(mx, my);
         if (hit != null) {
            // Una zona sin acción solo está para su nota: el clic se queda en ella.
            if (hit.action() != null) {
               Ui.clickSound();
               hit.action().run();
            }

            return true;
         }
      }

      return super.mouseClicked(mouseX, mouseY, button);
   }
}
