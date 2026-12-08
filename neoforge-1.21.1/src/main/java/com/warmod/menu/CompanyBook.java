package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.contract.ContractService;
import com.warmod.domain.Company;
import com.warmod.domain.Permission;
import com.warmod.protection.Protection;
import com.warmod.state.WarState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/**
 * Lo que comparten los apartados del libro de la compañía ({@code company_menu}): las pestañas de la
 * derecha, que son las mismas casillas en todos, y el sonido de pasar página.
 *
 * <p>Cada apartado es una pantalla de {@link NationMenu} con clave {@code warmod:compania/libro/...},
 * así que basta con {@code "warmod:compania/libro/*": "company_menu"} en {@code fancyMenuScreens}.
 */
public final class CompanyBook {
   public static final String KEY_PREFIX = "warmod:compania/libro/";
   static final int TAB_CAMP = 8;
   static final int TAB_CONTRACTS = 17;
   static final int TAB_MAIL = 26;
   static final int TAB_MEMBERS = 35;
   static final int TAB_CUSTOMIZE = 44;
   /** El almacén del nexo: no es una página del libro, sino el cofre de siempre. */
   static final int TAB_STORAGE = 53;
   /** Clave de {@code custom_data} con el estandarte del nexo, en JSON, para pintarlo en el libro. */
   public static final String NEXUS_BANNER = "warmod_nexo_estandarte";

   private CompanyBook() {
   }

   /** La casilla de una pestaña por su nombre en las claves del libro; -1 si no es ninguna. */
   public static int tabSlot(String name) {
      return switch (name) {
         case "campamento" -> TAB_CAMP;
         case "contratos" -> TAB_CONTRACTS;
         case "correo" -> TAB_MAIL;
         case "miembros" -> TAB_MEMBERS;
         case "personalizacion" -> TAB_CUSTOMIZE;
         case "almacen" -> TAB_STORAGE;
         default -> -1;
      };
   }

   /** La pestaña por la que se abre el libro. */
   public static int homeTab() {
      return TAB_CAMP;
   }

   /** Las pestañas, en la columna de la derecha. Las que el rol no puede abrir quedan de relleno. */
   static void tabs(NationMenu menu, Company company) {
      WarState state = menu.state();
      ServerPlayer player = menu.player();
      menu.container().setItem(TAB_CAMP, Icons.of(Items.LODESTONE, Msg.raw("warmod.ui.company_book.1"), Msg.raw("warmod.ui.company_book.2")));
      if (ContractService.get().canContractFor(player.getUUID(), company)) {
         menu.container().setItem(TAB_CONTRACTS, Icons.of(Items.MAP, Msg.raw("warmod.ui.company_book.3"), Msg.raw("warmod.ui.company_book.4")));
      }

      menu.container().setItem(TAB_MAIL, Icons.of(Items.WRITABLE_BOOK, Msg.raw("warmod.ui.company_book.5"), Msg.raw("warmod.ui.company_book.6")));
      if (Protection.hasPermission(state, company, player.getUUID(), Permission.MEMBERS_VIEW)) {
         menu.container().setItem(TAB_MEMBERS, Icons.of(Items.PLAYER_HEAD, Msg.raw("warmod.ui.company_book.7"), Msg.raw("warmod.ui.company_book.8")));
      }

      if (Protection.hasPermission(state, company, player.getUUID(), Permission.CUSTOMIZE)) {
         menu.container().setItem(TAB_CUSTOMIZE, Icons.of(Items.PAINTING, Msg.raw("warmod.ui.company_book.9"), Msg.raw("warmod.ui.company_book.10")));
      }

      menu.container().setItem(TAB_STORAGE, storageTab(player, company));
   }

   /** El botón del almacén: un cofre si se puede abrir ahora, o apagado con el motivo. */
   static ItemStack storageTab(ServerPlayer player, Company company) {
      String problem = com.warmod.company.CompanyService.get().storageProblem(player, company);
      return problem == null
         ? Icons.of(Items.CHEST, Msg.raw("warmod.ui.company_book.11"), Msg.raw("warmod.ui.company_book.12"), "", Msg.raw("warmod.ui.company_book.13"))
         : Icons.disabled(Msg.raw("warmod.ui.company_book.14"), com.warmod.i18n.Msg.raw(problem));
   }

   /**
    * Un clic en una pestaña: abre ese apartado, o lo vuelve a pintar si ya es el que está abierto.
    *
    * @return si la casilla era una pestaña
    */
   static boolean tabClick(NationMenu menu, Company company, int slot, ServerPlayer player, MenuScreen current) {
      WarState state = menu.state();
      switch (slot) {
         case TAB_CAMP -> {
            if (current instanceof CompanyNexusScreen) {
               menu.refresh();
            } else {
               menu.show(new CompanyNexusScreen());
            }
         }
         case TAB_MAIL -> {
            if (current instanceof CompanyMailScreen) {
               menu.refresh();
            } else {
               menu.show(new CompanyMailScreen());
            }
         }
         case TAB_CONTRACTS -> {
            if (ContractService.get().canContractFor(player.getUUID(), company) && !DemoMenu.blocked(state, player)) {
               var painter = menu.painter();
               ContractsMenu.open(player, state, company, () -> NationMenu.open(state, painter, player, company));
            }
         }
         case TAB_MEMBERS -> {
            if (current instanceof CompanyMembersScreen) {
               menu.refresh();
            } else if (Protection.hasPermission(state, company, player.getUUID(), Permission.MEMBERS_VIEW)) {
               menu.show(new CompanyMembersScreen());
            }
         }
         case TAB_STORAGE -> {
            if (!DemoMenu.blocked(state, player)) {
               com.warmod.company.CompanyService.get().openStorage(player, company);
            }
         }
         case TAB_CUSTOMIZE -> {
            if (current instanceof CompanyStyleScreen) {
               menu.refresh();
            } else if (Protection.hasPermission(state, company, player.getUUID(), Permission.CUSTOMIZE)) {
               // En el libro, la personalización con rueda de color y editor de estandartes; en el cofre, la de siempre.
               boolean book = !com.warmod.fancymenu.MenuMirror.guiFor(player, KEY_PREFIX + "personalizacion").isEmpty();
               menu.show(book ? new CompanyStyleScreen() : new CompanyCustomizeScreen());
            }
         }
         default -> {
            return false;
         }
      }

      return true;
   }

   /** El sonido de pasar página de un libro, solo para quien lo tiene abierto. */
   static void pageTurn(ServerPlayer player) {
      player.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.MASTER, 1.0F, 1.0F);
   }

   /**
    * Códigos de color para FancyMenu ({@code §g}, {@code §h}…): warMod los registra en el cliente y
    * cada uno toma el color de la misma posición de la paleta que lleva el objeto en su
    * {@code custom_data} ({@code warmod_colores}). Vanilla no los conoce y en el cofre no pintan nada.
    */
   public static final String COLOR_CODES = "ghijpqs";
   /**
    * Vuelve al color normal del texto: el cliente no le da color de paleta y pinta el de por defecto.
    * Hace falta porque {@code §r} no quita un color de estos, solo los de Minecraft.
    */
   public static final String PLAIN = "§t";
   public static final String PALETTE = "warmod_colores";
   /** Clave de {@code custom_data} con el color del contorno del nombre de un objeto. */
   public static final String OUTLINE = "warmod_contorno";

   /** Color de relleno: el elegido, o el de borde, o el del fondo del estandarte; null si nada. */
   public static Integer fill(Company company) {
      if (company.fillColor != null) {
         return company.fillColor;
      }

      return company.color != null ? company.color : bannerColor(company);
   }

   /** Color de borde: el elegido, o el de relleno oscurecido. */
   public static Integer border(Company company) {
      if (company.color != null) {
         return company.color;
      }

      Integer fill = fill(company);
      return fill == null ? null : darker(fill);
   }

   private static Integer bannerColor(Company company) {
      if (company.banner == null || company.banner.baseColor() == null) {
         return null;
      }

      return net.minecraft.world.item.DyeColor.byName(company.banner.baseColor(), net.minecraft.world.item.DyeColor.WHITE).getTextureDiffuseColor() & 0xFFFFFF;
   }

   static int darker(int rgb) {
      int r = (rgb >> 16 & 0xFF) * 45 / 100;
      int g = (rgb >> 8 & 0xFF) * 45 / 100;
      int b = (rgb & 0xFF) * 45 / 100;
      return r << 16 | g << 8 | b;
   }

   /**
    * El color de quien escribe con esa dirección: el de relleno de su compañía, nación o facción; un
    * jugador, el de su compañía o, si no tiene, el de su nación. Null si no tiene ninguno.
    */
   public static Integer colorOf(WarState state, com.warmod.mail.MailAddress address) {
      switch (address.kind()) {
         case COMPANY:
            return state.companies().all().stream().filter(c -> c.id.equals(address.id())).findFirst().map(CompanyBook::fill).orElse(null);
         case NATION:
            return state.zone(address.id()).map(z -> z.fillColor != null ? z.fillColor : z.color).orElse(null);
         case FACTION:
            return state.factions().stream().filter(f -> f.id.equals(address.id())).findFirst().map(f -> f.color).orElse(null);
         default:
            break;
      }

      java.util.UUID player;
      try {
         player = java.util.UUID.fromString(address.id());
      } catch (IllegalArgumentException e) {
         return null;
      }

      for (Company company : state.companies().all()) {
         if (company.everyone().contains(player)) {
            return fill(company);
         }
      }

      for (var zone : state.zones()) {
         if (zone.leaders.contains(player) || zone.members.contains(player)) {
            return zone.fillColor != null ? zone.fillColor : zone.color;
         }
      }

      return null;
   }

   /** Le pone al objeto un estandarte cualquiera (el de una nación), para que el libro lo pinte de pie. */
   static ItemStack withBanner(ItemStack stack, com.warmod.domain.BannerData banner) {
      String json = banner == null ? "" : new com.google.gson.Gson().toJson(banner);
      CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(NEXUS_BANNER, json));
      return stack;
   }

   /** Le pone al objeto el estandarte de la compañía, para que el libro pinte su nexo. */
   static ItemStack withNexusBanner(ItemStack stack, Company company) {
      String json = com.warmod.company.CompanyService.bannerJson(company);
      CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(NEXUS_BANNER, json));
      return stack;
   }
}
