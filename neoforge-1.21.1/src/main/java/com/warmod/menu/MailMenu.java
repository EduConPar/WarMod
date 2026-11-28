package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.mail.MailAddress;
import com.warmod.mail.MailMessage;
import com.warmod.mail.MailService;
import com.warmod.mail.MailThread;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * El buzón como cofre: los hilos de uno o varios buzones, lo último primero.
 *
 * <p>Leer y escribir se hace en el chat, que es donde cabe el texto: clic izquierdo enseña el hilo
 * entero y clic derecho deja el chat abierto con el comando para contestar ya escrito.
 *
 * <p>No cuelga de {@link NationMenu} porque el buzón personal no es de ninguna organización; desde el
 * menú de una nación o compañía se abre con su buzón y un botón para volver.
 */
public class MailMenu extends ChestMenu {
   private static final int ROWS = 6;
   private static final int SIZE = ROWS * 9;
   private static final int PER_PAGE = 45;
   private static final int BACK = 45;
   private static final int PREV = 48;
   private static final int WRITE = 49;
   private static final int NEXT = 50;

   private final ServerPlayer player;
   private final List<MailAddress> view;
   private final Runnable back;
   private final SimpleContainer container;
   private List<MailThread> shown = List.of();
   private int page;

   /**
    * @param view los buzones que se enseñan
    * @param back qué abrir al pulsar volver; null para no poner el botón
    */
   public static void open(ServerPlayer player, List<MailAddress> view, String title, Runnable back) {
      SimpleContainer container = new SimpleContainer(SIZE);
      player.openMenu(new SimpleMenuProvider(
         (id, inv, p) -> new MailMenu(id, inv, container, (ServerPlayer)p, view, back),
         Component.literal(title)
      ));
   }

   private MailMenu(int id, Inventory inventory, SimpleContainer container, ServerPlayer player, List<MailAddress> view, Runnable back) {
      super(net.minecraft.world.inventory.MenuType.GENERIC_9x6, id, inventory, container, ROWS);
      this.player = player;
      this.view = List.copyOf(view);
      this.back = back;
      this.container = container;
      this.refresh();
   }

   /** Si el buzón es de una sola organización, se escribe en su nombre. */
   private MailAddress singleSender() {
      return this.view.size() == 1 ? this.view.get(0) : null;
   }

   private void refresh() {
      MailService mail = MailService.get();
      Set<String> keys = MailService.keys(this.view);
      List<MailThread> threads = mail.book().threadsFor(keys);
      int pages = Math.max(1, (threads.size() + PER_PAGE - 1) / PER_PAGE);
      this.page = Math.min(this.page, pages - 1);
      int from = this.page * PER_PAGE;
      this.shown = threads.subList(from, Math.min(threads.size(), from + PER_PAGE));

      for (int i = 0; i < SIZE; i++) {
         this.container.setItem(i, i < PER_PAGE ? ItemStack.EMPTY : Icons.filler());
      }

      long now = System.currentTimeMillis();
      for (int i = 0; i < this.shown.size(); i++) {
         this.container.setItem(i, this.icon(mail, this.shown.get(i), keys, now));
      }

      if (this.back != null) {
         this.container.setItem(BACK, Icons.back());
      }

      if (this.page > 0) {
         this.container.setItem(PREV, Icons.of(Items.ARROW, Msg.raw("warmod.ui.mail.1")));
      }

      if (this.page < pages - 1) {
         this.container.setItem(NEXT, Icons.of(Items.ARROW, Msg.raw("warmod.ui.mail.2")));
      }

      MailAddress sender = this.singleSender();
      this.container.setItem(WRITE, Icons.of(Items.FEATHER, Msg.raw("warmod.ui.mail.3"),
         sender == null ? Msg.raw("warmod.ui.mail.4") : Msg.raw("warmod.ui.mail.5") + mail.label(sender),
         Msg.raw("warmod.ui.mail.6"),
         Msg.raw("warmod.ui.mail.7"),
         "", Msg.raw("warmod.ui.mail.8"),
         "§8" + threads.size() + Msg.raw("warmod.ui.mail.9") + (this.page + 1) + "/" + pages));
      this.broadcastChanges();
   }

   private ItemStack icon(MailService mail, MailThread thread, Set<String> keys, long now) {
      long unread = keys.stream().filter(thread::involves).mapToLong(thread::unreadCount).sum();
      String others = thread.participants.stream().filter(k -> !keys.contains(k)).map(mail::label).collect(Collectors.joining(", "));
      if (others.isEmpty()) {
         others = thread.participants.stream().map(mail::label).collect(Collectors.joining(", "));
      }

      List<String> lore = new ArrayList<>();
      if (this.view.size() > 1) {
         lore.add(Msg.raw("warmod.ui.mail.10") + thread.participants.stream().filter(keys::contains).map(mail::label).collect(Collectors.joining(", ")));
      }

      lore.add(unread > 0 ? "§e" + unread + Msg.raw("warmod.ui.mail.11") : Msg.raw("warmod.ui.mail.12"));
      lore.add("");
      List<MailMessage> messages = thread.messages;
      for (MailMessage message : messages.subList(Math.max(0, messages.size() - 4), messages.size())) {
         String text = message.text.length() > 40 ? message.text.substring(0, 40) + "…" : message.text;
         lore.add("§7" + message.authorName + ": §f" + text);
      }

      lore.add("§8" + MailService.ago(thread.updatedAt, now) + " · " + thread.id);
      lore.add("");
      lore.add(Msg.raw("warmod.ui.mail.13"));
      lore.add(Msg.raw("warmod.ui.mail.14"));
      return Icons.titled(unread > 0 ? Items.WRITABLE_BOOK : Items.BOOK, (unread > 0 ? "§e" : "§f") + others, lore);
   }

   @Override
   public void clicked(int slot, int button, ClickType input, Player who) {
      if (slot < 0 || slot >= SIZE) {
         super.clicked(slot, button, input, who);
         return;
      }

      if (!(who instanceof ServerPlayer clicker)) {
         return;
      }

      MailService mail = MailService.get();
      if (slot < this.shown.size()) {
         MailThread thread = this.shown.get(slot);
         clicker.closeContainer();
         if (button == 1) {
            MailAddress as = thread.participants.stream()
               .filter(k -> MailService.keys(this.view).contains(k))
               .map(MailAddress::parse).flatMap(java.util.Optional::stream)
               .findFirst().orElse(null);
            MailService.openChat(clicker, mail.replyCommand(thread, as));
         } else {
            mail.printThread(clicker, thread);
         }

         return;
      }

      switch (slot) {
         case BACK -> {
            if (this.back != null) {
               this.back.run();
            }
         }
         case PREV -> {
            this.page = Math.max(0, this.page - 1);
            this.refresh();
         }
         case NEXT -> {
            this.page++;
            this.refresh();
         }
         case WRITE -> {
            clicker.closeContainer();
            MailService.openChat(clicker, MailService.writeCommand(null, this.singleSender()));
         }
         default -> this.broadcastChanges();
      }
   }

   @Override
   public ItemStack quickMoveStack(Player who, int index) {
      return ItemStack.EMPTY;
   }

   @Override
   public boolean stillValid(Player who) {
      return who == this.player;
   }
}
