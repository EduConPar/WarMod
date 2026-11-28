package com.warmod.party;

import com.mojang.authlib.GameProfile;
import com.warmod.WarMod;
import com.warmod.i18n.Msg;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * Las parties en marcha: los comandos, los avisos, el guardado y todo lo que cuelga de estar en una
 * —no hacerse daño, la barra de localización y el grupo de voz—.
 *
 * <p>El grupo de voz solo se toca en dos momentos, como se pidió: al fundar la party (se crea y entra
 * el líder, salvo que ya estuviera en otro grupo) y al aceptar una invitación (entra el nuevo, si el
 * grupo sigue existiendo y él no está en otro). Si la gente se sale del grupo o se va a otro, SVC lo
 * borra al quedarse vacío y la party ya no vuelve a meter a nadie. Los grupos no sobreviven a un
 * reinicio, así que tampoco se guardan.
 */
public final class PartyService {
   private static final PartyService INSTANCE = new PartyService();
   /** Cada cuántos ticks se manda la barra de localización: cuatro veces por segundo va suave de sobra. */
   private static final int LOCATOR_TICKS = 5;

   private final PartyBook book = new PartyBook();
   private PartyStore store;
   private MinecraftServer server;
   /** Party → su grupo de Simple Voice Chat, mientras exista. */
   private final Map<UUID, UUID> voiceGroups = new HashMap<>();
   /** Quién tiene ahora mismo puntos en la barra: cuando deje de tenerlos hay que mandarle la lista vacía. */
   private Set<UUID> showing = new HashSet<>();
   private boolean voiceBroken;

   private PartyService() {
   }

   public static PartyService get() {
      return INSTANCE;
   }

   public PartyBook book() {
      return this.book;
   }

   // --- ciclo de vida ----------------------------------------------------------------------------

   public void onServerStarted(MinecraftServer server, Path file) {
      this.server = server;
      this.store = new PartyStore(file);
      this.store.load(this.book);
      this.voiceGroups.clear();
      this.showing.clear();
      WarMod.LOGGER.info("Cargadas {} parties", this.book.all().size());
   }

   public void onServerStopping() {
      this.save();
      this.server = null;
   }

   private void save() {
      if (this.store != null) {
         this.store.save(this.book);
      }
   }

   public void tick(MinecraftServer server) {
      if (server.getTickCount() % LOCATOR_TICKS == 0) {
         this.sendLocators(server);
      }

      if (server.getTickCount() % 1200 == 0) {
         this.book.sweep(System.currentTimeMillis());
      }
   }

   public void onLogout(ServerPlayer player) {
      this.showing.remove(player.getUUID());
   }

   public void onLogin(ServerPlayer player) {
      this.book.partyOf(player.getUUID()).ifPresent(party -> player.sendSystemMessage(
         Msg.info("warmod.party.login", this.nameOf(party.leader), party.size(), PartyBook.MAX_MEMBERS)
      ));
   }

   // --- el líder ---------------------------------------------------------------------------------

   public int create(ServerPlayer leader) {
      PartyBook.Outcome outcome = this.book.create(leader.getUUID(), System.currentTimeMillis());
      if (outcome != PartyBook.Outcome.OK) {
         leader.sendSystemMessage(this.error(outcome, null));
         return 0;
      }

      Party party = this.book.partyOf(leader.getUUID()).orElseThrow();
      this.save();
      this.onCreated(party, leader);
      leader.sendSystemMessage(Msg.ok("warmod.party.created", PartyBook.MAX_MEMBERS));
      return 1;
   }

   public int invite(ServerPlayer leader, ServerPlayer target) {
      // Invitar sin party la funda: es lo que quiere quien invita, y ahorra un paso.
      if (this.book.partyOf(leader.getUUID()).isEmpty() && this.create(leader) == 0) {
         return 0;
      }

      PartyBook.Outcome outcome = this.book.invite(leader.getUUID(), target.getUUID(), System.currentTimeMillis());
      if (outcome != PartyBook.Outcome.OK) {
         leader.sendSystemMessage(this.error(outcome, name(target)));
         return 0;
      }

      String leaderName = name(leader);
      leader.sendSystemMessage(Msg.ok("warmod.party.invite.sent", name(target), PartyBook.INVITE_MILLIS / 60000));
      target.sendSystemMessage(Msg.t("warmod.party.invite.received", leaderName).withStyle(ChatFormatting.GOLD)
         .append(Component.literal(" "))
         .append(buttons("/party aceptar " + leaderName, "/party rechazar " + leaderName)));
      return 1;
   }

   public int kick(ServerPlayer leader, String targetName) {
      Optional<Party> party = this.book.partyOf(leader.getUUID());
      Optional<UUID> target = party.flatMap(p -> this.memberNamed(p, targetName));
      PartyBook.Outcome outcome = party.isEmpty()
         ? PartyBook.Outcome.NOT_IN_PARTY
         : target.isEmpty() ? (party.get().isLeader(leader.getUUID()) ? PartyBook.Outcome.NOT_MEMBER : PartyBook.Outcome.NOT_LEADER)
         : this.book.kick(leader.getUUID(), target.get());
      if (outcome != PartyBook.Outcome.OK) {
         leader.sendSystemMessage(this.error(outcome, targetName));
         return 0;
      }

      this.save();
      String name = this.nameOf(target.get());
      this.voice(party.get(), group -> com.warmod.compat.VoiceChatCompat.leaveIfIn(group, target.get()));
      this.notify(target.get(), Msg.err("warmod.party.kicked.you", name(leader)));
      this.broadcast(party.get(), Msg.info("warmod.party.kicked", name));
      return 1;
   }

   public int disband(ServerPlayer leader) {
      Optional<Party> own = this.book.partyOf(leader.getUUID());
      if (own.isEmpty() || !own.get().isLeader(leader.getUUID())) {
         leader.sendSystemMessage(this.error(own.isEmpty() ? PartyBook.Outcome.NOT_IN_PARTY : PartyBook.Outcome.NOT_LEADER, null));
         return 0;
      }

      List<UUID> members = List.copyOf(own.get().members);
      this.book.disband(leader.getUUID());
      this.save();
      UUID group = this.voiceGroups.remove(own.get().id);
      if (group != null) {
         this.safeVoice(() -> com.warmod.compat.VoiceChatCompat.remove(group));
      }

      Component message = Msg.info("warmod.party.disbanded", name(leader));
      members.forEach(member -> this.notify(member, message));
      return 1;
   }

   /** La lista de miembros con quién está conectado. Solo la ve el líder. */
   public int list(ServerPlayer leader) {
      Optional<Party> own = this.book.partyOf(leader.getUUID());
      if (own.isEmpty() || !own.get().isLeader(leader.getUUID())) {
         leader.sendSystemMessage(this.error(own.isEmpty() ? PartyBook.Outcome.NOT_IN_PARTY : PartyBook.Outcome.NOT_LEADER, null));
         return 0;
      }

      Party party = own.get();
      leader.sendSystemMessage(Msg.t("warmod.party.list.header", party.size(), PartyBook.MAX_MEMBERS).withStyle(ChatFormatting.GOLD));
      for (UUID member : party.members) {
         boolean online = this.server.getPlayerList().getPlayer(member) != null;
         MutableComponent line = Component.literal(" ● ").withStyle(online ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY)
            .append(Component.literal(this.nameOf(member)).withStyle(ChatFormatting.WHITE));
         if (party.isLeader(member)) {
            line.append(Msg.t("warmod.party.list.leader").withStyle(ChatFormatting.GOLD));
         }

         line.append(Msg.t(online ? "warmod.party.list.online" : "warmod.party.list.offline")
            .withStyle(online ? ChatFormatting.GREEN : ChatFormatting.GRAY));
         leader.sendSystemMessage(line);
      }

      int pending = (int)this.onlineInvitees(party).count();
      if (pending > 0) {
         leader.sendSystemMessage(Msg.info("warmod.party.list.pending", pending));
      }

      return 1;
   }

   private java.util.stream.Stream<UUID> onlineInvitees(Party party) {
      long now = System.currentTimeMillis();
      return this.server.getPlayerList().getPlayers().stream()
         .map(Player::getUUID)
         .filter(id -> this.book.invitesFor(id, now).stream().anyMatch(p -> p.id.equals(party.id)));
   }

   // --- los demás --------------------------------------------------------------------------------

   public int accept(ServerPlayer player, String leaderName) {
      Optional<Party> chosen = this.pickInvite(player, leaderName);
      if (chosen.isEmpty()) {
         return 0;
      }

      Party party = chosen.get();
      PartyBook.Outcome outcome = this.book.accept(player.getUUID(), party.id, System.currentTimeMillis());
      if (outcome != PartyBook.Outcome.OK) {
         player.sendSystemMessage(this.error(outcome, null));
         return 0;
      }

      this.save();
      this.voice(party, group -> com.warmod.compat.VoiceChatCompat.joinIfFree(group, player.getUUID()));
      this.broadcast(party, Msg.ok("warmod.party.joined", name(player), party.size(), PartyBook.MAX_MEMBERS));
      return 1;
   }

   public int decline(ServerPlayer player, String leaderName) {
      Optional<Party> chosen = this.pickInvite(player, leaderName);
      if (chosen.isEmpty()) {
         return 0;
      }

      this.book.decline(player.getUUID(), chosen.get().id);
      player.sendSystemMessage(Msg.info("warmod.party.declined.you", this.nameOf(chosen.get().leader)));
      this.notify(chosen.get().leader, Msg.info("warmod.party.declined", name(player)));
      return 1;
   }

   public int leave(ServerPlayer player) {
      Optional<Party> party = this.book.partyOf(player.getUUID());
      PartyBook.Outcome outcome = this.book.leave(player.getUUID());
      if (outcome != PartyBook.Outcome.OK) {
         player.sendSystemMessage(this.error(outcome, null));
         return 0;
      }

      this.save();
      this.voice(party.get(), group -> com.warmod.compat.VoiceChatCompat.leaveIfIn(group, player.getUUID()));
      player.sendSystemMessage(Msg.info("warmod.party.left.you"));
      this.broadcast(party.get(), Msg.info("warmod.party.left", name(player)));
      return 1;
   }

   /** La invitación a la que se refiere: la del líder nombrado o, si no se nombra, la única que haya. */
   private Optional<Party> pickInvite(ServerPlayer player, String leaderName) {
      List<Party> invites = this.book.invitesFor(player.getUUID(), System.currentTimeMillis());
      if (leaderName != null) {
         Optional<Party> named = invites.stream().filter(p -> this.nameOf(p.leader).equalsIgnoreCase(leaderName)).findFirst();
         if (named.isEmpty()) {
            player.sendSystemMessage(Msg.err("warmod.party.err.no_invite_from", leaderName));
         }

         return named;
      }

      if (invites.size() == 1) {
         return Optional.of(invites.get(0));
      }

      if (invites.isEmpty()) {
         player.sendSystemMessage(this.error(PartyBook.Outcome.NO_INVITE, null));
      } else {
         String leaders = invites.stream().map(p -> this.nameOf(p.leader)).collect(Collectors.joining(", "));
         player.sendSystemMessage(Msg.err("warmod.party.err.which_invite", leaders));
      }

      return Optional.empty();
   }

   /** Los líderes que tienen invitado a este jugador, para autocompletar. */
   public List<String> invitingLeaders(UUID player) {
      return this.book.invitesFor(player, System.currentTimeMillis()).stream().map(p -> this.nameOf(p.leader)).toList();
   }

   /** Los miembros de la party que lidera, sin él, para autocompletar la expulsión. */
   public List<String> kickableNames(UUID leader) {
      return this.book.partyOf(leader)
         .filter(p -> p.isLeader(leader))
         .map(p -> p.members.stream().filter(m -> !m.equals(leader)).map(this::nameOf).toList())
         .orElse(List.of());
   }

   private Optional<UUID> memberNamed(Party party, String name) {
      return party.members.stream().filter(m -> this.nameOf(m).equalsIgnoreCase(name)).findFirst();
   }

   // --- lo que da estar en una party ---------------------------------------------------------------

   /** Nadie de la party se hace daño entre sí: ni a golpes, ni con flechas, ni con pociones. */
   public void onIncomingDamage(LivingIncomingDamageEvent event) {
      if (event.getEntity() instanceof ServerPlayer target
         && event.getSource().getEntity() instanceof Player attacker
         && attacker != target
         && this.book.sameParty(target.getUUID(), attacker.getUUID())) {
         event.setCanceled(true);
      }
   }

   /**
    * A cada miembro conectado, dónde están los demás de su dimensión. A quien se queda sin nadie (se
    * ha ido de la party, o sus compañeros se han desconectado o cambiado de dimensión) se le manda una
    * lista vacía una vez, para que su barra vuelva a ser la de experiencia.
    */
   private void sendLocators(MinecraftServer server) {
      Set<UUID> nowShowing = new HashSet<>();
      for (Party party : this.book.all()) {
         List<ServerPlayer> online = new ArrayList<>();
         for (UUID member : party.members) {
            ServerPlayer player = server.getPlayerList().getPlayer(member);
            if (player != null) {
               online.add(player);
            }
         }

         if (online.size() < 2) {
            continue;
         }

         for (ServerPlayer viewer : online) {
            List<PartyLocatorPayload.Point> points = new ArrayList<>();
            for (ServerPlayer other : online) {
               if (other != viewer && other.level() == viewer.level() && !other.isSpectator()) {
                  Vec3 eye = other.getEyePosition();
                  points.add(new PartyLocatorPayload.Point(other.getUUID(), eye.x, eye.y, eye.z));
               }
            }

            if (!points.isEmpty() && canReceive(viewer)) {
               PacketDistributor.sendToPlayer(viewer, new PartyLocatorPayload(points));
               nowShowing.add(viewer.getUUID());
            }
         }
      }

      for (UUID stale : this.showing) {
         ServerPlayer player = nowShowing.contains(stale) ? null : server.getPlayerList().getPlayer(stale);
         if (player != null && canReceive(player)) {
            PacketDistributor.sendToPlayer(player, new PartyLocatorPayload(List.of()));
         }
      }

      this.showing = nowShowing;
   }

   private static boolean canReceive(ServerPlayer player) {
      return NetworkRegistry.hasChannel(player.connection, PartyLocatorPayload.TYPE.id());
   }

   private void onCreated(Party party, ServerPlayer leader) {
      if (!WarMod.voiceChatLoaded) {
         return;
      }

      this.safeVoice(() -> {
         UUID group = com.warmod.compat.VoiceChatCompat.createGroup(leader.getUUID(), "Party " + name(leader));
         if (group != null) {
            this.voiceGroups.put(party.id, group);
         }
      });
   }

   /** Hace algo con el grupo de voz de la party, si sigue teniendo uno. Si SVC lo ha borrado, se olvida. */
   private void voice(Party party, java.util.function.Consumer<UUID> action) {
      UUID group = this.voiceGroups.get(party.id);
      if (group == null || !WarMod.voiceChatLoaded) {
         return;
      }

      this.safeVoice(() -> {
         if (com.warmod.compat.VoiceChatCompat.exists(group)) {
            action.accept(group);
         } else {
            this.voiceGroups.remove(party.id);
         }
      });
   }

   /** Un fallo de Simple Voice Chat no debe tumbar un comando de party: se apunta una vez y se sigue. */
   private void safeVoice(Runnable action) {
      try {
         action.run();
      } catch (Throwable t) {
         if (!this.voiceBroken) {
            this.voiceBroken = true;
            WarMod.LOGGER.error("Fallo con Simple Voice Chat; las parties siguen, pero sin grupo de voz", t);
         }
      }
   }

   // --- avisos -----------------------------------------------------------------------------------

   private Component error(PartyBook.Outcome outcome, String name) {
      return switch (outcome) {
         case ALREADY_IN_PARTY -> Msg.err("warmod.party.err.already_in_party");
         case NOT_IN_PARTY -> Msg.err("warmod.party.err.not_in_party");
         case NOT_LEADER -> Msg.err("warmod.party.err.not_leader");
         case LEADER_CANNOT_LEAVE -> Msg.err("warmod.party.err.leader_cannot_leave");
         case SELF -> Msg.err("warmod.party.err.self");
         case TARGET_IN_PARTY -> Msg.err("warmod.party.err.target_in_party", name);
         case NOT_MEMBER -> Msg.err("warmod.party.err.not_member", name);
         case FULL -> Msg.err("warmod.party.err.full", PartyBook.MAX_MEMBERS);
         case ALREADY_INVITED -> Msg.err("warmod.party.err.already_invited", name);
         case NO_INVITE -> Msg.err("warmod.party.err.no_invite");
         case OK -> Component.empty();
      };
   }

   private void broadcast(Party party, Component message) {
      party.members.forEach(member -> this.notify(member, message));
   }

   private void notify(UUID player, Component message) {
      ServerPlayer online = this.server == null ? null : this.server.getPlayerList().getPlayer(player);
      if (online != null) {
         online.sendSystemMessage(message);
      }
   }

   private static Component buttons(String acceptCommand, String declineCommand) {
      return Component.empty()
         .append(Msg.t("warmod.button.accept").withStyle(style -> style.withColor(ChatFormatting.GREEN).withUnderlined(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, acceptCommand))))
         .append(Component.literal(" "))
         .append(Msg.t("warmod.button.decline").withStyle(style -> style.withColor(ChatFormatting.RED).withUnderlined(true)
            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, declineCommand))));
   }

   private static String name(ServerPlayer player) {
      return player.getGameProfile().getName();
   }

   private String nameOf(UUID id) {
      if (this.server == null) {
         return id.toString().substring(0, 8);
      }

      ServerPlayer online = this.server.getPlayerList().getPlayer(id);
      return online != null
         ? name(online)
         : this.server.getProfileCache().get(id).map(GameProfile::getName).orElse(id.toString().substring(0, 8));
   }
}
