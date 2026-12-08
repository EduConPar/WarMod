package com.warmod.fancymenu;

import com.warmod.i18n.Msg;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.warmod.WarMod;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Deja cualquier menú de servidor —de warMod o de otro mod— listo para que lo sustituya una pantalla
 * de FancyMenu, sin tocar su lógica.
 *
 * <p>Funciona así: la config {@code fancyMenuScreens} dice qué pantalla va con cada clave de menú (ver
 * {@link MenuKeys}). Mientras uno de esos menús esté abierto, a su cliente le llega lo que hay en cada
 * casilla y la orden de abrir la pantalla encima; los botones de la pantalla mandan
 * {@code /pantalla clic <casilla>}, que hace lo mismo que el clic en el cofre. Cuando el menú cambia de
 * página o de contenido se vuelve a mandar, y si la página nueva no tiene pantalla, el cliente vuelve
 * al cofre.
 *
 * <p>Los menús que no tienen pantalla configurada no mandan nada.
 */
public final class MenuMirror {
   /**
    * Clave de {@code custom_data} con la que un objeto da a la pantalla un texto propio en vez de su
    * descripción: por ejemplo, sin partir en líneas, para que la pantalla lo parta a su ancho.
    */
   public static final String SCREEN_TEXT = "warmod_pantalla_texto";
   /**
    * Clave de {@code custom_data} con el nombre de una variable de FancyMenu: el cliente le da el nombre
    * del objeto como valor cuando cambia, para que un cuadro de texto o la rueda de color empiecen con
    * lo que hay (el nombre de la compañía, su color…).
    */
   public static final String VARIABLE = "warmod_variable";
   /**
    * En vez del nombre de una pantalla de FancyMenu: el libro de la compañía que pinta el propio cliente
    * de warMod. Va con las páginas del libro, con los contratos de una compañía y con su almacén.
    */
   public static final String NATIVE_BOOK = "warmod:libro";
   private static final Set<UUID> DIRTY = new HashSet<>();
   private static final Set<UUID> SHOW_KEYS = new HashSet<>();
   private static final Map<UUID, String> LAST_KEY = new HashMap<>();
   private static final Map<UUID, String> LAST_GUI = new HashMap<>();
   /** Pantallas de prueba de cada jugador ({@code /pantalla probar}): solo para él y hasta que sale. */
   private static final Map<UUID, Map<String, String>> TRIALS = new HashMap<>();

   private MenuMirror() {
   }

   public static void init(IEventBus gameBus) {
      gameBus.addListener(PlayerContainerEvent.Open.class, event -> {
         if (event.getEntity() instanceof ServerPlayer player) {
            AbstractContainerMenu menu = event.getContainer();
            menu.addSlotListener(new ContainerListener() {
               @Override
               public void slotChanged(AbstractContainerMenu changed, int slot, ItemStack stack) {
                  DIRTY.add(player.getUUID());
               }

               @Override
               public void dataChanged(AbstractContainerMenu changed, int index, int value) {
               }
            });
            // Ya, sin esperar al final del tick: así el aviso sale pegado al paquete que abre el cofre, el
            // cliente procesa los dos en la misma tanda y el cofre no llega a dibujarse ni un fotograma.
            sync(player);
         }
      });
      gameBus.addListener(PlayerContainerEvent.Close.class, event -> {
         LAST_KEY.remove(event.getEntity().getUUID());
         LAST_GUI.remove(event.getEntity().getUUID());
      });
      gameBus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
         UUID id = event.getEntity().getUUID();
         DIRTY.remove(id);
         SHOW_KEYS.remove(id);
         LAST_KEY.remove(id);
         LAST_GUI.remove(id);
         TRIALS.remove(id);
         com.warmod.menu.DemoMenu.forget(id);
      });
      gameBus.addListener(ServerTickEvent.Post.class, event -> flush(event.getServer()));
   }

   /** La pantalla de FancyMenu que va con esa clave para ese jugador: la de prueba si tiene, o la de la config. */
   public static String guiFor(ServerPlayer player, String key) {
      Map<String, String> trials = TRIALS.get(player.getUUID());
      String trial = trials == null ? "" : match(trials, key);
      if (!trial.isEmpty()) {
         return trial;
      }

      return key.startsWith(com.warmod.menu.CompanyBook.KEY_PREFIX) && nativeBook(player) ? NATIVE_BOOK : guiFor(key);
   }

   /** Lo mismo para un menú abierto: los contratos y el almacén de una compañía también son del libro. */
   public static String guiFor(ServerPlayer player, AbstractContainerMenu menu) {
      String key = MenuKeys.of(menu);
      String gui = guiFor(player, key);
      boolean ofBook = menu instanceof com.warmod.company.NexusStorageMenu
         || menu instanceof com.warmod.menu.ContractsMenu
         || menu instanceof com.warmod.menu.OfferMenu
         || menu instanceof com.warmod.menu.TextPrompt prompt && prompt.inBook()
         || ofNationBook(menu, key);
      if (ofBook && nativeBook(player) && (gui.isEmpty() || gui.equals(guiFor(key)))) {
         return NATIVE_BOOK;
      }

      return gui;
   }

   /**
    * ¿Es un menú del libro de la nación? Sus pantallas de siempre, las guerras, los mercenarios y el
    * correo. La de protección no: tiene casillas donde se sueltan objetos y sigue siendo un cofre.
    */
   private static boolean ofNationBook(AbstractContainerMenu menu, String key) {
      if (menu instanceof com.warmod.menu.NationMenu) {
         return key.startsWith("warmod:nacion/");
      }

      return menu instanceof com.warmod.menu.WarMenu || menu instanceof com.warmod.menu.MercenariesMenu || menu instanceof com.warmod.menu.MailMenu;
   }

   /** Le pone al objeto un dato para la pantalla del cliente. */
   public static ItemStack withData(ItemStack stack, String key, String value) {
      net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(key, value));
      return stack;
   }

   /** ¿Tiene ese jugador abierto ahora mismo un menú que su cliente pinta como libro? */
   public static boolean inNativeBook(ServerPlayer player) {
      return NATIVE_BOOK.equals(LAST_GUI.get(player.getUUID()));
   }

   /** ¿Pinta el cliente de ese jugador el libro por sí mismo? */
   private static boolean nativeBook(ServerPlayer player) {
      return WarMod.config.nativeBook && net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(player.connection, NativeBookPayload.TYPE.id());
   }

   /** La pantalla de FancyMenu que va con esa clave en la config: exacta, o la de un prefijo acabado en {@code *}. */
   public static String guiFor(String key) {
      return match(WarMod.config.fancyMenuScreens, key);
   }

   private static String match(Map<String, String> screens, String key) {
      if (screens == null || screens.isEmpty()) {
         return "";
      }

      String exact = screens.get(key);
      if (exact != null) {
         return exact.trim();
      }

      String best = "";
      int bestLength = -1;
      for (Map.Entry<String, String> entry : screens.entrySet()) {
         String pattern = entry.getKey();
         if (pattern.endsWith("*") && key.startsWith(pattern.substring(0, pattern.length() - 1)) && pattern.length() > bestLength) {
            best = entry.getValue().trim();
            bestLength = pattern.length();
         }
      }

      return best;
   }

   private static void flush(MinecraftServer server) {
      if (DIRTY.isEmpty()) {
         return;
      }

      for (UUID id : List.copyOf(DIRTY)) {
         ServerPlayer player = server.getPlayerList().getPlayer(id);
         if (player != null) {
            sync(player);
         }
      }

      DIRTY.clear();
   }

   private static void sync(ServerPlayer player) {
      AbstractContainerMenu menu = player.containerMenu;
      if (menu == player.inventoryMenu) {
         return;
      }

      UUID id = player.getUUID();
      String key = MenuKeys.of(menu);
      if (SHOW_KEYS.contains(id) && !key.equals(LAST_KEY.get(id))) {
         player.displayClientMessage(Component.literal(Msg.raw("warmod.ui.menu_mirror.1") + key), true);
      }

      LAST_KEY.put(id, key);
      String gui = guiFor(player, menu);
      String lastGui = LAST_GUI.getOrDefault(id, "");
      // Sin pantalla ni antes ni ahora no hay nada que contarle al cliente.
      if (gui.isEmpty() && lastGui.isEmpty()) {
         return;
      }

      LAST_GUI.put(id, gui);
      if (!net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(player.connection, MenuMirrorPayload.TYPE.id())) {
         return;
      }

      net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(
         player, new MenuMirrorPayload(menu.containerId, key, gui, gui.isEmpty() ? List.of() : slots(player, menu))
      );
   }

   private static List<MenuMirrorPayload.SlotView> slots(ServerPlayer player, AbstractContainerMenu menu) {
      List<MenuMirrorPayload.SlotView> out = new ArrayList<>();
      NonNullList<Slot> slots = menu.slots;
      for (int i = 0; i < slots.size(); i++) {
         Slot slot = slots.get(i);
         ItemStack stack = slot.getItem();
         if (slot.container == player.getInventory() || stack.isEmpty()) {
            continue;
         }

         ItemLore lore = stack.get(DataComponents.LORE);
         StringBuilder lines = new StringBuilder();
         String own = screenText(stack);
         if (own != null) {
            lines.append(own);
         } else if (lore != null) {
            for (Component line : lore.lines()) {
               if (!lines.isEmpty()) {
                  lines.append('\n');
               }

               lines.append(line.getString());
            }
         }

         out.add(new MenuMirrorPayload.SlotView(
            i, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), stack.getHoverName().getString(), lines.toString()
         ));
      }

      return out;
   }

   /** Le pone a un objeto el texto que verá la pantalla en vez de su descripción. */
   public static ItemStack withScreenText(ItemStack stack, String text) {
      net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(SCREEN_TEXT, text));
      return stack;
   }

   private static String screenText(ItemStack stack) {
      net.minecraft.world.item.component.CustomData data = stack.get(DataComponents.CUSTOM_DATA);
      if (data == null) {
         return null;
      }

      net.minecraft.nbt.CompoundTag tag = data.copyTag();
      return tag.contains(SCREEN_TEXT, net.minecraft.nbt.Tag.TAG_STRING) ? tag.getString(SCREEN_TEXT) : null;
   }

   // --- /pantalla ------------------------------------------------------------------------------------

   /**
    * {@code /pantalla} — lo que usan los botones de las pantallas de FancyMenu.
    *
    * <p>{@code clic} y {@code texto} solo valen con un menú que tenga pantalla configurada: hacen lo
    * mismo que un clic en el cofre, pero sin las comprobaciones del paquete de clic —un espectador, por
    * ejemplo, no puede clicar—, así que no se pueden dejar abiertos para cualquier cofre.
    */
   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         Commands.literal("pantalla")
            .then(
               Commands.literal("clic")
                  .then(
                     Commands.argument("casilla", IntegerArgumentType.integer(0))
                        .executes(ctx -> click(ctx, "izquierdo"))
                        .then(
                           Commands.argument("boton", StringArgumentType.word())
                              .suggests((ctx, builder) -> {
                                 builder.suggest("izquierdo");
                                 builder.suggest("derecho");
                                 builder.suggest("shift");
                                 builder.suggest("shift_derecho");
                                 return builder.buildFuture();
                              })
                              .executes(ctx -> click(ctx, StringArgumentType.getString(ctx, "boton")))
                        )
                  )
            )
            .then(Commands.literal("cancelar").executes(MenuMirror::cancel))
            .then(
               Commands.literal("texto")
                  .then(Commands.argument("texto", StringArgumentType.greedyString()).executes(MenuMirror::text))
            )
            .then(
               Commands.literal("buscar")
                  .executes(ctx -> search(ctx, ""))
                  .then(Commands.argument("texto", StringArgumentType.greedyString())
                     .executes(ctx -> search(ctx, StringArgumentType.getString(ctx, "texto"))))
            )
            .then(Commands.literal("libro")
               .then(Commands.argument("pestana", StringArgumentType.word()).executes(MenuMirror::book)))
            .then(Commands.literal("cerrar").executes(ctx -> {
               ServerPlayer player = ctx.getSource().getPlayer();
               if (player != null) {
                  player.closeContainer();
               }

               return 1;
            }))
            .then(Commands.literal("probar").requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
               .then(Commands.literal("quitar").executes(ctx -> {
                  ServerPlayer player = ctx.getSource().getPlayer();
                  if (player != null) {
                     TRIALS.remove(player.getUUID());
                  }

                  ctx.getSource().sendSuccess(() -> Component.literal(Msg.raw("warmod.ui.menu_mirror.2")), false);
                  return 1;
               }))
               .then(Commands.argument("gui", StringArgumentType.word())
                  .then(Commands.argument("clave", StringArgumentType.greedyString()).executes(MenuMirror::trial))))
            .then(Commands.literal("ejemplo").requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
               .then(Commands.literal("compania")
                  .executes(ctx -> example(ctx, com.warmod.domain.Organization.Kind.COMPANY, false))
                  .then(Commands.literal("miembro").executes(ctx -> example(ctx, com.warmod.domain.Organization.Kind.COMPANY, true))))
               .then(Commands.literal("nacion")
                  .executes(ctx -> example(ctx, com.warmod.domain.Organization.Kind.NATION, false))
                  .then(Commands.literal("miembro").executes(ctx -> example(ctx, com.warmod.domain.Organization.Kind.NATION, true)))))
            .then(Commands.literal("claves").requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(ctx -> {
               ServerPlayer player = ctx.getSource().getPlayer();
               if (player == null) {
                  return 0;
               }

               boolean on = SHOW_KEYS.add(player.getUUID()) || !SHOW_KEYS.remove(player.getUUID());
               LAST_KEY.remove(player.getUUID());
               ctx.getSource().sendSuccess(() -> Component.literal(on
                  ? Msg.raw("warmod.ui.menu_mirror.3")
                  : Msg.raw("warmod.ui.menu_mirror.4")), false);
               return 1;
            }))
      );
   }

   /**
    * {@code /pantalla probar <gui> <clave>}: esa pantalla para ese menú, solo para quien lo escribe y
    * hasta que salga. Sirve para probar una pantalla en el servidor de verdad antes de ponerla en la
    * config para todos.
    */
   private static int trial(CommandContext<CommandSourceStack> ctx) {
      ServerPlayer player = ctx.getSource().getPlayer();
      if (player == null) {
         return 0;
      }

      String gui = StringArgumentType.getString(ctx, "gui");
      String key = StringArgumentType.getString(ctx, "clave").trim();
      TRIALS.computeIfAbsent(player.getUUID(), id -> new HashMap<>()).put(key, gui);
      ctx.getSource().sendSuccess(() -> Component.literal(
         Msg.raw("warmod.ui.menu_mirror.5") + key + Msg.raw("warmod.ui.menu_mirror.6") + gui + Msg.raw("warmod.ui.menu_mirror.7")), false);
      return 1;
   }

   /**
    * {@code /pantalla ejemplo <compania|nacion> [miembro]}: el menú de una compañía o una nación
    * inventadas, para ver cómo funcionan las pantallas sin ser de ninguna. Con {@code miembro} se entra
    * con un rol bajo, y se ven apagados los botones que ese rol no puede usar.
    */
   private static int example(CommandContext<CommandSourceStack> ctx, com.warmod.domain.Organization.Kind kind, boolean asMember) {
      ServerPlayer player = ctx.getSource().getPlayer();
      if (player == null) {
         return 0;
      }

      boolean company = kind == com.warmod.domain.Organization.Kind.COMPANY;
      com.warmod.menu.DemoMenu.open(player, kind, asMember);
      ctx.getSource().sendSuccess(() -> Component.literal(Msg.raw("warmod.ui.menu_mirror.8") + (company ? Msg.raw("warmod.ui.menu_mirror.9") : Msg.raw("warmod.ui.menu_mirror.10"))
         + (asMember ? Msg.raw("warmod.ui.menu_mirror.11") : Msg.raw("warmod.ui.menu_mirror.12"))
         + Msg.raw("warmod.ui.menu_mirror.13")), false);
      String book = com.warmod.menu.CompanyBook.KEY_PREFIX + "*";
      if (company && guiFor(player, com.warmod.menu.CompanyBook.KEY_PREFIX + "campamento").isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal(Msg.raw("warmod.ui.menu_mirror.14") + book), false);
      }

      return 1;
   }

   /**
    * {@code /pantalla libro <pestaña>}: desde los contratos o el almacén de la compañía, que no son
    * páginas del libro sino menús aparte, vuelve al libro por esa pestaña. Lo mandan las pestañas del
    * libro que pinta el cliente.
    */
   private static int book(CommandContext<CommandSourceStack> ctx) {
      ServerPlayer player = ctx.getSource().getPlayer();
      com.warmod.state.WarState state = WarMod.state();
      if (player == null || state == null) {
         return 0;
      }

      String tab = StringArgumentType.getString(ctx, "pestana");
      // Las pestañas del libro de la nación llevan su prefijo: varias se llaman igual que las de la compañía.
      if (tab.startsWith(com.warmod.menu.NationBook.PREFIX)) {
         return inNativeBook(player) && com.warmod.menu.NationBook.openTab(player, tab.substring(com.warmod.menu.NationBook.PREFIX.length())) ? 1 : 0;
      }

      AbstractContainerMenu open = player.containerMenu;
      boolean fromBook = open instanceof com.warmod.company.NexusStorageMenu
         || open instanceof com.warmod.menu.ContractsMenu contracts && contracts.ofCompany()
         || open instanceof com.warmod.menu.OfferMenu offer && offer.ofCompany();
      java.util.Optional<com.warmod.domain.Company> company = state.companies().of(player.getUUID());
      int slot = com.warmod.menu.CompanyBook.tabSlot(StringArgumentType.getString(ctx, "pestana"));
      if (!fromBook || company.isEmpty() || slot < 0) {
         return 0;
      }

      com.warmod.menu.NationMenu.open(state, null, player, company.get());
      if (player.containerMenu instanceof com.warmod.menu.NationMenu menu && slot != com.warmod.menu.CompanyBook.homeTab()) {
         menu.clicked(slot, 0, ClickType.PICKUP, player);
         player.containerMenu.broadcastChanges();
      }

      return 1;
   }

   /** El menú abierto, si tiene pantalla de FancyMenu; si no, null y ya se ha avisado. */
   /** El menú abierto, si tiene pantalla de FancyMenu; si no, null y ya se ha avisado. */
   private static AbstractContainerMenu mirrored(CommandContext<CommandSourceStack> ctx) {
      ServerPlayer player = ctx.getSource().getPlayer();
      if (player == null || player.containerMenu == player.inventoryMenu) {
         ctx.getSource().sendFailure(Component.literal(Msg.raw("warmod.ui.menu_mirror.15")));
         return null;
      }

      if (guiFor(player, player.containerMenu).isEmpty()) {
         ctx.getSource().sendFailure(Component.literal(Msg.raw("warmod.ui.menu_mirror.16")));
         return null;
      }

      return player.containerMenu;
   }

   private static int click(CommandContext<CommandSourceStack> ctx, String button) {
      AbstractContainerMenu menu = mirrored(ctx);
      if (menu == null) {
         return 0;
      }

      int slot = IntegerArgumentType.getInteger(ctx, "casilla");
      if (slot >= menu.slots.size()) {
         ctx.getSource().sendFailure(Component.literal(Msg.raw("warmod.ui.menu_mirror.17") + slot + "."));
         return 0;
      }

      ServerPlayer player = ctx.getSource().getPlayer();
      switch (button) {
         case "derecho" -> menu.clicked(slot, 1, ClickType.PICKUP, player);
         case "shift" -> menu.clicked(slot, 0, ClickType.QUICK_MOVE, player);
         case "shift_derecho" -> menu.clicked(slot, 1, ClickType.QUICK_MOVE, player);
         default -> menu.clicked(slot, 0, ClickType.PICKUP, player);
      }

      menu.broadcastChanges();
      return 1;
   }

   /**
    * {@code /pantalla buscar [texto]}: lo que hay escrito en el buscador de la pantalla, vacío para
    * quitar el filtro. Lo manda el cliente de warMod solo, al dejar de escribir en un cuadro ligado a
    * la variable {@code pantalla_buscar}. Lo usa un menú con un método público {@code void fancyMenuSearch(String)}.
    */
   private static int search(CommandContext<CommandSourceStack> ctx, String text) {
      AbstractContainerMenu menu = mirrored(ctx);
      if (menu == null) {
         return 0;
      }

      try {
         menu.getClass().getMethod("fancyMenuSearch", String.class).invoke(menu, text.length() > 64 ? text.substring(0, 64) : text);
         menu.broadcastChanges();
         return 1;
      } catch (NoSuchMethodException e) {
         // Un menú sin buscador: no hay nada que filtrar.
         return 0;
      } catch (ReflectiveOperationException | RuntimeException e) {
         WarMod.LOGGER.error("FancyMenu: {} no pudo recibir la búsqueda", menu.getClass().getName(), e);
         return 0;
      }
   }

   /** {@code /pantalla cancelar}: el botón de cancelar de un cuadro de texto pintado en el libro. */
   private static int cancel(CommandContext<CommandSourceStack> ctx) {
      if (mirrored(ctx) instanceof com.warmod.menu.TextPrompt prompt) {
         prompt.cancel();
         return 1;
      }

      return 0;
   }

   /** Para los cuadros de texto: los de warMod hechos con un yunque, o un menú con {@code fancyMenuText}. */
   private static int text(CommandContext<CommandSourceStack> ctx) {
      AbstractContainerMenu menu = mirrored(ctx);
      if (menu == null) {
         return 0;
      }

      String text = StringArgumentType.getString(ctx, "texto");
      if (menu instanceof AnvilMenu anvil) {
         anvil.setItemName(text);
         menu.broadcastChanges();
         return 1;
      }

      // Un menú que quiera texto tiene un método público {@code void fancyMenuText(String)}, como la clave.
      try {
         menu.getClass().getMethod("fancyMenuText", String.class).invoke(menu, text);
         menu.broadcastChanges();
         return 1;
      } catch (NoSuchMethodException e) {
         ctx.getSource().sendFailure(Component.literal(Msg.raw("warmod.ui.menu_mirror.18")));
         return 0;
      } catch (ReflectiveOperationException | RuntimeException e) {
         WarMod.LOGGER.error("FancyMenu: {} no pudo recibir el texto", menu.getClass().getName(), e);
         return 0;
      }
   }
}
