package com.warmod.mail;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.warmod.WarMod;
import com.warmod.i18n.Msg;
import com.warmod.menu.MailMenu;
import com.warmod.state.WarState;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /correo}: el buzón de cada uno y el de sus organizaciones.
 *
 * <pre>
 * /correo                                   abre el buzón
 * /correo bandeja                           lo mismo, en el chat
 * /correo leer &lt;hilo&gt;
 * /correo escribir &lt;tipo&gt; &lt;destino&gt; &lt;texto&gt;
 * /correo responder &lt;hilo&gt; &lt;texto&gt;
 * /correo como &lt;tipo&gt; &lt;id&gt; escribir|responder ...   en nombre de una nación, facción o compañía
 * </pre>
 *
 * <p>El tipo va como palabra aparte ({@code nacion castilla}) y no pegado ({@code nacion:castilla})
 * porque los argumentos de una palabra de Brigadier no admiten los dos puntos.
 */
public final class MailCommand {
   private final WarState state;

   public MailCommand(WarState state) {
      this.state = state;
   }

   public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(this.build("correo"));
      dispatcher.register(this.build("mail"));
   }

   private LiteralArgumentBuilder<CommandSourceStack> build(String root) {
      LiteralArgumentBuilder<CommandSourceStack> como = Commands.literal("como");
      for (MailAddress.Kind kind : MailAddress.Kind.values()) {
         if (kind == MailAddress.Kind.PLAYER) {
            continue;
         }

         como.then(Commands.literal(kind.word())
            .then(Commands.argument("remitente", StringArgumentType.word()).suggests(this.ownMailboxes(kind))
               .then(this.writeBranch(ctx -> this.senderFrom(ctx, kind)))
               .then(this.replyBranch(ctx -> this.senderFrom(ctx, kind)))));
      }

      return Commands.literal(root)
         .executes(this::menu)
         .then(Commands.literal("bandeja").executes(ctx -> this.withPlayer(ctx, p -> {
            MailService.get().printInbox(p);
            return 1;
         })))
         .then(Commands.literal("leer").then(Commands.argument("hilo", StringArgumentType.word()).suggests(this.threads())
            .executes(this::read)))
         .then(this.writeBranch(ctx -> Optional.empty()))
         .then(this.replyBranch(ctx -> Optional.empty()))
         .then(como);
   }

   /** {@code escribir <tipo> <destino> <texto>} con el remitente que diga {@code sender}. */
   private ArgumentBuilder<CommandSourceStack, ?> writeBranch(Function<CommandContext<CommandSourceStack>, Optional<MailAddress>> sender) {
      LiteralArgumentBuilder<CommandSourceStack> write = Commands.literal("escribir");
      for (MailAddress.Kind kind : MailAddress.Kind.values()) {
         write.then(Commands.literal(kind.word())
            .then(Commands.argument("destino", StringArgumentType.word()).suggests(this.addressesOf(kind))
               .then(Commands.argument("texto", StringArgumentType.greedyString())
                  .executes(ctx -> this.write(ctx, sender, kind)))));
      }

      return write;
   }

   private ArgumentBuilder<CommandSourceStack, ?> replyBranch(Function<CommandContext<CommandSourceStack>, Optional<MailAddress>> sender) {
      return Commands.literal("responder")
         .then(Commands.argument("hilo", StringArgumentType.word()).suggests(this.threads())
            .then(Commands.argument("texto", StringArgumentType.greedyString())
               .executes(ctx -> this.reply(ctx, sender))));
   }

   private int withPlayer(CommandContext<CommandSourceStack> ctx, Function<ServerPlayer, Integer> action) {
      ServerPlayer player = ctx.getSource().getPlayer();
      if (player == null) {
         ctx.getSource().sendFailure(Msg.err("warmod.err.not_player"));
         return 0;
      }

      return action.apply(player);
   }

   private int menu(CommandContext<CommandSourceStack> ctx) {
      return this.withPlayer(ctx, player -> {
         MailMenu.open(player, MailService.get().mailboxesOf(player.getUUID()), Msg.raw("warmod.mail.menu_title"), null);
         return 1;
      });
   }

   private int read(CommandContext<CommandSourceStack> ctx) {
      return this.withPlayer(ctx, player -> {
         String id = StringArgumentType.getString(ctx, "hilo");
         Optional<MailThread> thread = MailService.get().book().thread(id);
         if (thread.isEmpty()) {
            player.sendSystemMessage(Msg.err("warmod.mail.err.not_found", id));
            return 0;
         }

         MailService.get().printThread(player, thread.get());
         return 1;
      });
   }

   /**
    * El remitente elegido con {@code como}. Si no se encuentra se devuelve tal cual lo escribió, y el
    * envío lo rechaza porque nadie puede usar un buzón que no existe.
    */
   private Optional<MailAddress> senderFrom(CommandContext<CommandSourceStack> ctx, MailAddress.Kind kind) {
      String name = StringArgumentType.getString(ctx, "remitente");
      return MailService.get().resolve(ctx.getSource().getServer(), kind, name).or(() -> Optional.of(new MailAddress(kind, name)));
   }

   private int write(CommandContext<CommandSourceStack> ctx, Function<CommandContext<CommandSourceStack>, Optional<MailAddress>> sender, MailAddress.Kind kind) {
      return this.withPlayer(ctx, player -> {
         MailService mail = MailService.get();
         String name = StringArgumentType.getString(ctx, "destino");
         Optional<MailAddress> to = mail.resolve(ctx.getSource().getServer(), kind, name);
         if (to.isEmpty()) {
            player.sendSystemMessage(Msg.err("warmod.mail.err.unknown_recipient", name));
            return 0;
         }

         MailAddress from = sender.apply(ctx).orElse(MailAddress.player(player.getUUID()));
         return mail.send(player, from, to.get(), StringArgumentType.getString(ctx, "texto")).isPresent() ? 1 : 0;
      });
   }

   private int reply(CommandContext<CommandSourceStack> ctx, Function<CommandContext<CommandSourceStack>, Optional<MailAddress>> sender) {
      return this.withPlayer(ctx, player -> {
         MailService mail = MailService.get();
         String id = StringArgumentType.getString(ctx, "hilo");
         Optional<MailThread> thread = mail.book().thread(id);
         if (thread.isEmpty()) {
            player.sendSystemMessage(Msg.err("warmod.mail.err.not_found", id));
            return 0;
         }

         MailAddress from = sender.apply(ctx).orElse(null);
         return mail.reply(player, thread.get(), from, StringArgumentType.getString(ctx, "texto")).isPresent() ? 1 : 0;
      });
   }

   // --- sugerencias ------------------------------------------------------------------------------

   private SuggestionProvider<CommandSourceStack> addressesOf(MailAddress.Kind kind) {
      return (ctx, builder) -> SharedSuggestionProvider.suggest(this.namesOf(ctx.getSource(), kind), builder);
   }

   private Stream<String> namesOf(CommandSourceStack source, MailAddress.Kind kind) {
      return switch (kind) {
         case PLAYER -> source.getOnlinePlayerNames().stream();
         case NATION -> this.state.zones().stream().map(z -> z.id);
         case FACTION -> this.state.factions().stream().map(f -> f.id);
         case COMPANY -> this.state.companies().all().stream().map(c -> c.id);
      };
   }

   /** Solo los buzones de ese tipo que el jugador puede usar. */
   private SuggestionProvider<CommandSourceStack> ownMailboxes(MailAddress.Kind kind) {
      return (ctx, builder) -> {
         ServerPlayer player = ctx.getSource().getPlayer();
         List<String> ids = player == null ? List.of() : MailService.get().mailboxesOf(player.getUUID()).stream()
            .filter(a -> a.kind() == kind).map(MailAddress::id).toList();
         return SharedSuggestionProvider.suggest(ids, builder);
      };
   }

   private SuggestionProvider<CommandSourceStack> threads() {
      return (ctx, builder) -> {
         ServerPlayer player = ctx.getSource().getPlayer();
         if (player == null || WarMod.state() == null) {
            return builder.buildFuture();
         }

         MailService mail = MailService.get();
         List<String> ids = mail.book().threadsFor(MailService.keys(mail.mailboxesOf(player.getUUID()))).stream().map(t -> t.id).toList();
         return SharedSuggestionProvider.suggest(ids, builder);
      };
   }
}
