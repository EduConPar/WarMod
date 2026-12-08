package com.warmod.menu;

import com.warmod.domain.BannerData;
import com.warmod.domain.Company;
import com.warmod.domain.Organization;
import com.warmod.domain.Permission;
import com.warmod.dynmap.ColorUtil;
import com.warmod.fancymenu.MenuMirror;
import com.warmod.i18n.Msg;
import com.warmod.protection.Protection;
import com.warmod.state.CompanyBook;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/**
 * La personalización de la compañía como apartado del libro ({@code warmod:compania/libro/personalizacion}):
 * el estandarte a la izquierda, el nombre (se escribe en el libro y llega con {@code /pantalla texto
 * nombre …}) y los dos colores, que se eligen con la rueda del libro y llegan con {@code relleno …} o
 * {@code borde …}.
 *
 * <p>Con «Editar estandarte» el mismo apartado pasa a ser un editor de estandartes: un borrador que
 * empieza siendo el de la compañía, con su color de fondo y hasta {@link #MAX_LAYERS} capas, cada una
 * un dibujo de un color. Solo se guarda al pulsar «Guardar».
 *
 * <p>El libro de la nación usa esta misma pantalla ({@code warmod:nacion/libro/personalizacion}): sus
 * dos colores son los de su territorio en el mapa.
 *
 * <p>Sin FancyMenu, la compañía sigue con {@link CompanyCustomizeScreen}, que se usa con el cofre.
 */
public class CompanyStyleScreen implements MenuScreen {
   static final int NAME = 1;
   /** El color de relleno de ahora, en hexadecimal, para que el libro empiece la rueda en él. */
   static final int COLOR_SEED = 2;
   static final int PREVIEW = 13;
   static final int EDIT_BANNER = 31;

   // --- editor de estandarte ---
   /** Con un telar aquí, el apartado es el editor de estandartes. */
   static final int MODE = 9;
   static final int SELECTED_COLOR = 10;
   static final int[] DYES = {0, 1, 2, 3, 4, 5, 6, 7, 36, 37, 38, 39, 40, 41, 42, 43};
   static final int[] PATTERNS = {18, 19, 20, 21, 22, 23, 24, 25, 27, 28, 29, 30};
   static final int PAT_PREV = 31;
   static final int PAT_NEXT = 32;
   static final int SET_BASE = 34;
   static final int[] LAYERS = {45, 46, 47, 48, 49, 50};
   static final int SAVE = 51;
   static final int CANCEL = 52;
   static final int UNDO = 14;
   static final int MAX_LAYERS = LAYERS.length;
   /** El orden de los tintes, el del inventario creativo. */
   static final DyeColor[] DYE_ORDER = {
      DyeColor.WHITE, DyeColor.LIGHT_GRAY, DyeColor.GRAY, DyeColor.BLACK, DyeColor.BROWN, DyeColor.RED, DyeColor.ORANGE, DyeColor.YELLOW,
      DyeColor.LIME, DyeColor.GREEN, DyeColor.CYAN, DyeColor.LIGHT_BLUE, DyeColor.BLUE, DyeColor.PURPLE, DyeColor.MAGENTA, DyeColor.PINK
   };

   private boolean opened;
   private boolean editing;
   private String draftBase = "white";
   private final List<BannerData.Layer> draftLayers = new ArrayList<>();
   private DyeColor color = DyeColor.BLACK;
   private int patternPage;
   private int patternPages = 1;
   private final List<String> shownPatterns = new ArrayList<>();

   @Override
   public String fancyMenuKey() {
      return "libro/personalizacion";
   }

   @Override
   public void build(NationMenu menu, Organization org) {

      for (int i = 0; i < NationMenu.SIZE; i++) {
         menu.container().setItem(i, Icons.filler());
      }

      if (!this.opened) {
         this.opened = true;
         com.warmod.menu.CompanyBook.pageTurn(menu.player());
      }

      if (org instanceof Company company) {
         com.warmod.menu.CompanyBook.tabs(menu, company);
      }

      if (this.editing) {
         this.editor(menu);
         return;
      }

      var registries = menu.player().level().registryAccess();
      BannerData banner = org.banner();
      ItemStack name = Icons.of(Items.NAME_TAG, org.displayName(), Msg.raw("warmod.ui.company_style.1"), "", Msg.raw("warmod.ui.company_style.2"));
      menu.container().setItem(NAME, variable(name, "pantalla_texto_nombre"));
      Integer fill = fillOf(org);
      ItemStack seed = Icons.of(Items.PAPER, String.format("%06X", (fill == null ? 0x4A1A5E : fill) & 0xFFFFFF),
         Msg.raw("warmod.ui.company_style.3") + CustomizeScreen.hex(rawFill(org)), Msg.raw("warmod.ui.company_style.4") + CustomizeScreen.hex(rawBorder(org)));
      menu.container().setItem(COLOR_SEED, variable(seed, "color_elegido"));
      ItemStack preview = Icons.banner(banner, registries, Msg.raw("warmod.ui.company_style.5"), List.of(banner == null ? Msg.raw("warmod.ui.company_style.6") : Msg.raw("warmod.ui.company_style.7")));
      CustomData.update(DataComponents.CUSTOM_DATA, preview,
         tag -> tag.putString(com.warmod.menu.CompanyBook.NEXUS_BANNER, banner == null ? "" : new com.google.gson.Gson().toJson(banner)));
      menu.container().setItem(PREVIEW, preview);
      if (canEdit(menu, org)) {
         menu.container().setItem(EDIT_BANNER, Icons.of(Items.LOOM, Msg.raw("warmod.ui.company_style.8"), Msg.raw("warmod.ui.company_style.9")));
      }
   }

   /** El color de relleno tal cual está guardado, sea de compañía o de nación; null si no tiene. */
   private static Integer rawFill(Organization org) {
      return org instanceof Company company ? company.fillColor : org instanceof com.warmod.domain.Zone zone ? zone.fillColor : null;
   }

   private static Integer rawBorder(Organization org) {
      return org instanceof Company company ? company.color : org instanceof com.warmod.domain.Zone zone ? zone.color : null;
   }

   /** El relleno con el que empieza la rueda: el de la compañía con sus apaños, o el de la nación en el mapa. */
   private static Integer fillOf(Organization org) {
      if (org instanceof Company company) {
         return com.warmod.menu.CompanyBook.fill(company);
      }

      return rawFill(org) != null ? rawFill(org) : rawBorder(org);
   }

   /** El editor: el borrador en grande, los tintes, los dibujos de la página y las capas que lleva. */
   private void editor(NationMenu menu) {
      var registries = menu.player().level().registryAccess();
      menu.container().setItem(MODE, Icons.of(Items.LOOM, Msg.raw("warmod.ui.company_style.10")));
      BannerData draft = new BannerData(this.draftBase, List.copyOf(this.draftLayers));
      ItemStack preview = Icons.banner(draft, registries, Msg.raw("warmod.ui.company_style.5"), List.of("§7" + this.draftLayers.size() + Msg.raw("warmod.ui.company_style.11") + MAX_LAYERS + Msg.raw("warmod.ui.company_style.12")));
      CustomData.update(DataComponents.CUSTOM_DATA, preview,
         tag -> tag.putString(com.warmod.menu.CompanyBook.NEXUS_BANNER, new com.google.gson.Gson().toJson(draft)));
      menu.container().setItem(PREVIEW, preview);

      for (int i = 0; i < DYES.length; i++) {
         DyeColor dye = DYE_ORDER[i];
         menu.container().setItem(DYES[i], Icons.of(dyeItem(dye), "§f" + dye.getSerializedName(),
            dye == this.color ? Msg.raw("warmod.ui.company_style.13") : Msg.raw("warmod.ui.company_style.14")));
      }

      menu.container().setItem(SELECTED_COLOR, Icons.of(dyeItem(this.color), Msg.raw("warmod.ui.company_style.15") + this.color.getSerializedName()));
      menu.container().setItem(SET_BASE, Icons.of(Items.WHITE_BANNER, Msg.raw("warmod.ui.company_style.16"), Msg.raw("warmod.ui.company_style.17")));

      // Los dibujos, cada uno ya pintado del color elegido sobre el fondo del borrador.
      List<String> all = patterns(menu);
      this.patternPages = Math.max(1, (all.size() + PATTERNS.length - 1) / PATTERNS.length);
      this.patternPage = Math.min(this.patternPage, this.patternPages - 1);
      int from = this.patternPage * PATTERNS.length;
      this.shownPatterns.clear();
      boolean full = this.draftLayers.size() >= MAX_LAYERS;
      for (int i = 0; i < PATTERNS.length && from + i < all.size(); i++) {
         String pattern = all.get(from + i);
         this.shownPatterns.add(pattern);
         BannerData sample = new BannerData(this.draftBase, List.of(new BannerData.Layer(pattern, this.color.getSerializedName())));
         menu.container().setItem(PATTERNS[i], Icons.banner(sample, registries, "§f" + pattern.replace('_', ' '),
            List.of(full ? Msg.raw("warmod.ui.company_style.18") + MAX_LAYERS + Msg.raw("warmod.ui.company_style.12") : Msg.raw("warmod.ui.company_style.19"))));
      }

      if (this.patternPage > 0) {
         menu.container().setItem(PAT_PREV, Icons.of(Items.ARROW, Msg.raw("warmod.ui.company_style.20")));
      }

      if (this.patternPage < this.patternPages - 1) {
         menu.container().setItem(PAT_NEXT, Icons.of(Items.ARROW, Msg.raw("warmod.ui.company_style.21")));
      }

      for (int i = 0; i < this.draftLayers.size(); i++) {
         BannerData one = new BannerData(this.draftBase, List.of(this.draftLayers.get(i)));
         menu.container().setItem(LAYERS[i], Icons.banner(one, registries, Msg.raw("warmod.ui.company_style.22") + (i + 1),
            List.of("§7" + this.draftLayers.get(i).pattern().replace('_', ' ') + " · " + this.draftLayers.get(i).color(), "", Msg.raw("warmod.ui.company_style.23"))));
      }

      menu.container().setItem(SAVE, Icons.of(Items.LIME_DYE, Msg.raw("warmod.ui.company_style.24"), Msg.raw("warmod.ui.company_style.25")));
      menu.container().setItem(CANCEL, Icons.of(Items.BARRIER, Msg.raw("warmod.ui.company_style.26"), Msg.raw("warmod.ui.company_style.27")));
      if (!this.draftLayers.isEmpty()) {
         menu.container().setItem(UNDO, Icons.of(Items.ARROW, Msg.raw("warmod.ui.company_style.28")));
      }
   }

   /** Los dibujos de Minecraft, salvo el fondo liso, en el orden del registro. */
   private static List<String> patterns(NationMenu menu) {
      List<String> out = new ArrayList<>();
      menu.player().level().registryAccess().lookup(Registries.BANNER_PATTERN).ifPresent(lookup -> lookup.listElements().forEach(holder -> {
         ResourceLocation id = holder.key().location();
         if (id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) && !id.getPath().equals("base")) {
            out.add(id.getPath());
         }
      }));
      return out;
   }

   private static net.minecraft.world.item.Item dyeItem(DyeColor dye) {
      return BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(dye.getSerializedName() + "_dye"));
   }

   /** Un objeto que dice al libro qué variable de FancyMenu poner con su nombre (ver MenuMirrorClient). */
   private static ItemStack variable(ItemStack stack, String name) {
      CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(MenuMirror.VARIABLE, name));
      return stack;
   }

   private static boolean canEdit(NationMenu menu, Organization org) {
      return Protection.hasPermission(menu.state(), org, menu.player().getUUID(), Permission.CUSTOMIZE);
   }

   @Override
   public void onClick(NationMenu menu, Organization org, int slot, int button, ClickType input, ServerPlayer player) {

      if (org instanceof Company company && com.warmod.menu.CompanyBook.tabClick(menu, company, slot, player, this)) {
         return;
      }

      if (!canEdit(menu, org)) {
         return;
      }

      if (!this.editing) {
         if (slot == EDIT_BANNER) {
            this.editing = true;
            BannerData banner = org.banner();
            this.draftBase = banner == null || banner.baseColor() == null ? "white" : banner.baseColor();
            this.draftLayers.clear();
            if (banner != null) {
               this.draftLayers.addAll(banner.layers().subList(0, Math.min(MAX_LAYERS, banner.layers().size())));
            }

            this.patternPage = 0;
            com.warmod.menu.CompanyBook.pageTurn(player);
            menu.refresh();
         } else if (slot == NAME) {
            this.promptName(menu, org, player);
         }

         return;
      }

      for (int i = 0; i < DYES.length; i++) {
         if (DYES[i] == slot) {
            this.color = DYE_ORDER[i];
            menu.refresh();
            return;
         }
      }

      for (int i = 0; i < PATTERNS.length; i++) {
         if (PATTERNS[i] == slot && i < this.shownPatterns.size()) {
            if (this.draftLayers.size() < MAX_LAYERS) {
               this.draftLayers.add(new BannerData.Layer(this.shownPatterns.get(i), this.color.getSerializedName()));
               menu.refresh();
            }

            return;
         }
      }

      for (int i = 0; i < LAYERS.length; i++) {
         if (LAYERS[i] == slot && i < this.draftLayers.size()) {
            this.draftLayers.remove(i);
            menu.refresh();
            return;
         }
      }

      switch (slot) {
         case SET_BASE -> {
            this.draftBase = this.color.getSerializedName();
            menu.refresh();
         }
         case PAT_PREV, PAT_NEXT -> {
            this.patternPage = Math.max(0, Math.min(this.patternPages - 1, this.patternPage + (slot == PAT_NEXT ? 1 : -1)));
            menu.refresh();
         }
         case UNDO -> {
            if (!this.draftLayers.isEmpty()) {
               this.draftLayers.remove(this.draftLayers.size() - 1);
               menu.refresh();
            }
         }
         case SAVE -> {
            org.setBanner(new BannerData(this.draftBase, List.copyOf(this.draftLayers)));
            menu.state().markChanged();
            this.editing = false;
            player.sendSystemMessage(Msg.ok("warmod.company.banner.saved", org.displayName()));
            com.warmod.menu.CompanyBook.pageTurn(player);
            menu.refresh();
         }
         case CANCEL -> {
            this.editing = false;
            com.warmod.menu.CompanyBook.pageTurn(player);
            menu.refresh();
         }
         default -> {
         }
      }
   }

   /** En el cofre, el nombre con un cuadro de texto; en el libro se escribe arriba a la derecha. */
   private void promptName(NationMenu menu, Organization org, ServerPlayer player) {
      var state = menu.state();
      var painter = menu.painter();
      String origin = menu.originId();
      Runnable back = () -> {
         if (org instanceof Company company) {
            NationMenu.open(state, painter, player, company, new CompanyStyleScreen());
         } else if (org instanceof com.warmod.domain.Zone zone) {
            NationMenu.open(state, painter, player, zone, new CompanyStyleScreen(), origin);
         }
      };
      TextPrompt.open(player, Msg.raw("warmod.ui.company_style.29"), org.displayName(), List.of(Msg.raw("warmod.ui.company_style.30")), text -> {
         rename(state, org, player, text);
         back.run();
      }, back);
   }

   private static void rename(com.warmod.state.WarState state, Organization org, ServerPlayer player, String name) {
      String trimmed = name.trim();
      if (trimmed.isEmpty() || trimmed.equals(org.displayName())) {
         return;
      }

      if (org instanceof com.warmod.domain.Zone zone) {
         state.rename(zone, trimmed);
         player.sendSystemMessage(Msg.ok("warmod.nation.renamed", trimmed));
         return;
      }

      Company company = (Company)org;
      CompanyBook.Result result = state.companies().rename(company, trimmed);
      if (result == CompanyBook.Result.OK) {
         player.sendSystemMessage(Msg.ok("warmod.company.renamed", trimmed));
      } else {
         player.sendSystemMessage(Msg.err("warmod.company.create.err.name_taken", trimmed));
      }
   }

   /** Lo que manda el libro: {@code nombre <texto>}, {@code relleno <hex>} o {@code borde <hex>}. */
   @Override
   public void onText(NationMenu menu, Organization org, String text, ServerPlayer player) {
      if (!canEdit(menu, org)) {
         return;
      }

      int space = text.indexOf(' ');
      String what = space < 0 ? text : text.substring(0, space);
      String value = space < 0 ? "" : text.substring(space + 1).trim();
      switch (what) {
         case "nombre" -> rename(menu.state(), org, player, value);
         case "relleno", "borde" -> {
            OptionalInt parsed = ColorUtil.parse(value);
            if (parsed.isEmpty()) {
               player.sendSystemMessage(Msg.err("warmod.err.bad_color", value));
               return;
            }

            boolean fill = what.equals("relleno");
            if (org instanceof com.warmod.domain.Zone zone) {
               // Los colores de una nación son los de su territorio en el mapa.
               menu.state().setColor(zone, fill ? null : parsed.getAsInt(), fill ? parsed.getAsInt() : null);
            } else if (org instanceof Company company) {
               if (fill) {
                  company.fillColor = parsed.getAsInt();
               } else {
                  company.color = parsed.getAsInt();
               }

               menu.state().markChanged();
            }

            player.sendSystemMessage(Msg.ok(what.equals("relleno") ? "warmod.nation.color.fill.ok" : "warmod.nation.color.border.ok",
               org.displayName(), ColorUtil.toHex(parsed.getAsInt())));
         }
         default -> {
            return;
         }
      }

      menu.refresh();
   }
}
