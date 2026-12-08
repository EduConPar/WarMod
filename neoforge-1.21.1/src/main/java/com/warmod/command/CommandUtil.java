package com.warmod.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import com.mojang.authlib.GameProfile;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.ChatFormatting;

final class CommandUtil {
   private CommandUtil() {
   }

   static Optional<String> optionalString(CommandContext<CommandSourceStack> ctx, String name) {
      try {
         return Optional.of(StringArgumentType.getString(ctx, name));
      } catch (IllegalArgumentException var3) {
         return Optional.empty();
      }
   }

   static Optional<Zone> targetZone(CommandContext<CommandSourceStack> ctx, WarState state, String argName) {
      CommandSourceStack source = (CommandSourceStack)ctx.getSource();
      Optional<String> arg = optionalString(ctx, argName);
      if (arg.isPresent()) {
         Optional<Zone> zone = state.resolveZone(arg.get());
         if (zone.isEmpty()) {
            source.sendFailure(Msg.err("warmod.err.no_zone", arg.get()));
         }

         return zone;
      } else {
         ServerPlayer player = source.getPlayer();
         if (player == null) {
            source.sendFailure(Msg.err("warmod.err.specify_zone"));
            return Optional.empty();
         } else {
            List<Zone> led = state.zonesLedBy(player.getUUID());
            if (led.size() == 1) {
               return Optional.of(led.get(0));
            } else {
               source.sendFailure(Msg.err(led.isEmpty() ? "warmod.err.lead_none" : "warmod.err.specify_zone"));
               return Optional.empty();
            }
         }
      }
   }

   static Optional<Zone> governedZone(CommandContext<CommandSourceStack> ctx, WarState state, String argName) {
      Optional<Zone> zone = targetZone(ctx, state, argName);
      if (zone.isEmpty()) {
         return zone;
      } else {
         CommandSourceStack source = (CommandSourceStack)ctx.getSource();
         if (Perms.isAdmin(source)) {
            return zone;
         } else {
            ServerPlayer player = source.getPlayer();
            if (player != null && state.canGovern(player.getUUID(), zone.get())) {
               return zone;
            } else if (zone.get().isAbandoned()) {
               // Decirle «no eres el líder» a quien sí figura como líder de una zona abandonada sería
               // engañarle: el problema no es quién es, es que ahí ya no se manda.
               source.sendFailure(Msg.err("warmod.err.abandoned", zone.get().displayName));
               return Optional.empty();
            } else {
               source.sendFailure(Msg.err("warmod.err.not_leader", zone.get().displayName));
               return Optional.empty();
            }
         }
      }
   }

   static Optional<ServerPlayer> requirePlayer(CommandSourceStack source) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(Msg.err("warmod.err.not_player"));
      }

      return Optional.ofNullable(player);
   }

   static Optional<GameProfile> singleProfile(CommandSourceStack source, Collection<GameProfile> profiles) {
      if (profiles.size() != 1) {
         source.sendFailure(Msg.err("warmod.err.one_player"));
         return Optional.empty();
      } else {
         return Optional.of(profiles.iterator().next());
      }
   }

   static UUID idOf(GameProfile profile) {
      return profile.getId();
   }

   static String nameOf(GameProfile profile) {
      return profile.getName();
   }

   static String nameOf(MinecraftServer server, UUID id) {
      ServerPlayer online = server.getPlayerList().getPlayer(id);
      return online != null
         ? online.getGameProfile().getName()
         : server.getProfileCache().get(id).<String>map(GameProfile::getName).orElse(id.toString().substring(0, 8));
   }

   static void notifyPlayer(MinecraftServer server, UUID id, Component message) {
      ServerPlayer player = server.getPlayerList().getPlayer(id);
      if (player != null) {
         player.sendSystemMessage(message);
      }
   }

   static void notifyPlayers(MinecraftServer server, Collection<UUID> ids, Component message) {
      for (UUID id : ids) {
         notifyPlayer(server, id, message);
      }
   }

   static void success(CommandSourceStack source, Component message) {
      source.sendSuccess(() -> message, false);
   }

   static Component acceptDeclineButtons(String acceptCommand, String declineCommand) {
      return Component.empty()
         .append(
            Msg.t("warmod.button.accept").withStyle(style -> style.withColor(ChatFormatting.GREEN).withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, acceptCommand)))
         )
         .append(Component.literal(" "))
         .append(
            Msg.t("warmod.button.decline").withStyle(style -> style.withColor(ChatFormatting.RED).withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, declineCommand)))
         );
   }
}
