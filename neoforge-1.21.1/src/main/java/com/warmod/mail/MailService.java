package com.warmod.mail;

import com.mojang.authlib.GameProfile;
import com.warmod.WarMod;
import com.warmod.domain.Company;
import com.warmod.domain.CompanyPermission;
import com.warmod.domain.Faction;
import com.warmod.domain.NationPermission;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.protection.Protection;
import com.warmod.state.WarState;
import com.warmod.util.PlayerNames;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * El correo en el juego: quién puede leer cada buzón, entregar lo que se escribe y enseñarlo.
 *
 * <p>Cada buzón lo leen y lo usan: el suyo, cada jugador; el de una nación, quien tenga el permiso de
 * correo en ella; el de una compañía, igual; y el de una facción, los líderes de sus naciones.
 *
 * <p>Lo que llega a alguien conectado se le enseña entero en el chat, resaltado, y eso cuenta como visto:
 * desde ahí empiezan los días que se guarda. A quien no está conectado se le avisa al entrar de cuánto
 * tiene sin leer, pero eso no cuenta como visto hasta que lo abra.
 */
public final class MailService {
   private static final long DAY = 24L * 60L * 60L * 1000L;
   private static volatile MailService instance;

   private final WarState state;
   private final MailBook book = new MailBook();
   private MailStore store;
   private MinecraftServer server;
   /** El correo de un menú de ejemplo: no se guarda ni avisa a nadie. */
   private boolean quiet;

   private MailService(WarState state) {
      this.state = state;
      this.book.setOnChange(() -> {
         if (this.store != null) {
            this.store.save(this.book);
         }
      });
   }

   public static MailService init(WarState state) {
      instance = new MailService(state);
      return instance;
   }

   public static MailService get() {
      return instance;
   }

   /**
    * Un correo aparte sobre otro estado, que no se guarda ni avisa a nadie: el de los menús de
    * ejemplo ({@code /pantalla ejemplo}), para que escribir en ellos no llegue a ningún buzón de verdad.
    */
   public static MailService sandbox(WarState state, MinecraftServer server) {
      MailService mail = new MailService(state);
      mail.server = server;
      mail.quiet = true;
      return mail;
   }

   public MailBook book() {
      return this.book;
   }

   public void onServerStarted(MinecraftServer server, Path file) {
      this.server = server;
      this.store = new MailStore(file);
      this.store.load(this.book);
      WarMod.LOGGER.info("Correo: {} hilos cargados", this.book.all().size());
   }

   public void onServerStopping() {
      if (this.store != null) {
         this.store.save(this.book);
      }

      this.server = null;
   }

   // --- direcciones ------------------------------------------------------------------------------

   public boolean exists(String key) {
      return MailAddress.parse(key).map(this::exists).orElse(false);
   }

   public boolean exists(MailAddress address) {
      return switch (address.kind()) {
         case PLAYER -> true;
         case NATION -> this.state.zone(address.id()).isPresent();
         case FACTION -> this.state.faction(address.id()).isPresent();
         case COMPANY -> this.state.companies().byId(address.id()).isPresent();
      };
   }

   /** El nombre con el que se enseña una dirección. */
   public String nameOf(MailAddress address) {
      return switch (address.kind()) {
         case PLAYER -> {
            try {
               yield this.server == null ? address.id().substring(0, 8) : PlayerNames.plain(this.server, UUID.fromString(address.id()));
            } catch (IllegalArgumentException e) {
               yield address.id();
            }
         }
         case NATION -> this.state.zone(address.id()).map(z -> z.displayName).orElse(address.id());
         case FACTION -> this.state.faction(address.id()).map(f -> f.displayName).orElse(address.id());
         case COMPANY -> this.state.companies().byId(address.id()).map(c -> c.displayName).orElse(address.id());
      };
   }

   public String nameOf(String key) {
      return MailAddress.parse(key).map(this::nameOf).orElse(key);
   }

   /** Lo que se antepone al nombre para saber de qué tipo es. */
   public static String icon(MailAddress.Kind kind) {
      return switch (kind) {
         case PLAYER -> "";
         case NATION -> "⚐ ";
         case FACTION -> "⚜ ";
         case COMPANY -> "⚔ ";
      };
   }

   public String label(MailAddress address) {
      return icon(address.kind()) + this.nameOf(address);
   }

   public String label(String key) {
      return MailAddress.parse(key).map(this::label).orElse(key);
   }

   /** ¿Puede este jugador leer y escribir en nombre de esa dirección? */
   public boolean canUse(UUID player, MailAddress address) {
      return switch (address.kind()) {
         case PLAYER -> address.id().equals(player.toString());
         case NATION -> this.state.zone(address.id())
            .map(zone -> Protection.hasPermission(this.state, zone, player, NationPermission.MAIL))
            .orElse(false);
         case COMPANY -> this.state.companies().byId(address.id())
            .map(company -> Protection.hasPermission(this.state, company, player, CompanyPermission.MAIL.id()))
            .orElse(false);
         case FACTION -> this.state.faction(address.id()).map(faction -> this.leadsMemberNation(player, faction)).orElse(false);
      };
   }

   private boolean leadsMemberNation(UUID player, Faction faction) {
      return faction.memberZoneIds.stream().map(this.state::zone).flatMap(Optional::stream).anyMatch(z -> z.leaders.contains(player));
   }

   /** Todos los buzones de un jugador: el suyo primero y luego los de sus organizaciones. */
   public List<MailAddress> mailboxesOf(UUID player) {
      List<MailAddress> out = new ArrayList<>();
      out.add(MailAddress.player(player));
      for (Zone zone : this.state.zones()) {
         MailAddress address = MailAddress.nation(zone.id);
         if (this.canUse(player, address)) {
            out.add(address);
         }
      }

      for (Faction faction : this.state.factions()) {
         if (this.leadsMemberNation(player, faction)) {
            out.add(MailAddress.faction(faction.id));
         }
      }

      for (Company company : this.state.companies().all()) {
         MailAddress address = MailAddress.company(company.id);
         if (this.canUse(player, address)) {
            out.add(address);
         }
      }

      return out;
   }

   public static Set<String> keys(List<MailAddress> addresses) {
      return addresses.stream().map(MailAddress::key).collect(Collectors.toCollection(LinkedHashSet::new));
   }

   /** Con qué dirección contesta este jugador en ese hilo: la primera de las suyas que participe. */
   public Optional<MailAddress> replyAddress(UUID player, MailThread thread) {
      return thread.participants.stream()
         .map(MailAddress::parse)
         .flatMap(Optional::stream)
         .filter(a -> this.canUse(player, a))
         .findFirst();
   }

   // --- escribir ---------------------------------------------------------------------------------

   public Optional<MailBook.Posted> send(ServerPlayer author, MailAddress from, MailAddress to, String text) {
      if (!this.canUse(author.getUUID(), from)) {
         author.sendSystemMessage(Msg.err("warmod.mail.err.no_permission", this.label(from)));
         return Optional.empty();
      }

      if (!this.exists(to)) {
         author.sendSystemMessage(Msg.err("warmod.mail.err.unknown_recipient", to.id()));
         return Optional.empty();
      }

      if (from.equals(to)) {
         author.sendSystemMessage(Msg.err("warmod.mail.err.self"));
         return Optional.empty();
      }

      Optional<MailBook.Posted> posted = this.book.send(
         from, to, author.getUUID().toString(), author.getGameProfile().getName(), text, System.currentTimeMillis()
      );
      if (posted.isEmpty()) {
         author.sendSystemMessage(Msg.err("warmod.mail.err.empty"));
         return posted;
      }

      this.deliver(author.server, author, from, posted.get());
      return posted;
   }

   /**
    * Escribe sin comprobar permisos: lo usan los avisos del propio mod, como los de los contratos, que
    * tienen que llegar aunque quien ha pulsado el botón no tenga permiso de correo.
    */
   public Optional<MailBook.Posted> post(MinecraftServer server, String authorName, MailAddress from, MailAddress to, String text) {
      Optional<MailBook.Posted> posted = this.book.send(from, to, "", authorName, text, System.currentTimeMillis());
      posted.ifPresent(p -> this.deliver(server, null, from, p));
      return posted;
   }

   public Optional<MailBook.Posted> reply(ServerPlayer author, MailThread thread, MailAddress from, String text) {
      if (from == null) {
         from = this.replyAddress(author.getUUID(), thread).orElse(null);
      }

      if (from == null || !this.canUse(author.getUUID(), from) || !thread.involves(from.key())) {
         author.sendSystemMessage(Msg.err("warmod.mail.err.not_participant", thread.id));
         return Optional.empty();
      }

      Optional<MailBook.Posted> posted = this.book.reply(
         thread, from, author.getUUID().toString(), author.getGameProfile().getName(), text, System.currentTimeMillis()
      );
      if (posted.isEmpty()) {
         author.sendSystemMessage(Msg.err("warmod.mail.err.empty"));
         return posted;
      }

      this.deliver(author.server, author, from, posted.get());
      return posted;
   }

   /**
    * Enseña el mensaje a todos los que lo pueden leer y están conectados. A cada uno una sola vez,
    * aunque lo pueda leer por varios buzones del hilo.
    */
   private void deliver(MinecraftServer server, ServerPlayer author, MailAddress from, MailBook.Posted posted) {
      if (this.quiet) {
         return;
      }

      MailThread thread = posted.thread();
      MailMessage message = posted.message();
      long now = System.currentTimeMillis();
      String recipients = thread.participants.stream().filter(k -> !k.equals(from.key())).map(this::label).collect(Collectors.joining(", "));
      Set<UUID> told = new LinkedHashSet<>();
      if (author != null) {
         told.add(author.getUUID());
         author.sendSystemMessage(Msg.ok("warmod.mail.sent", recipients).append(this.threadButton(thread)));
      }

      for (String key : thread.participants) {
         Optional<MailAddress> address = MailAddress.parse(key);
         if (address.isEmpty()) {
            continue;
         }

         boolean recipient = !key.equals(from.key());
         boolean reached = false;
         for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            if (!this.canUse(online.getUUID(), address.get())) {
               continue;
            }

            reached = true;
            if (told.add(online.getUUID())) {
               online.sendSystemMessage(recipient ? this.highlighted(thread, message, address.get()) : this.sideCopy(thread, message, recipients));
            }
         }

         if (recipient && reached) {
            this.book.markSeen(message, key, now);
         }
      }

      this.book.flush();
   }

   /** Lo que ve un destinatario conectado: resaltado y con los botones para contestar. */
   private Component highlighted(MailThread thread, MailMessage message, MailAddress as) {
      MutableComponent header = Component.literal("✉ ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
         .append(Msg.t("warmod.mail.incoming", this.label(message.from), this.label(as)).withStyle(ChatFormatting.GOLD));
      return Component.empty()
         .append(header)
         .append("\n")
         .append(this.line(message).withStyle(ChatFormatting.WHITE))
         .append("\n")
         .append(this.replyButton(thread, as))
         .append(" ")
         .append(this.threadButton(thread));
   }

   /** Lo que ven los demás del lado que escribe: una copia discreta para saber qué se ha dicho en su nombre. */
   private Component sideCopy(MailThread thread, MailMessage message, String recipients) {
      return Component.literal("✉ ").withStyle(ChatFormatting.GRAY)
         .append(Msg.t("warmod.mail.side_copy", message.authorName, this.label(message.from), recipients, message.text).withStyle(ChatFormatting.GRAY))
         .append(" ")
         .append(this.threadButton(thread));
   }

   private MutableComponent line(MailMessage message) {
      String by = message.from.startsWith(MailAddress.Kind.PLAYER.word() + ":")
         ? message.authorName
         : message.authorName + " (" + this.label(message.from) + ")";
      return Component.literal(by + ": " + message.text);
   }

   /** El comando para contestar en ese hilo como esa dirección. */
   public String replyCommand(MailThread thread, MailAddress as) {
      return as == null || as.kind() == MailAddress.Kind.PLAYER
         ? "/correo responder " + thread.id + " "
         : "/correo como " + as.kind().word() + " " + as.id() + " responder " + thread.id + " ";
   }

   /** El comando para escribir a una dirección, opcionalmente en nombre de otra. */
   public static String writeCommand(MailAddress to, MailAddress as) {
      String prefix = as == null || as.kind() == MailAddress.Kind.PLAYER ? "/correo " : "/correo como " + as.kind().word() + " " + as.id() + " ";
      String target = to == null ? "" : to.kind().word() + " " + (to.kind() == MailAddress.Kind.PLAYER ? "" : to.id() + " ");
      return prefix + "escribir " + target;
   }

   private Component replyButton(MailThread thread, MailAddress as) {
      String command = this.replyCommand(thread, as);
      return Msg.t("warmod.mail.button.reply").withStyle(style -> style.withColor(ChatFormatting.GREEN).withUnderlined(true)
         .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
         .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
   }

   private Component threadButton(MailThread thread) {
      String command = "/correo leer " + thread.id;
      return Msg.t("warmod.mail.button.thread").withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
         .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
   }

   // --- leer -------------------------------------------------------------------------------------

   /** Enseña un hilo entero y lo marca como visto en los buzones del jugador que participan. */
   public void printThread(ServerPlayer viewer, MailThread thread) {
      List<MailAddress> mine = thread.participants.stream()
         .map(MailAddress::parse).flatMap(Optional::stream)
         .filter(a -> this.canUse(viewer.getUUID(), a))
         .toList();
      if (mine.isEmpty() && !viewer.hasPermissions(net.minecraft.commands.Commands.LEVEL_GAMEMASTERS)) {
         viewer.sendSystemMessage(Msg.err("warmod.mail.err.not_found", thread.id));
         return;
      }

      String participants = thread.participants.stream().map(this::label).collect(Collectors.joining(" ↔ "));
      viewer.sendSystemMessage(Msg.t("warmod.mail.thread.header", thread.id, participants).withStyle(ChatFormatting.GOLD));
      long now = System.currentTimeMillis();
      int from = Math.max(0, thread.messages.size() - 20);
      for (MailMessage message : thread.messages.subList(from, thread.messages.size())) {
         boolean unread = mine.stream().anyMatch(a -> !message.from.equals(a.key()) && !message.seen.containsKey(a.key()));
         viewer.sendSystemMessage(Component.literal(ago(message.sentAt, now) + " ").withStyle(ChatFormatting.DARK_GRAY)
            .append(this.line(message).withStyle(unread ? ChatFormatting.WHITE : ChatFormatting.GRAY)));
      }

      if (!mine.isEmpty()) {
         viewer.sendSystemMessage(Component.empty().append(this.replyButton(thread, mine.get(0))));
         for (MailAddress address : mine) {
            this.book.markSeen(thread, address.key(), now);
         }
      }
   }

   /** Los hilos de todos los buzones del jugador, en el chat. */
   public void printInbox(ServerPlayer viewer) {
      List<MailAddress> boxes = this.mailboxesOf(viewer.getUUID());
      Set<String> keys = keys(boxes);
      List<MailThread> threads = this.book.threadsFor(keys);
      if (threads.isEmpty()) {
         viewer.sendSystemMessage(Msg.info("warmod.mail.inbox.empty"));
         return;
      }

      viewer.sendSystemMessage(Msg.t("warmod.mail.inbox.header", String.valueOf(threads.size())).withStyle(ChatFormatting.GOLD));
      long now = System.currentTimeMillis();
      for (MailThread thread : threads.subList(0, Math.min(15, threads.size()))) {
         long unread = keys.stream().filter(thread::involves).mapToLong(thread::unreadCount).sum();
         String who = thread.participants.stream().map(this::label).collect(Collectors.joining(" ↔ "));
         MutableComponent row = Component.literal((unread > 0 ? "● " : "  ") + thread.id + " · " + who + " · " + ago(thread.updatedAt, now))
            .withStyle(unread > 0 ? ChatFormatting.YELLOW : ChatFormatting.GRAY);
         viewer.sendSystemMessage(row.withStyle(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/correo leer " + thread.id))));
      }
   }

   /** Al entrar: cuánto hay sin leer y en qué buzones. No marca nada como visto. */
   public void loginSummary(ServerPlayer player) {
      Map<String, Long> unread = new LinkedHashMap<>();
      for (MailAddress box : this.mailboxesOf(player.getUUID())) {
         long count = this.book.threadsFor(Set.of(box.key())).stream().mapToLong(t -> t.unreadCount(box.key())).sum();
         if (count > 0) {
            unread.put(box.kind() == MailAddress.Kind.PLAYER ? Msg.raw("warmod.mail.personal") : this.label(box), count);
         }
      }

      if (unread.isEmpty()) {
         return;
      }

      long total = unread.values().stream().mapToLong(Long::longValue).sum();
      String detail = unread.entrySet().stream().map(e -> e.getKey() + ": " + e.getValue()).collect(Collectors.joining(", "));
      player.sendSystemMessage(Component.literal("✉ ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
         .append(Msg.t("warmod.mail.login", String.valueOf(total), detail).withStyle(ChatFormatting.GOLD))
         .append(" ")
         .append(Msg.t("warmod.mail.button.open").withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/correo")))));
   }

   // --- chat -------------------------------------------------------------------------------------

   /**
    * Deja el chat abierto con ese texto. Si el cliente no lleva warMod, que no debería pasar, le deja un
    * texto en el chat que al pulsarlo hace lo mismo.
    */
   public static void openChat(ServerPlayer player, String text) {
      if (NetworkRegistry.hasChannel(player.connection, OpenChatPayload.TYPE.id())) {
         PacketDistributor.sendToPlayer(player, new OpenChatPayload(text));
         return;
      }

      player.sendSystemMessage(Msg.t("warmod.mail.chat_fallback", text).withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
         .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, text))));
   }

   // --- mantenimiento ----------------------------------------------------------------------------

   public void sweep() {
      long now = System.currentTimeMillis();
      long seenTtl = (long)(Math.max(0.0, WarMod.config.mailSeenDays) * DAY);
      long maxAge = (long)(Math.max(0.0, WarMod.config.mailMaxAgeDays) * DAY);
      int removed = this.book.sweep(now, seenTtl, maxAge, this::exists);
      if (removed > 0) {
         WarMod.LOGGER.info("Correo: {} mensajes caducados borrados", removed);
      }
   }

   /** Encuentra la dirección que ha escrito un jugador en un comando. */
   public Optional<MailAddress> resolve(MinecraftServer server, MailAddress.Kind kind, String name) {
      return switch (kind) {
         case PLAYER -> {
            ServerPlayer online = server.getPlayerList().getPlayerByName(name);
            if (online != null) {
               yield Optional.of(MailAddress.player(online.getUUID()));
            }

            yield server.getProfileCache() == null
               ? Optional.empty()
               : server.getProfileCache().get(name).map(GameProfile::getId).map(MailAddress::player);
         }
         case NATION -> this.state.zone(name).or(() -> this.state.zones().stream().filter(z -> z.displayName.equalsIgnoreCase(name)).findFirst())
            .map(z -> MailAddress.nation(z.id));
         case FACTION -> this.state.faction(name).or(() -> this.state.factions().stream().filter(f -> f.displayName.equalsIgnoreCase(name)).findFirst())
            .map(f -> MailAddress.faction(f.id));
         case COMPANY -> this.state.companies().resolve(name).map(c -> MailAddress.company(c.id));
      };
   }

   /** «hace 5 min», «hace 3 h», «hace 2 d». */
   public static String ago(long then, long now) {
      long minutes = Math.max(0L, (now - then) / 60_000L);
      if (minutes < 60) {
         return Msg.raw("warmod.mail.ago", minutes + " min");
      }

      long hours = minutes / 60;
      return hours < 48 ? Msg.raw("warmod.mail.ago", hours + " h") : Msg.raw("warmod.mail.ago", (hours / 24) + " d");
   }
}
