package com.warmod.menu;

import com.warmod.domain.NationPermission;
import com.warmod.domain.Zone;
import com.warmod.protection.Protection;
import com.warmod.state.WarState;
import com.warmod.war.RegionPainter;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/**
 * Las pestañas del libro de la nación, cuando el cliente lo pinta por sí mismo.
 *
 * <p>A diferencia del de la compañía, aquí las pestañas no son casillas del menú: las pantallas de la
 * nación son las de siempre y cada una tiene sus casillas ocupadas. El cliente manda
 * {@code /pantalla libro <pestaña>} y aquí se abre el apartado, sobre la nación que el jugador tenía
 * delante la última vez (la suya, o la colonia que estuviera administrando).
 */
public final class NationBook {
   /** Qué nación tiene cada jugador en el libro, y desde cuál entró. */
   private record Context(WarState state, RegionPainter painter, String zoneId, String originId) {
   }

   private static final Map<UUID, Context> OPEN = new HashMap<>();
   /** Lo que llevan delante las pestañas de la nación en {@code /pantalla libro}. */
   public static final String PREFIX = "nacion_";

   private NationBook() {
   }

   /** Un menú de nación acaba de pintarse: es la que tiene delante ese jugador. */
   static void remember(NationMenu menu) {
      Zone zone = menu.zone();
      if (zone != null) {
         OPEN.put(menu.player().getUUID(), new Context(menu.state(), menu.painter(), zone.id, menu.originId()));
         stamp(menu, zone);
      }
   }

   /** Clave de {@code custom_data}, en la primera casilla: las pestañas que hay y la colonia que se administra. */
   public static final String STATE = "warmod_libro_nacion";

   /**
    * Le dice al libro qué pestañas puede abrir el jugador y si esta nación es una colonia que administra.
    * Va en la primera casilla de cada pantalla, junto con su contenido, para que el cliente no tenga que
    * deducirlo de los botones: una pestaña es '0' si no existe, '1' si se abre y '2' si está apagada.
    */
   private static void stamp(NationMenu menu, Zone zone) {
      WarState state = menu.state();
      UUID id = menu.player().getUUID();
      // En el orden de las pestañas del libro: nación, territorio, contratos, correo, miembros,
      // personalización, guerras y protección.
      StringBuilder tabs = new StringBuilder("11");
      tabs.append(com.warmod.contract.ContractService.get().canContractFor(id, zone) ? '1' : '2');
      tabs.append(Protection.hasPermission(state, zone, id, NationPermission.MAIL) ? '1' : '2');
      tabs.append(Protection.hasPermission(state, zone, id, NationPermission.MEMBERS_VIEW) ? '1' : '2');
      tabs.append(Protection.hasPermission(state, zone, id, NationPermission.CUSTOMIZE) ? '1' : '2');
      tabs.append('1');
      tabs.append(Protection.enabled() ? '1' : '0');
      String colony = menu.origin().isPresent() ? zone.displayName : "";
      net.minecraft.world.item.ItemStack first = menu.container().getItem(0);
      if (first.isEmpty()) {
         first = Icons.filler();
      }

      menu.container().setItem(0, com.warmod.fancymenu.MenuMirror.withData(first, STATE, tabs + "|" + colony));
   }

   public static void forget(UUID player) {
      OPEN.remove(player);
   }

   /**
    * Abre un apartado del libro de la nación.
    *
    * @return si se abrió
    */
   public static boolean openTab(ServerPlayer player, String tab) {
      Context context = OPEN.get(player.getUUID());
      Zone zone = context == null ? null : context.state.zone(context.zoneId).orElse(null);
      if (zone == null) {
         return false;
      }

      WarState state = context.state;
      UUID id = player.getUUID();
      Runnable home = () -> NationMenu.open(state, context.painter, player, zone, new MainScreen(), context.originId);
      switch (tab) {
         case "nacion" -> show(player, context, zone, new MainScreen());
         case "territorio", "regiones" -> show(player, context, zone, new ListScreen(ListScreen.Kind.REGIONS));
         case "colonias" -> {
            if (!Protection.hasPermission(state, zone, id, NationPermission.COLONIES_VIEW)) {
               return false;
            }

            show(player, context, zone, new ListScreen(ListScreen.Kind.COLONIES));
         }
         case "garantias" -> {
            if (!Protection.hasPermission(state, zone, id, NationPermission.GUARANTEES_VIEW)) {
               return false;
            }

            show(player, context, zone, new ListScreen(ListScreen.Kind.GUARANTEES));
         }
         case "miembros" -> {
            if (!Protection.hasPermission(state, zone, id, NationPermission.MEMBERS_VIEW)) {
               return false;
            }

            // Los miembros y el correo son las mismas páginas que en el libro de la compañía.
            show(player, context, zone, new CompanyMembersScreen());
         }
         case "personalizacion" -> {
            if (!Protection.hasPermission(state, zone, id, NationPermission.CUSTOMIZE)) {
               return false;
            }

            show(player, context, zone, new CompanyStyleScreen());
         }
         case "proteccion" -> {
            if (!Protection.enabled()) {
               return false;
            }

            show(player, context, zone, new ProtectionScreen());
         }
         case "contratos" -> {
            if (!com.warmod.contract.ContractService.get().canContractFor(id, zone) || DemoMenu.blocked(state, player)) {
               return false;
            }

            ContractsMenu.open(player, state, zone, home);
         }
         case "correo" -> {
            if (!Protection.hasPermission(state, zone, id, NationPermission.MAIL) || DemoMenu.blocked(state, player)) {
               return false;
            }

            show(player, context, zone, new CompanyMailScreen());
         }
         case "guerras" -> WarMenu.open(state, player, new WarListScreen());
         case "volver" -> {
            // De la colonia que se administra a la nación desde la que se entró, por donde se salió.
            Zone origin = context.originId == null ? null : state.zone(context.originId).orElse(null);
            if (origin == null) {
               return false;
            }

            NationMenu.open(state, context.painter, player, origin, new ListScreen(ListScreen.Kind.COLONIES));
         }
         default -> {
            return false;
         }
      }

      return true;
   }

   /**
    * Abre el correo del libro de esa nación con una carta nueva ya dirigida a alguien.
    *
    * @return si se abrió
    */
   public static boolean writeTo(ServerPlayer player, Zone zone, com.warmod.mail.MailAddress to) {
      Context context = OPEN.get(player.getUUID());
      if (context == null || !context.zoneId.equals(zone.id) || DemoMenu.blocked(context.state, player)
         || !Protection.hasPermission(context.state, zone, player.getUUID(), NationPermission.MAIL)) {
         return false;
      }

      show(player, context, zone, CompanyMailScreen.writingTo(to));
      return true;
   }

   /** En el menú de esa nación si ya está abierto; si no, se abre. */
   private static void show(ServerPlayer player, Context context, Zone zone, MenuScreen screen) {
      if (player.containerMenu instanceof NationMenu menu && menu.zone() != null && menu.zone().id.equals(zone.id)) {
         menu.show(screen);
         menu.broadcastChanges();
      } else {
         NationMenu.open(context.state, context.painter, player, zone, screen, context.originId);
      }
   }
}
