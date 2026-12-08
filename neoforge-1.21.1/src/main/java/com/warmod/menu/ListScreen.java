package com.warmod.menu;

import com.warmod.domain.NationPermission;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.state.WarState;
import com.warmod.war.RegionMap;
import com.warmod.war.RegionPainter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map.Entry;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Las cuatro pantallas de listado —regiones, colonias, garantías y roles— comparten esqueleto:
 * una rejilla de fichas con una acción por clic. Tenerlas en una sola clase evita repetir cuatro
 * veces el mismo armazón de paginado, botón de volver y relleno.
 */
public class ListScreen extends ZoneScreen {
   public enum Kind {
      REGIONS,
      COLONIES,
      GUARANTEES
   }

   private static final int BACK = 45;
   private static final int NEW_REGION = 8;
   private static final int FIRST = 9;
   private static final int SLOTS = 27;

   /** Clave de {@code custom_data} con el id de la nación de una ficha, para el libro que pinta el cliente. */
   public static final String ID = "warmod_id";
   private final Kind kind;
   private final List<String> keys = new ArrayList<>();

   public ListScreen(Kind kind) {
      this.kind = kind;
   }

   @Override
   public void build(NationMenu menu, Zone zone) {
      for (int i = 0; i < NationMenu.SIZE; i++) {
         menu.container().setItem(i, Icons.filler());
      }

      this.keys.clear();
      WarState state = menu.state();
      List<ItemStack> cards = new ArrayList<>();

      switch (this.kind) {
         case REGIONS -> {
            boolean atWar = state.isAtWar(zone.id);
            List<String> head = new ArrayList<>();
            head.add("§7" + zone.chunks.size() + Msg.raw("warmod.ui.list.1") + zone.regions.size() + Msg.raw("warmod.ui.list.2"));
            head.add(Msg.raw("warmod.ui.list.3") + (zone.capitalRegion == null ? Msg.raw("warmod.ui.list.4") : zone.capitalRegion));
            head.add("");
            head.add(Msg.raw("warmod.ui.list.5"));
            head.add(Msg.raw("warmod.ui.list.6"));
            head.add(Msg.raw("warmod.ui.list.7"));
            head.add(Msg.raw("warmod.ui.list.8"));
            head.add(Msg.raw("warmod.ui.list.9"));
            head.add("");
            if (atWar) {
               head.add(Msg.raw("warmod.ui.list.10"));
               head.add(Msg.raw("warmod.ui.list.11"));
            } else {
               head.add(Msg.raw("warmod.ui.list.12"));
               head.add(Msg.raw("warmod.ui.list.13"));
            }

            menu.container().setItem(4, Icons.titled(Items.FILLED_MAP, Msg.raw("warmod.ui.list.14") + zone.displayName, head));

            if (!atWar) {
               menu.container().setItem(NEW_REGION, Icons.plusHead(Msg.raw("warmod.ui.list.15"),
               List.of(Msg.raw("warmod.ui.list.16"),
                  Msg.raw("warmod.ui.list.17"),
                  "",
                  Msg.raw("warmod.ui.list.18"),
                  Msg.raw("warmod.ui.list.19"))));
            }

            for (Entry<String, java.util.Set<Long>> e : zone.regions.entrySet()) {
               boolean capital = e.getKey().equals(zone.capitalRegion);
               boolean empty = e.getValue().isEmpty();
               this.keys.add(e.getKey());

               List<String> lore = new ArrayList<>();
               lore.add(empty ? Msg.raw("warmod.ui.list.20") : "§7" + e.getValue().size() + Msg.raw("warmod.ui.list.21"));
               lore.add(capital ? Msg.raw("warmod.ui.list.22") : Msg.raw("warmod.ui.list.23"));
               lore.add("");
               if (atWar) {
                  lore.add(Msg.raw("warmod.ui.list.24"));
               } else {
                  lore.add(Msg.raw("warmod.ui.list.25"));
                  lore.add(capital ? Msg.raw("warmod.ui.list.26") : Msg.raw("warmod.ui.list.13"));
               }

               cards.add(Icons.titled(capital ? Items.GOLDEN_HELMET : (empty ? Items.PAPER : Items.MAP), (capital ? "§6★ " : "§f") + e.getKey(), lore));
            }
         }
         case COLONIES -> {
            // Siendo colonia, el apartado no puede quedarse en «0 colonias»: lo que interesa ver es
            // el bloque al que se pertenece, con la capital arriba y todas las hermanas debajo.
            Zone head = zone.isColony() ? state.zone(zone.parentZoneId).orElse(zone) : zone;
            boolean own = head.id.equals(zone.id);
            var registries = menu.player().level().registryAccess();

            menu.container().setItem(4, Icons.banner(head.banner, registries,
               (own ? Msg.raw("warmod.ui.list.27") : Msg.raw("warmod.ui.list.28")) + head.displayName,
               List.of("§7" + state.coloniesOf(head.id).size() + Msg.raw("warmod.ui.list.29"),
                  "§7" + head.chunks.size() + Msg.raw("warmod.ui.list.21"),
                  "",
                  own ? Msg.raw("warmod.ui.list.30") : Msg.raw("warmod.ui.list.31"))));

            for (Zone colony : state.coloniesOf(head.id)) {
               boolean self = colony.id.equals(zone.id);
               this.keys.add(colony.id);
               List<String> lore = new ArrayList<>();
               lore.add("§7" + colony.chunks.size() + Msg.raw("warmod.ui.list.32") + colony.members.size() + Msg.raw("warmod.ui.list.33"));
               lore.add(self ? Msg.raw("warmod.ui.list.34") : Msg.raw("warmod.ui.list.35") + head.displayName);
               lore.add("");
               if (menu.state().canGovern(player(menu), colony)) {
                  lore.add(Msg.raw("warmod.ui.list.36"));
                  lore.add(Msg.raw("warmod.ui.list.37"));
               } else {
                  lore.add(Msg.raw("warmod.ui.list.38"));
               }

               cards.add(com.warmod.fancymenu.MenuMirror.withData(
                  Icons.banner(colony.banner, registries, (self ? "§a" : "§f") + colony.displayName, lore), ID, colony.id));
            }
         }
         case GUARANTEES -> {
            var flags = menu.player().level().registryAccess();
            menu.container().setItem(4, Icons.of(Items.SHIELD, Msg.raw("warmod.ui.list.39"),
               Msg.raw("warmod.ui.list.40"),
               "",
               Msg.raw("warmod.ui.list.41"),
               Msg.raw("warmod.ui.list.42"),
               Msg.raw("warmod.ui.list.43"),
               Msg.raw("warmod.ui.list.44"),
               Msg.raw("warmod.ui.list.45"),
               "",
               Msg.raw("warmod.ui.list.46")));

            for (Zone target : state.guaranteedBy(zone.id)) {
               this.keys.add(target.id);
               cards.add(Icons.banner(target.banner, flags, "§f" + target.displayName,
                  List.of("§7" + target.chunks.size() + Msg.raw("warmod.ui.list.32") + target.members.size() + Msg.raw("warmod.ui.list.33"),
                     Msg.raw("warmod.ui.list.47"),
                     "", Msg.raw("warmod.ui.list.48"))));
            }
         }
      }

      for (int i = 0; i < cards.size() && i < SLOTS; i++) {
         menu.container().setItem(FIRST + i, cards.get(i));
      }

      menu.container().setItem(BACK, Icons.back());
   }

   @Override
   public void onClick(NationMenu menu, Zone zone, int slot, int button, ClickType input, ServerPlayer player) {
      if (slot == BACK) {
         menu.show(new MainScreen());
         return;
      }

      if (slot == NEW_REGION && this.kind == Kind.REGIONS) {
         if (menu.state().isAtWar(zone.id)) {
            player.sendSystemMessage(Msg.err("warmod.nation.err.at_war", zone.displayName));
         } else if (Protectionable(menu, zone, player, NationPermission.REGIONS)) {
            WarState state = menu.state();
            RegionPainter painter = menu.painter();
            String origin = menu.originId();
            TextPrompt.open(
               player,
               Msg.raw("warmod.ui.list.49"),
               "",
               List.of(Msg.raw("warmod.ui.list.50"), Msg.raw("warmod.ui.list.51")),
               name -> {
                  if (state.createRegion(zone, name)) {
                     player.sendSystemMessage(Msg.ok("warmod.nation.region.create.ok", name.trim(), zone.displayName));
                     if (name.trim().equals(zone.capitalRegion)) {
                        player.sendSystemMessage(Msg.info("warmod.nation.region.create.capital", name.trim()));
                     }
                  } else {
                     player.sendSystemMessage(Msg.err("warmod.nation.region.create.err", name.trim()));
                  }

                  NationMenu.open(state, painter, player, zone, new ListScreen(Kind.REGIONS), origin);
               },
               () -> NationMenu.open(state, painter, player, zone, new ListScreen(Kind.REGIONS), origin)
            );
         }

         return;
      }

      int index = slot - FIRST;
      if (index < 0 || index >= this.keys.size()) {
         return;
      }

      String key = this.keys.get(index);
      switch (this.kind) {
         case REGIONS -> {
            if (menu.state().isAtWar(zone.id)) {
               player.sendSystemMessage(Msg.err("warmod.nation.err.at_war", zone.displayName));
            } else if (button == 1) {
               if (Protectionable(menu, zone, player, NationPermission.CUSTOMIZE)) {
                  menu.state().setCapitalRegion(zone, key);
                  menu.refresh();
               }
            } else if (Protectionable(menu, zone, player, NationPermission.REGIONS) && !DemoMenu.blocked(menu.state(), player)) {
               // Seleccionar una región abre su mapa y nada más: los chunks se eligen pulsando en el
               // mapa, uno a uno. El pincel pinta todo lo que se pisa, que es otra cosa y hay que
               // pedirla aparte con /nation region paint. Se cierra el cofre porque el mapa sale en
               // el chat y con el menú delante no se lee.
               if (com.warmod.fancymenu.MenuMirror.inNativeBook(player)) {
                  // En el libro que pinta el cliente el mapa es una página más.
                  menu.show(new RegionMapScreen(key));
                  return;
               }

               player.closeContainer();
               RegionMap.send(menu.state(), player, zone, key);
            }
         }
         case COLONIES -> menu.state().zone(key).ifPresent(colony -> {
            if (!menu.state().canGovern(player.getUUID(), colony)
               || !Protectionable(menu, zone, player, NationPermission.COLONIES_MANAGE)) {
               return;
            }

            if (button == 1) {
               menu.state().zone(colony.parentZoneId).ifPresent(capital -> {
                  menu.state().detachColony(capital, colony);
                  player.sendSystemMessage(Msg.ok("warmod.nation.colony.detach.ok", colony.displayName, capital.displayName));
                  notify(player, colony.leaders, Msg.info("warmod.nation.colony.detach.ok", colony.displayName, capital.displayName));
               });
               menu.refresh();
            } else {
               // Administrar una colonia no obliga a estar dentro de ella: se abre su propio menú,
               // recordando de dónde se vino para que haya por dónde volver.
               NationMenu.open(menu.state(), menu.painter(), player, colony, new MainScreen(), zone.id);
            }
         });
         case GUARANTEES -> {
            if (Protectionable(menu, zone, player, NationPermission.GUARANTEES_MANAGE)) {
               menu.state().zone(key).ifPresent(target -> {
                  if (menu.state().removeGuarantee(zone, target) == WarState.GuaranteeResult.OK) {
                     player.sendSystemMessage(Msg.ok("warmod.nation.guarantee.removed", zone.displayName, target.displayName));
                     // Quien deja de estar garantizado tiene que enterarse: es lo que decide si su
                     // independencia sigue cubierta o no.
                     notify(player, target.leaders, Msg.info("warmod.nation.guarantee.removed_notice", zone.displayName, target.displayName));
                  }
               });
               menu.refresh();
            }
         }
      }
   }

   /** El dueño del menú, para poder mirar permisos mientras se pintan las fichas. */
   private static java.util.UUID player(NationMenu menu) {
      return menu.player().getUUID();
   }

   private static void notify(ServerPlayer from, java.util.Collection<java.util.UUID> ids, net.minecraft.network.chat.Component message) {
      net.minecraft.server.MinecraftServer server = from.level().getServer();
      if (server == null) {
         return;
      }

      for (java.util.UUID id : ids) {
         ServerPlayer target = server.getPlayerList().getPlayer(id);
         if (target != null) {
            target.sendSystemMessage(message);
         }
      }
   }

   private static boolean Protectionable(NationMenu menu, Zone zone, ServerPlayer player, NationPermission permission) {
      return com.warmod.protection.Protection.hasPermission(menu.state(), zone, player.getUUID(), permission);
   }

   /**
    * Las acciones que necesitan escribir texto no caben en un cofre, así que el menú deja el comando
    * preparado en el chat en vez de fingir que puede pedirlo.
    */
   static Component suggest(String label, String command) {
      return Component.literal("§e" + label + ": ")
         .append(Component.literal("§f" + command).withStyle(s -> s.withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))));
   }
}
