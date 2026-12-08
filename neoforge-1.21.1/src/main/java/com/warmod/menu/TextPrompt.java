package com.warmod.menu;

import com.warmod.i18n.Msg;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/**
 * El cuadro para escribir texto desde un menú.
 *
 * <p>Un cofre no tiene dónde escribir, y mandar al jugador a copiar un comando en el chat es
 * justo lo que un menú tiene que evitar. Un yunque sí trae campo de texto, así que se abre uno sin
 * yunque detrás: se pone un objeto en la casilla de entrada, el jugador escribe el nombre y al
 * recoger el resultado se ejecuta la acción con lo que haya escrito.
 */
public class TextPrompt extends AnvilMenu {
   private final ServerPlayer player;
   private final Consumer<String> onConfirm;
   private final Runnable onCancel;
   private String typed;
   private boolean confirmed;
   /** ¿Se abrió desde el libro de la compañía que pinta el cliente? Entonces es un aviso del libro, no un yunque. */
   private final boolean book;

   public static void open(ServerPlayer player, String title, String initial, List<String> hint, Consumer<String> onConfirm, Runnable onCancel) {
      open(player, title, initial, hint, onConfirm, onCancel, com.warmod.fancymenu.MenuMirror.inNativeBook(player));
   }

   /** Lo mismo, pero si el jugador está en el libro que pinta su cliente, como un aviso del libro. */
   public static void openInBook(ServerPlayer player, String title, String initial, List<String> hint, Consumer<String> onConfirm, Runnable onCancel) {
      open(player, title, initial, hint, onConfirm, onCancel, com.warmod.fancymenu.MenuMirror.inNativeBook(player));
   }

   private static void open(
      ServerPlayer player, String title, String initial, List<String> hint, Consumer<String> onConfirm, Runnable onCancel, boolean book
   ) {
      player.openMenu(
         new SimpleMenuProvider(
            (id, inv, p) -> new TextPrompt(id, inv, (ServerPlayer)p, initial, hint, onConfirm, onCancel, book), Component.literal(title)
         )
      );
   }

   /** Para {@code fancyMenuScreens}: el de siempre, o el aviso del libro. */
   public String fancyMenuKey() {
      return this.book ? BOOK_KEY : "warmod:TextPrompt";
   }

   public static final String BOOK_KEY = "warmod:contratos/texto";

   public boolean inBook() {
      return this.book;
   }

   /** Cancelar sin cerrar el menú: se vuelve a donde se estaba, como al cerrarlo, pero sin pasar por el mundo. */
   public void cancel() {
      if (this.confirmed) {
         return;
      }

      this.confirmed = true;
      this.resultSlots.setItem(0, ItemStack.EMPTY);
      this.inputSlots.setItem(0, ItemStack.EMPTY);
      this.setCarried(ItemStack.EMPTY);
      if (this.onCancel != null) {
         this.onCancel.run();
      }

      if (this.player.containerMenu == this) {
         this.player.closeContainer();
      }
   }

   private TextPrompt(
      int id, Inventory inventory, ServerPlayer player, String initial, List<String> hint, Consumer<String> onConfirm, Runnable onCancel,
      boolean book
   ) {
      super(id, inventory, ContainerLevelAccess.NULL);
      this.player = player;
      this.onConfirm = onConfirm;
      this.onCancel = onCancel;
      this.book = book;
      this.typed = initial == null ? "" : initial;
      // La casilla de entrada tiene que llevar algo o el cliente no dibuja el campo de texto.
      this.inputSlots.setItem(0, Icons.titled(Items.NAME_TAG, this.typed.isEmpty() ? " " : this.typed, hint));
      this.createResult();
   }

   @Override
   public boolean setItemName(String name) {
      this.typed = name == null ? "" : name.trim();
      this.createResult();
      this.broadcastChanges();
      return true;
   }

   @Override
   public void createResult() {
      // El resultado es solo el botón de aceptar: enseña lo que se va a mandar y no cuesta niveles.
      boolean empty = this.typed.isBlank();
      this.resultSlots
         .setItem(
            0,
            empty
               ? Icons.of(Items.BARRIER, Msg.raw("warmod.ui.text_prompt.1"))
               : Icons.of(Items.WRITABLE_BOOK, "§a" + this.typed, Msg.raw("warmod.ui.text_prompt.2"))
         );
      this.broadcastChanges();
   }

   @Override
   protected boolean mayPickup(Player player, boolean hasResult) {
      return !this.typed.isBlank();
   }

   @Override
   protected void onTake(Player player, ItemStack stack) {
      this.confirm();
   }

   /**
    * El resultado es un botón, no un objeto: al pulsarlo se ejecuta la acción y no se lleva nada.
    * Hay que vaciar también lo que el jugador tenga en el cursor, porque al cerrar el menú vanilla
    * se lo devuelve al inventario y así es como acababa quedándose el libro.
    */
   private void confirm() {
      if (this.confirmed) {
         return;
      }

      String value = this.typed;
      this.resultSlots.setItem(0, ItemStack.EMPTY);
      this.inputSlots.setItem(0, ItemStack.EMPTY);
      this.setCarried(ItemStack.EMPTY);
      if (!value.isBlank()) {
         this.confirmed = true;
         // Cerrar antes de actuar: la acción suele reabrir el menú y el yunque no puede quedar encima.
         if (this.book) {
            // En el libro no se cierra: lo que venga se abre encima y el ratón no salta al centro.
            this.onConfirm.accept(value);
            if (this.player.containerMenu == this) {
               this.player.closeContainer();
            }
         } else {
            this.player.closeContainer();
            this.onConfirm.accept(value);
         }
      }
   }

   /**
    * Aquí no se guardan objetos, así que el shift+clic no mueve nada: sobre el resultado confirma,
    * y en cualquier otra casilla se queda quieto. Sin esto, arrastrar el resultado se saltaba
    * {@code onTake} y el libro se colaba en el inventario.
    */
   @Override
   public ItemStack quickMoveStack(Player player, int index) {
      if (index == RESULT_SLOT) {
         this.confirm();
      }

      return ItemStack.EMPTY;
   }

   @Override
   public void removed(Player player) {
      // Ni la etiqueta de la entrada ni el botón del resultado son del jugador: fuera antes de que
      // vanilla se ponga a devolver lo que quede en las casillas.
      this.inputSlots.setItem(0, ItemStack.EMPTY);
      this.resultSlots.setItem(0, ItemStack.EMPTY);
      super.removed(player);
      if (!this.confirmed && this.onCancel != null) {
         // Una sola vez, y en el tick siguiente. Si el menú de vuelta se abriera aquí mismo, abrirlo
         // cerraría este yunque —que para el servidor aún es el menú abierto—, eso volvería a llamar a
         // removed y se reabriría otra vez sin fin hasta tumbar el servidor. Y aunque se cortara el
         // bucle, al terminar este cierre vanilla pisaría el menú recién abierto con el inventario.
         this.confirmed = true;
         Runnable cancel = this.onCancel;
         this.player.server.tell(new net.minecraft.server.TickTask(this.player.server.getTickCount() + 1, () -> {
            if (!this.player.hasDisconnected()) {
               cancel.run();
            }
         }));
      }
   }

   @Override
   public boolean stillValid(Player player) {
      return true;
   }

   @Override
   protected boolean isValidBlock(BlockState state) {
      return true;
   }
}
