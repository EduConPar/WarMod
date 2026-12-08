package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.domain.NationPermission;
import com.warmod.domain.Zone;
import com.warmod.protection.Protection;
import com.warmod.protection.ProtectionCosts;
import com.warmod.state.WarState;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** La portada del menú: el resumen de la nación y la puerta a cada apartado. */
public class MainScreen extends ZoneScreen {
   static final int INFO = 4;
   static final int PROTECTION = 20;
   static final int REGIONS = 21;
   static final int COLONIES = 22;
   static final int GUARANTEES = 23;
   static final int MEMBERS = 24;
   static final int CUSTOMIZE = 31;
   static final int MAIL = 32;
   static final int CONTRACTS = 30;
   static final int MERCENARIES = 33;
   static final int BACK = 45;

   @Override
   public void build(NationMenu menu, Zone zone) {
      WarState state = menu.state();
      for (int i = 0; i < NationMenu.SIZE; i++) {
         menu.container().setItem(i, Icons.filler());
      }

      menu.container().setItem(INFO, infoIcon(menu, zone));

      // Solo aparece cuando se ha entrado desde otra nación: para el dueño del menú, esta es la
      // pantalla de inicio y no hay adónde volver.
      menu.origin()
         .ifPresent(
            origin -> menu.container()
               .setItem(BACK, Icons.of(Items.ARROW, Msg.raw("warmod.ui.main.1") + origin.displayName,
                  Msg.raw("warmod.ui.main.2") + zone.displayName,
                  Msg.raw("warmod.ui.main.3") + origin.displayName + ".",
                  "", Msg.raw("warmod.ui.main.4")))
         );

      // El apartado de protección solo sale si está encendido en la config.
      if (Protection.enabled()) {
         boolean guarded = Protection.isProtected(zone);
         menu.container()
            .setItem(
               PROTECTION,
               Icons.titled(
                  guarded ? Items.NETHERITE_BLOCK : Items.CRACKED_STONE_BRICKS,
                  guarded ? Msg.raw("warmod.ui.main.5") : Msg.raw("warmod.ui.main.6"),
                  List.of(
                     guarded
                        ? Msg.raw("warmod.ui.main.7") + ProtectionCosts.formatDays(Protection.daysLeft(zone))
                        : Msg.raw("warmod.ui.main.8"),
                     "§8" + zone.chunks.size() + Msg.raw("warmod.ui.main.9"),
                     "",
                     Msg.raw("warmod.ui.main.10")
                  )
               )
            );
      }

      menu.container()
         .setItem(REGIONS, Icons.of(Items.FILLED_MAP, Msg.raw("warmod.ui.main.11"),
            "§7" + zone.chunks.size() + Msg.raw("warmod.ui.main.12") + zone.regions.size() + Msg.raw("warmod.ui.main.13"),
            Msg.raw("warmod.ui.main.14") + (zone.capitalRegion == null ? Msg.raw("warmod.ui.main.15") : zone.capitalRegion),
            "", Msg.raw("warmod.ui.main.16")));

      String colonyLine = zone.isColony()
         ? state.zone(zone.parentZoneId).map(c -> Msg.raw("warmod.ui.main.17") + c.displayName).orElse(Msg.raw("warmod.ui.main.18"))
         : "§7" + state.coloniesOf(zone.id).size() + Msg.raw("warmod.ui.main.19");
      if (Protection.hasPermission(state, zone, menu.player().getUUID(), NationPermission.COLONIES_VIEW)) {
      menu.container()
         .setItem(COLONIES, Icons.of(Items.LEAD, Msg.raw("warmod.ui.main.20"),
            colonyLine,
            zone.isColony() ? Msg.raw("warmod.ui.main.21") : Msg.raw("warmod.ui.main.22"),
            "", Msg.raw("warmod.ui.main.23")));
      }

      if (Protection.hasPermission(state, zone, menu.player().getUUID(), NationPermission.GUARANTEES_VIEW)) {
         menu.container()
            .setItem(GUARANTEES, Icons.of(Items.SHIELD, Msg.raw("warmod.ui.main.24"),
               Msg.raw("warmod.ui.main.25"),
               "", Msg.raw("warmod.ui.main.26")));
      }

      if (Protection.hasPermission(state, zone, menu.player().getUUID(), NationPermission.MEMBERS_VIEW)) {
      menu.container()
         .setItem(MEMBERS, Icons.of(Items.PLAYER_HEAD, Msg.raw("warmod.ui.main.27"),
            "§7" + (zone.leaders.size() + zone.members.size()) + Msg.raw("warmod.ui.main.28") + zone.roles.size() + Msg.raw("warmod.ui.main.29"),
            Msg.raw("warmod.ui.main.30"),
            "", Msg.raw("warmod.ui.main.31")));
      }

      if (Protection.hasPermission(state, zone, menu.player().getUUID(), NationPermission.CUSTOMIZE)) {
      menu.container()
         .setItem(CUSTOMIZE, Icons.of(Items.PAINTING, Msg.raw("warmod.ui.main.32"),
            Msg.raw("warmod.ui.main.33"),
            "", Msg.raw("warmod.ui.main.34")));
      }

      if (Protection.hasPermission(state, zone, menu.player().getUUID(), NationPermission.MAIL)) {
         menu.container().setItem(MAIL, mailIcon(zone.id, com.warmod.mail.MailAddress.Kind.NATION));
      }

      if (com.warmod.contract.ContractService.get().canContractFor(menu.player().getUUID(), zone)) {
         menu.container().setItem(CONTRACTS, contractsIcon(state, state.contracts().ofNation(zone.id), com.warmod.domain.Contract.Side.NATION));
      }

      menu.container().setItem(MERCENARIES, Icons.of(Items.IRON_SWORD, Msg.raw("warmod.ui.main.35"),
         "§7" + state.companies().all().size() + Msg.raw("warmod.ui.main.36"),
         Msg.raw("warmod.ui.main.37"),
         "", Msg.raw("warmod.ui.main.26")));
   }

   /** El botón del correo de una organización, con lo que tenga sin leer. */
   static ItemStack mailIcon(String id, com.warmod.mail.MailAddress.Kind kind) {
      com.warmod.mail.MailService mail = com.warmod.mail.MailService.get();
      String key = new com.warmod.mail.MailAddress(kind, id).key();
      long unread = mail.book().threadsFor(java.util.Set.of(key)).stream().mapToLong(t -> t.unreadCount(key)).sum();
      return Icons.of(unread > 0 ? Items.WRITABLE_BOOK : Items.BOOK, Msg.raw("warmod.ui.main.38"),
         unread > 0 ? "§e" + unread + Msg.raw("warmod.ui.main.39") : Msg.raw("warmod.ui.main.40"),
         Msg.raw("warmod.ui.main.41"),
         Msg.raw("warmod.ui.main.42"),
         "", Msg.raw("warmod.ui.main.43"));
   }

   /** El botón de contratos, con lo que esté esperando respuesta. */
   static ItemStack contractsIcon(WarState state, List<com.warmod.domain.Contract> contracts, com.warmod.domain.Contract.Side side) {
      long waiting = contracts.stream().filter(c -> c.status == com.warmod.domain.Contract.Status.NEGOTIATING && c.turn() == side).count();
      long active = contracts.stream().filter(c -> c.status == com.warmod.domain.Contract.Status.ACTIVE).count();
      return Icons.of(waiting > 0 ? Items.WRITABLE_BOOK : Items.MAP, Msg.raw("warmod.ui.main.44"),
         waiting > 0 ? "§e" + waiting + Msg.raw("warmod.ui.main.45") : Msg.raw("warmod.ui.main.46"),
         "§7" + active + Msg.raw("warmod.ui.main.47"),
         "", Msg.raw("warmod.ui.main.31"));
   }

   /** Abre el buzón de una organización, con vuelta a su menú. */
   static void openMail(NationMenu menu, ServerPlayer player, com.warmod.domain.Organization org, com.warmod.mail.MailAddress.Kind kind) {
      WarState state = menu.state();
      var painter = menu.painter();
      MailMenu.open(player, List.of(new com.warmod.mail.MailAddress(kind, org.id())), Msg.raw("warmod.ui.main.48") + org.displayName(),
         () -> NationMenu.open(state, painter, player, org));
   }

   /** El estandarte de la nación con todo lo que diría {@code /nation info} en el tooltip. */
   private ItemStack infoIcon(NationMenu menu, Zone zone) {
      WarState state = menu.state();
      List<String> lore = new ArrayList<>();
      lore.add("§8" + zone.id);
      lore.add("");
      lore.add(Msg.raw("warmod.ui.main.49") + (zone.capitalRegion == null ? Msg.raw("warmod.ui.main.15") : zone.capitalRegion));
      lore.add(Msg.raw("warmod.ui.main.50") + zone.chunks.size() + Msg.raw("warmod.ui.main.51") + zone.regions.size() + Msg.raw("warmod.ui.main.13"));
      lore.add(Msg.raw("warmod.ui.main.52") + zone.leaders.size() + Msg.raw("warmod.ui.main.53") + zone.members.size());

      if (zone.factionId != null) {
         state.faction(zone.factionId).ifPresent(f -> lore.add(Msg.raw("warmod.ui.main.54") + f.displayName));
      }

      if (zone.isColony()) {
         state.zone(zone.parentZoneId).ifPresent(c -> lore.add(Msg.raw("warmod.ui.main.55") + c.displayName));
      }

      int colonies = state.coloniesOf(zone.id).size();
      if (colonies > 0) {
         lore.add(Msg.raw("warmod.ui.main.56") + colonies);
      }

      lore.add("");
      if (!Protection.enabled()) {
         // Sin el apartado de protección no hay nada que contar de ella.
      } else if (Protection.isProtected(zone)) {
         lore.add(Msg.raw("warmod.ui.main.57") + ProtectionCosts.formatDays(Protection.daysLeft(zone)));
      } else {
         lore.add(Msg.raw("warmod.ui.main.58"));
      }

      if (zone.isAbandoned()) {
         lore.add(Msg.raw("warmod.ui.main.59"));
      }

      // El libro pinta el estandarte de pie, como entidad, y no el objeto.
      return CompanyBook.withBanner(Icons.banner(zone.banner, menu.player().level().registryAccess(), "§f" + zone.displayName, lore), zone.banner);
   }

   @Override
   public void onClick(NationMenu menu, Zone zone, int slot, int button, ClickType input, ServerPlayer player) {
      WarState state = menu.state();
      if (slot == BACK) {
         menu.origin().ifPresent(origin -> NationMenu.open(state, menu.painter(), player, origin, new ListScreen(ListScreen.Kind.COLONIES)));
         return;
      }

      switch (slot) {
         case PROTECTION -> {
            if (Protection.enabled()) {
               menu.show(new ProtectionScreen());
            }
         }
         case REGIONS -> menu.show(new ListScreen(ListScreen.Kind.REGIONS));
         case COLONIES -> menu.show(new ListScreen(ListScreen.Kind.COLONIES));
         case GUARANTEES -> menu.show(new ListScreen(ListScreen.Kind.GUARANTEES));
         case MEMBERS -> menu.show(new MembersScreen());
         case CUSTOMIZE -> menu.show(com.warmod.fancymenu.MenuMirror.inNativeBook(player) ? new CompanyStyleScreen() : new CustomizeScreen());
         case CONTRACTS -> {
            if (com.warmod.contract.ContractService.get().canContractFor(player.getUUID(), zone) && !DemoMenu.blocked(state, player)) {
               var painter = menu.painter();
               ContractsMenu.open(player, state, zone, () -> NationMenu.open(state, painter, player, zone));
            }
         }
         case MERCENARIES -> {
            if (DemoMenu.blocked(state, player)) {
               return;
            }

            var painter = menu.painter();
            MercenariesMenu.open(player, state, zone, () -> NationMenu.open(state, painter, player, zone));
         }
         case MAIL -> {
            if (Protection.hasPermission(state, zone, player.getUUID(), NationPermission.MAIL) && !DemoMenu.blocked(state, player)) {
               openMail(menu, player, zone, com.warmod.mail.MailAddress.Kind.NATION);
            }
         }
         default -> {
         }
      }
   }
}
