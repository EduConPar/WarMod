package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.contract.ContractService;
import com.warmod.domain.Company;
import com.warmod.domain.CompanyPermission;
import com.warmod.domain.Organization;
import com.warmod.domain.Permission;
import com.warmod.fancymenu.MenuMirror;
import com.warmod.mail.MailAddress;
import com.warmod.mail.MailMessage;
import com.warmod.mail.MailService;
import com.warmod.mail.MailThread;
import com.warmod.protection.Protection;
import com.warmod.state.WarState;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * El buzón de la compañía hecho para el libro de FancyMenu ({@code company_menu}): los hilos de la
 * compañía en una rejilla de 3×3, lo último primero; el elegido entero en la hoja de la derecha, y una
 * columna de pestañas para saltar a los demás apartados.
 *
 * <p>Se contesta sin salir: el libro manda lo escrito con {@code /pantalla texto}, que llega a
 * {@link #onText} y se publica en el hilo abierto.
 *
 * <p>Es un apartado del libro de la compañía (ver {@link CompanyBook}); sin FancyMenu se ve como un
 * cofre, y ahí contestar abre el chat. El libro de la nación usa esta misma pantalla para su buzón
 * ({@code warmod:nacion/libro/correo}), sin las pestañas de la compañía.
 */
public class CompanyMailScreen implements MenuScreen {
   /** El apartado de correo del libro. */
   public static final String KEY = CompanyBook.KEY_PREFIX + "correo";
   /** Las nueve cartas de la página, de izquierda a derecha y de arriba abajo. */
   static final int[] LETTERS = {10, 11, 12, 19, 20, 21, 28, 29, 30};
   static final int READING = 24;
   static final int REPLY = 32;
   static final int WRITE = 37;
   /** Con una brújula aquí, la hoja de la derecha es para elegir a quién escribir. */
   static final int MODE = 18;
   static final int KIND_NATION = 4;
   static final int KIND_COMPANY = 5;
   static final int KIND_PLAYER = 6;
   /** Las ocho personas u organizaciones de la página, de arriba abajo en el libro. */
   static final int[] RECIPIENTS = {13, 14, 15, 16, 22, 23, 24, 25};
   static final int LIST_PREV = 40;
   static final int LIST_NEXT = 42;
   static final int PREV = 45;
   /** Los puntos de página van de aquí a {@code DOTS + DOT_COUNT - 1}. */
   static final int DOTS = 46;
   static final int DOT_COUNT = 7;
   static final int NEXT = 43;
   /** Ancho de las líneas de la descripción, en píxeles de la fuente: lo que cabe bien en un tooltip. */
   static final int LINE_PIXELS = 160;
   /** Cuántas líneas lleva la descripción como mucho, para el tooltip del cofre. */
   static final int MAX_LINES = 40;
   /** Ancho del título de la hoja en el libro, en píxeles de la fuente; lo que no quepa acaba en «…». */
   static final int TITLE_PIXELS = 118;
   /** Cuánto texto recibe el libro como mucho: los mensajes más viejos que no quepan se quedan fuera. */
   static final int BOOK_CHARS = 8000;

   private List<MailThread> shown = List.of();
   private int pages = 1;
   private int page;
   private String selected;
   /** Eligiendo destinatario, y de qué tipo; null si no. */
   private MailAddress.Kind picking;
   private int pickPage;
   private int pickPages = 1;
   private List<Recipient> pickShown = List.of();
   /** A quién va la carta nueva que se está escribiendo; null si no hay. */
   private MailAddress draft;
   /** Lo escrito en el buscador de destinatarios, ya normalizado; vacío para verlos todos. */
   private String search = "";
   /** Si ya sonó la página al abrir el libro: solo la primera vez que se pinta esta pantalla. */
   private boolean opened;

   /** Alguien a quien escribir, con el icono que lo representa. */
   private record Recipient(MailAddress address, String name, ItemStack icon) {
   }

   @Override
   public String fancyMenuKey() {
      return "libro/correo";
   }

   /** El correo abierto ya con una carta nueva para ese destinatario. */
   static CompanyMailScreen writingTo(MailAddress to) {
      CompanyMailScreen screen = new CompanyMailScreen();
      screen.draft = to;
      return screen;
   }

   /** ¿Ve este jugador el correo en el libro, por la config o por {@code /pantalla probar}? Si no, en un cofre. */
   public static boolean isBookHome(ServerPlayer player) {
      return !MenuMirror.guiFor(player, KEY).isEmpty();
   }

   @Override
   public void build(NationMenu menu, Organization org) {
      Organization company = org;
      for (int i = 0; i < NationMenu.SIZE; i++) {
         menu.container().setItem(i, Icons.filler());
      }

      if (!this.opened) {
         this.opened = true;
         CompanyBook.pageTurn(menu.player());
      }

      if (company instanceof Company book) {
         CompanyBook.tabs(menu, book);
      }

      if (!canRead(menu.state(), company, menu.player())) {
         menu.container().setItem(READING, Icons.of(Items.BARRIER, Msg.raw("warmod.ui.company_mail.1"),
            Msg.raw("warmod.ui.company_mail.2"), Msg.raw(CompanyMembersScreen.ofNation(company, "warmod.ui.company_mail.3"))));
         menu.container().setItem(WRITE, Icons.disabled(Msg.raw("warmod.ui.company_mail.4"), Msg.raw(CompanyMembersScreen.ofNation(company, "warmod.ui.company_mail.5"))));
         return;
      }

      MailService mail = DemoMenu.mail(menu.state());
      String key = address(company).key();
      List<MailThread> threads = mail.book().threadsFor(Set.of(key));
      this.pages = Math.max(1, (threads.size() + LETTERS.length - 1) / LETTERS.length);
      this.page = Math.min(this.page, this.pages - 1);
      int from = this.page * LETTERS.length;
      this.shown = threads.subList(from, Math.min(threads.size(), from + LETTERS.length));

      long now = System.currentTimeMillis();
      for (int i = 0; i < this.shown.size(); i++) {
         menu.container().setItem(LETTERS[i], this.letter(mail, this.shown.get(i), key, now));
      }

      if (this.picking != null) {
         this.picker(menu, company);
      } else if (this.draft != null) {
         ItemStack to = Icons.titled(Items.WRITTEN_BOOK, com.warmod.mail.MailText.ellipsize(Msg.raw("warmod.ui.company_mail.6") + mail.label(this.draft), TITLE_PIXELS),
            List.of(Msg.raw("warmod.ui.company_mail.7"), Msg.raw("warmod.ui.company_mail.8")));
         // A una compañía o a una nación: la hoja enseña su estandarte.
         if (this.draft.kind() == MailAddress.Kind.COMPANY) {
            menu.state().companies().byId(this.draft.id()).ifPresent(c -> CompanyBook.withNexusBanner(to, c));
         } else if (this.draft.kind() == MailAddress.Kind.NATION) {
            menu.state().zone(this.draft.id()).ifPresent(z -> CompanyBook.withBanner(to, z.banner));
         }

         menu.container().setItem(READING, to);
         menu.container().setItem(REPLY, Icons.of(Items.FEATHER, Msg.raw("warmod.ui.company_mail.9"), Msg.raw("warmod.ui.company_mail.10")));
      } else {
         MailThread open = this.selected == null ? null : mail.book().thread(this.selected).orElse(null);
         menu.container().setItem(READING, open != null ? reading(menu.state(), mail, open, key, now) : this.emptyPage(threads.isEmpty()));
         if (open != null) {
            menu.container().setItem(REPLY, Icons.of(Items.FEATHER, Msg.raw("warmod.ui.company_mail.11"), Msg.raw("warmod.ui.company_mail.12")));
            // Abierto y con algo nuevo (llegó mientras se miraba): se da por visto.
            mail.book().markSeen(open, key, now);
         }
      }

      boolean composing = this.picking != null || this.draft != null;
      menu.container().setItem(WRITE, Icons.of(composing ? Items.BARRIER : Items.PAPER, composing ? Msg.raw("warmod.ui.company_mail.13") : Msg.raw("warmod.ui.company_mail.14"),
         composing ? Msg.raw("warmod.ui.company_mail.15") : Msg.raw("warmod.ui.company_mail.16") + company.displayName()));
      this.pager(menu);
   }

   /** La hoja de elegir destinatario: tres tipos y la lista del elegido, de ocho en ocho. */
   private void picker(NationMenu menu, Organization company) {
      menu.container().setItem(MODE, Icons.of(Items.COMPASS, Msg.raw("warmod.ui.company_mail.17")));
      menu.container().setItem(KIND_NATION, kindIcon(Msg.raw("warmod.ui.company_mail.18"), this.picking == MailAddress.Kind.NATION));
      menu.container().setItem(KIND_COMPANY, kindIcon(Msg.raw("warmod.ui.company_mail.19"), this.picking == MailAddress.Kind.COMPANY));
      menu.container().setItem(KIND_PLAYER, kindIcon(Msg.raw("warmod.ui.company_mail.20"), this.picking == MailAddress.Kind.PLAYER));

      List<Recipient> all = recipients(menu, company, this.picking).stream()
         .filter(r -> this.search.isEmpty() || normalize(r.name()).contains(this.search))
         .toList();
      int per = RECIPIENTS.length;
      this.pickPages = Math.max(1, (all.size() + per - 1) / per);
      this.pickPage = Math.min(this.pickPage, this.pickPages - 1);
      int from = this.pickPage * per;
      this.pickShown = all.subList(from, Math.min(all.size(), from + per));
      for (int i = 0; i < this.pickShown.size(); i++) {
         menu.container().setItem(RECIPIENTS[i], this.pickShown.get(i).icon());
      }

      if (all.isEmpty()) {
         menu.container().setItem(RECIPIENTS[0], Icons.of(Items.BARRIER, this.search.isEmpty() ? Msg.raw("warmod.ui.company_mail.21") : Msg.raw("warmod.ui.company_mail.22")));
      }

      if (this.pickPage > 0) {
         menu.container().setItem(LIST_PREV, Icons.of(Items.ARROW, Msg.raw("warmod.ui.company_mail.23")));
      }

      if (this.pickPage < this.pickPages - 1) {
         menu.container().setItem(LIST_NEXT, Icons.of(Items.ARROW, Msg.raw("warmod.ui.company_mail.24")));
      }
   }

   /** Un tipo de destinatario: el elegido es un mapa, los demás papel. */
   private static ItemStack kindIcon(String name, boolean chosen) {
      return Icons.of(chosen ? Items.MAP : Items.PAPER, (chosen ? "§a" : "§f") + name);
   }

   /** Todos los de ese tipo, por orden alfabético, sin la propia compañía ni quien escribe. */
   private static List<Recipient> recipients(NationMenu menu, Organization company, MailAddress.Kind kind) {
      WarState state = menu.state();
      ServerPlayer player = menu.player();
      var registries = player.level().registryAccess();
      List<Recipient> out = new ArrayList<>();
      switch (kind) {
         case NATION -> {
            for (var zone : state.zones()) {
               if (zone.id.equals(company.id()) && company.kind() == Organization.Kind.NATION) {
                  continue;
               }

               out.add(new Recipient(MailAddress.nation(zone.id), zone.displayName,
                  Icons.banner(zone.banner, registries, zone.displayName, List.of(Msg.raw("warmod.ui.company_mail.25")))));
            }
         }
         case COMPANY -> {
            for (Company other : state.companies().all()) {
               if (!other.id.equals(company.id()) || company.kind() != Organization.Kind.COMPANY) {
                  out.add(new Recipient(MailAddress.company(other.id), other.displayName,
                     Icons.banner(other.banner, registries, other.displayName, List.of(Msg.raw("warmod.ui.company_mail.26")))));
               }
            }
         }
         case PLAYER -> {
            // Todo el que haya entrado alguna vez, más los conectados y los de alguna nación o compañía.
            java.util.Map<java.util.UUID, String> names = new java.util.HashMap<>();
            for (ServerPlayer online : player.server.getPlayerList().getPlayers()) {
               names.put(online.getUUID(), online.getGameProfile().getName());
            }

            Set<java.util.UUID> known = new java.util.HashSet<>(names.keySet());
            known.addAll(everyoneWhoJoined(player.server));
            state.zones().forEach(z -> {
               known.addAll(z.leaders);
               known.addAll(z.members);
            });
            state.companies().all().forEach(c -> known.addAll(c.everyone()));
            known.remove(player.getUUID());
            for (java.util.UUID id : known) {
               String name = names.get(id);
               if (name == null && player.server.getProfileCache() != null) {
                  name = player.server.getProfileCache().get(id).map(com.mojang.authlib.GameProfile::getName).orElse(null);
               }

               if (name == null) {
                  // La gente de los menús de ejemplo no tiene perfil.
                  name = DemoMenu.person(id).map(DemoMenu.Person::name).orElse(null);
               }

               if (name != null) {
                  out.add(new Recipient(MailAddress.player(id), name, Icons.playerHead(id, name, List.of(Msg.raw("warmod.ui.company_mail.27")))));
               }
            }
         }
         default -> {
         }
      }

      out.sort(java.util.Comparator.comparing(r -> r.name().toLowerCase(java.util.Locale.ROOT)));
      return out;
   }

   /** El sobre: sin leer, leído hace un momento, o el que está abierto en la hoja. */
   private ItemStack letter(MailService mail, MailThread thread, String key, long now) {
      long unread = thread.unreadCount(key);
      List<String> lore = new ArrayList<>();
      lore.add(unread > 0 ? "§e" + unread + Msg.raw("warmod.ui.company_mail.28") : Msg.raw("warmod.ui.company_mail.29"));
      lore.add("§8" + MailService.ago(thread.updatedAt, now));
      var item = thread.id.equals(this.selected) ? Items.WRITTEN_BOOK : unread > 0 ? Items.WRITABLE_BOOK : Items.BOOK;
      return Icons.titled(item, (unread > 0 ? "§e" : "§f") + others(mail, thread, key), lore);
   }

   /**
    * La hoja con el hilo: quién, y sus mensajes del más nuevo al más viejo, partidos en líneas que quepan. El texto va sin
    * código de color, para que el libro lo pinte con el suyo y el cofre en gris.
    */
   private static ItemStack reading(WarState state, MailService mail, MailThread thread, String key, long now) {
      // Lo más nuevo arriba: lo que se acaba de mandar sale sin tener que bajar.
      List<String> lore = new ArrayList<>();
      StringBuilder book = new StringBuilder();
      // El nombre de quien escribe va en el color de su compañía o nación: cada color distinto toma uno
      // de los códigos de warMod (§g, §h…), y la paleta viaja con el objeto. En el cofre, dorado.
      List<Integer> palette = new ArrayList<>();
      for (MailMessage message : thread.messages.reversed()) {
         Integer color = MailAddress.parse(message.from).map(a -> CompanyBook.colorOf(state, a)).orElse(null);
         String code = "";
         if (color != null) {
            int index = palette.indexOf(color);
            if (index < 0 && palette.size() < CompanyBook.COLOR_CODES.length()) {
               palette.add(color);
               index = palette.size() - 1;
            }

            code = index < 0 ? "" : "§" + CompanyBook.COLOR_CODES.charAt(index);
         }

         // Cada cabecera acaba en §r: si no, su color seguiría en las líneas del mensaje.
         String header = "§6" + code + message.authorName + " §8· " + shortAgo(message.sentAt, now) + "§r";
         if (book.length() + header.length() + message.text.length() > BOOK_CHARS) {
            break;
         }

         if (!book.isEmpty()) {
            book.append("\n\n");
         }

         book.append(header).append('\n').append(CompanyBook.PLAIN).append(message.text);
         if (lore.size() < MAX_LINES) {
            if (!lore.isEmpty()) {
               lore.add("");
            }

            lore.add(header);
            lore.addAll(com.warmod.mail.MailText.wrap(message.text, LINE_PIXELS));
         }
      }

      if (lore.size() > MAX_LINES) {
         lore = new ArrayList<>(lore.subList(0, MAX_LINES));
      }

      // Con quién es: el nombre de la propia compañía sobra, y en una línea cabe mejor.
      String title = com.warmod.mail.MailText.ellipsize(others(mail, thread, key), TITLE_PIXELS);
      // El libro recibe el texto sin partir y lo parte él a su ancho; el cofre, la descripción partida.
      ItemStack item = MenuMirror.withScreenText(Icons.titled(Items.WRITTEN_BOOK, title, lore), book.toString());
      int[] colors = palette.stream().mapToInt(Integer::intValue).toArray();
      net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, item,
         tag -> tag.putIntArray(CompanyBook.PALETTE, colors));
      return item;
   }

   /** «ahora», «26 min», «3 h», «2 d»: corto, para que quepa en la misma línea que el nombre. */
   static String shortAgo(long then, long now) {
      long minutes = Math.max(0L, now - then) / 60000L;
      if (minutes < 1L) {
         return Msg.raw("warmod.ui.company_mail.now");
      }

      if (minutes < 60L) {
         return minutes + " min";
      }

      return minutes < 24L * 60L ? minutes / 60L + " h" : minutes / (24L * 60L) + " d";
   }

   private ItemStack emptyPage(boolean nothing) {
      return nothing
         ? Icons.of(Items.MAP, Msg.raw("warmod.ui.company_mail.30"), Msg.raw("warmod.ui.company_mail.31"))
         : Icons.of(Items.MAP, Msg.raw("warmod.ui.company_mail.32"), Msg.raw("warmod.ui.company_mail.33"));
   }

   /** Flechas y puntos: hasta {@link #DOT_COUNT} páginas alrededor de la actual, centradas. */
   private void pager(NationMenu menu) {
      if (this.page > 0) {
         menu.container().setItem(PREV, Icons.of(Items.ARROW, Msg.raw("warmod.ui.company_mail.34")));
      }

      if (this.page < this.pages - 1) {
         menu.container().setItem(NEXT, Icons.of(Items.ARROW, Msg.raw("warmod.ui.company_mail.35")));
      }

      if (this.pages < 2) {
         return;
      }

      int count = Math.min(this.pages, DOT_COUNT);
      int first = Math.max(0, Math.min(this.page - count / 2, this.pages - count));
      int offset = (DOT_COUNT - count) / 2;
      for (int i = 0; i < count; i++) {
         int target = first + i;
         ItemStack dot = Icons.of(target == this.page ? Items.BOOK : Items.PAPER, Msg.raw("warmod.ui.company_mail.36") + (target + 1) + Msg.raw("warmod.ui.company_mail.37") + this.pages);
         dot.setCount(Math.min(target + 1, dot.getMaxStackSize()));
         menu.container().setItem(DOTS + offset + i, dot);
      }
   }

   @Override
   public void onClick(NationMenu menu, Organization org, int slot, int button, ClickType input, ServerPlayer player) {
      Organization company = org;
      if (company instanceof Company book && CompanyBook.tabClick(menu, book, slot, player, this)) {
         return;
      }

      WarState state = menu.state();
      switch (slot) {
         case PREV -> {
            this.page = Math.max(0, this.page - 1);
            menu.refresh();
         }
         case NEXT -> {
            this.page = Math.min(this.pages - 1, this.page + 1);
            menu.refresh();
         }
         case REPLY -> {
            MailThread open = this.selected == null ? null : DemoMenu.mail(state).book().thread(this.selected).orElse(null);
            if (open != null && canRead(state, company, player) && !DemoMenu.blocked(state, player)) {
               player.closeContainer();
               MailService.openChat(player, MailService.get().replyCommand(open, address(company)));
            }
         }
         case WRITE -> {
            if (!canRead(state, company, player)) {
               return;
            }

            if (this.picking != null || this.draft != null) {
               this.picking = null;
               this.draft = null;
            } else {
               this.picking = MailAddress.Kind.NATION;
               this.pickPage = 0;
            }

            menu.refresh();
         }
         default -> {
            if (this.picking != null && this.pickerClick(menu, company, slot, player)) {
               return;
            }

            if (slot >= DOTS && slot < DOTS + DOT_COUNT) {
               ItemStack dot = menu.container().getItem(slot);
               if (dot.is(Items.PAPER) || dot.is(Items.BOOK)) {
                  this.page = Math.min(this.pages - 1, dot.getCount() - 1);
                  menu.refresh();
               }

               return;
            }

            int index = indexOf(slot);
            if (index >= 0 && index < this.shown.size() && canRead(state, company, player)) {
               MailThread thread = this.shown.get(index);
               this.selected = thread.id;
               this.picking = null;
               this.draft = null;
               CompanyBook.pageTurn(player);
               DemoMenu.mail(state).book().markSeen(thread, address(company).key(), System.currentTimeMillis());
               menu.refresh();
            }
         }
      }
   }

   /** @return si el clic era de la hoja de elegir destinatario */
   private boolean pickerClick(NationMenu menu, Organization company, int slot, ServerPlayer player) {
      MailAddress.Kind kind = switch (slot) {
         case KIND_NATION -> MailAddress.Kind.NATION;
         case KIND_COMPANY -> MailAddress.Kind.COMPANY;
         case KIND_PLAYER -> MailAddress.Kind.PLAYER;
         default -> null;
      };
      if (kind != null) {
         this.picking = kind;
         this.pickPage = 0;
         menu.refresh();
         return true;
      }

      if (slot == LIST_PREV || slot == LIST_NEXT) {
         this.pickPage = Math.max(0, Math.min(this.pickPages - 1, this.pickPage + (slot == LIST_NEXT ? 1 : -1)));
         menu.refresh();
         return true;
      }

      for (int i = 0; i < RECIPIENTS.length; i++) {
         if (RECIPIENTS[i] == slot && i < this.pickShown.size()) {
            MailAddress to = this.pickShown.get(i).address();
            this.picking = null;
            if (company instanceof Company ? isBookHome(player) : MenuMirror.inNativeBook(player)) {
               // En el libro se escribe abajo y se manda con /pantalla texto.
               this.draft = to;
               this.selected = null;
               CompanyBook.pageTurn(player);
               menu.refresh();
            } else if (!DemoMenu.blocked(menu.state(), player)) {
               // En el cofre no hay dónde escribir: el chat, con el comando ya puesto.
               player.closeContainer();
               MailService.openChat(player, MailService.writeCommand(to, address(company)));
            }

            return true;
         }
      }

      return false;
   }

   /** El buscador de destinatarios: filtra la lista por el nombre, sin mayúsculas ni tildes. */
   @Override
   public void onSearch(NationMenu menu, Organization org, String text, ServerPlayer player) {
      String normalized = normalize(text.trim());
      if (!normalized.equals(this.search)) {
         this.search = normalized;
         this.pickPage = 0;
         if (this.picking != null) {
            menu.refresh();
         }
      }
   }

   /** En minúsculas y sin tildes, para que buscar «angela» encuentre «Ángela». */
   static String normalize(String text) {
      return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
         .replaceAll("\\p{M}", "")
         .toLowerCase(java.util.Locale.ROOT);
   }

   /** Lo escrito en el libro: la carta nueva si se está escribiendo una, o una respuesta en el hilo abierto. */
   @Override
   public void onText(NationMenu menu, Organization org, String text, ServerPlayer player) {
      Organization company = org;
      if (!canRead(menu.state(), company, player)) {
         return;
      }

      MailService mail = DemoMenu.mail(menu.state());
      if (this.draft != null) {
         mail.send(player, address(company), this.draft, text).ifPresent(posted -> {
            this.draft = null;
            this.selected = posted.thread().id;
            this.page = 0;
         });
         menu.refresh();
         return;
      }

      MailThread open = this.selected == null ? null : mail.book().thread(this.selected).orElse(null);
      if (open == null) {
         player.sendSystemMessage(net.minecraft.network.chat.Component.literal(Msg.raw("warmod.ui.company_mail.38")));
         return;
      }

      mail.reply(player, open, address(company), text);
      // La nueva va la primera: se vuelve a la primera página para verla abierta.
      this.page = 0;
      menu.refresh();
   }

   private static List<java.util.UUID> joinedCache = List.of();
   private static long joinedCacheAt;

   /**
    * Todo el que ha entrado alguna vez al servidor: cada uno tiene su ficha en {@code playerdata}. Se
    * guarda un minuto, que el buscador vuelve a pintar la lista con cada búsqueda.
    */
   private static List<java.util.UUID> everyoneWhoJoined(net.minecraft.server.MinecraftServer server) {
      long now = System.currentTimeMillis();
      if (now - joinedCacheAt < 60_000L) {
         return joinedCache;
      }

      List<java.util.UUID> out = new ArrayList<>();
      java.nio.file.Path dir = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.PLAYER_DATA_DIR);
      try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.list(dir)) {
         files.map(f -> f.getFileName().toString())
            .filter(name -> name.endsWith(".dat"))
            .forEach(name -> {
               try {
                  out.add(java.util.UUID.fromString(name.substring(0, name.length() - 4)));
               } catch (IllegalArgumentException e) {
                  // No es la ficha de un jugador.
               }
            });
      } catch (java.io.IOException e) {
         com.warmod.WarMod.LOGGER.warn("No se pudo leer la carpeta de jugadores {}", dir, e);
      }

      joinedCache = List.copyOf(out);
      joinedCacheAt = now;
      return joinedCache;
   }

   private static int indexOf(int slot) {
      for (int i = 0; i < LETTERS.length; i++) {
         if (LETTERS[i] == slot) {
            return i;
         }
      }

      return -1;
   }

   private static boolean canRead(WarState state, Organization company, ServerPlayer player) {
      // El permiso de correo se llama igual en una nación y en una compañía.
      return Protection.hasPermission(state, company, player.getUUID(), CompanyPermission.MAIL.id());
   }

   private static MailAddress address(Organization company) {
      return new MailAddress(company.kind() == Organization.Kind.COMPANY ? MailAddress.Kind.COMPANY : MailAddress.Kind.NATION, company.id());
   }

   /** Con quién es la carta: los participantes que no son la compañía. */
   private static String others(MailService mail, MailThread thread, String key) {
      return thread.participants.stream().filter(k -> !k.equals(key)).map(mail::label).reduce((a, b) -> a + ", " + b)
         .orElseGet(() -> mail.label(key));
   }
}
