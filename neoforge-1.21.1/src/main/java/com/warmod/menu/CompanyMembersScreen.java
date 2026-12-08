package com.warmod.menu;

import com.warmod.domain.Company;
import com.warmod.domain.NationRole;
import com.warmod.domain.Organization;
import com.warmod.domain.Permission;
import com.warmod.fancymenu.MenuMirror;
import com.warmod.i18n.Msg;
import com.warmod.protection.Protection;
import com.warmod.state.WarState;
import com.warmod.util.PlayerNames;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Los miembros de la compañía, como apartado del libro ({@code warmod:compania/libro/miembros}), y los
 * de la nación en el suyo ({@code warmod:nacion/libro/miembros}), que es la misma página sin las pestañas
 * de la compañía: la
 * lista a la derecha, y a la izquierda el elegido de cuerpo entero, con lo que lleva su personaje, su
 * clase, su nivel y su rol. Desde ahí se le cambia el rol (la lista pasa a enseñar los roles que se le
 * pueden dar) o se le expulsa, con confirmación.
 *
 * <p>Lo que lleva sale del jugador si está conectado, y si no, de su ficha del mundo: con el mod de
 * personajes, es la del último personaje con el que jugó.
 *
 * <p>Las reglas son las de {@link MembersScreen}: solo se toca a quien lleva un rol por debajo del
 * tuyo, y solo se reparten roles por debajo del tuyo.
 */
public class CompanyMembersScreen implements MenuScreen {
   /**
    * Cuál de las filas está elegida: polvo de piedra luminosa, con el número de fila de cantidad. Tiene
    * que ser algo que se apile: el contenedor recorta la cantidad al máximo de la pila (un catalejo,
    * siempre 1).
    */
   static final int SELECTED_ROW = 0;
   /** La cabeza del elegido (de ahí sale su skin) y, detrás, lo que lleva puesto. */
   static final int PROFILE = 1;
   static final EquipmentSlot[] EQUIPMENT = {
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
   };
   static final int NAME = 10;
   static final int CLASS = 11;
   static final int ROLE = 12;
   static final int[] ROWS = {13, 14, 15, 16, 22, 23, 24, 25};
   /** Con una etiqueta, la lista enseña los roles que se le pueden dar al elegido. */
   static final int MODE = 18;
   static final int MANAGE_ROLES = 29;
   static final int CHANGE_ROLE = 31;
   static final int KICK = 33;
   /** Cualquier clic que no sea un botón cancela la confirmación; el libro usa esta casilla. */
   static final int CANCEL = 36;
   static final int LIST_PREV = 40;
   static final int LIST_NEXT = 42;
   private static final int BACK = 45;

   private UUID selected;
   private boolean pickingRole;
   private boolean armedKick;
   private int page;
   private int pages = 1;
   private final List<UUID> shownMembers = new ArrayList<>();
   private final List<String> shownRoles = new ArrayList<>();
   private boolean opened;

   @Override
   public String fancyMenuKey() {
      return "libro/miembros";
   }

   @Override
   public void build(NationMenu menu, Organization org) {
      Organization company = org;
      for (int i = 0; i < NationMenu.SIZE; i++) {
         menu.container().setItem(i, Icons.filler());
      }

      if (!this.opened) {
         this.opened = true;
         CompanyBook.pageTurn(menu.player());
      }

      if (company instanceof Company book) {
         CompanyBook.tabs(menu, book);
      }

      MinecraftServer server = menu.player().server;
      if (this.selected != null && !company.isInhabitant(this.selected)) {
         this.selected = null;
         this.pickingRole = false;
         this.armedKick = false;
      }

      if (this.pickingRole && this.selected != null) {
         this.roleList(menu, company);
      } else {
         this.pickingRole = false;
         this.memberList(menu, company, server);
      }

      if (this.selected != null) {
         this.selectedCard(menu, company, server);
      }

      if (Protection.hasPermission(menu.state(), company, menu.player().getUUID(), Permission.ROLES)) {
         menu.container().setItem(MANAGE_ROLES, Icons.of(Items.WRITABLE_BOOK, Msg.raw("warmod.ui.company_members.1"),
            Msg.raw("warmod.ui.company_members.2"), Msg.raw("warmod.ui.company_members.3"), "", Msg.raw("warmod.ui.company_members.4")));
      } else {
         menu.container().setItem(MANAGE_ROLES, Icons.disabled(Msg.raw("warmod.ui.company_members.5"), Msg.raw("warmod.ui.company_members.6")));
      }

      menu.container().setItem(BACK, Icons.back());
   }

   /** Los miembros: líderes primero y luego por nombre, de ocho en ocho. */
   private void memberList(NationMenu menu, Organization company, MinecraftServer server) {
      List<UUID> all = new ArrayList<>(company.leaders());
      for (UUID id : company.members()) {
         if (!all.contains(id)) {
            all.add(id);
         }
      }

      all.sort(Comparator.<UUID>comparingInt(id -> company.leaders().contains(id) ? 0 : 1)
         .thenComparing(id -> PlayerNames.plain(server, id).toLowerCase(Locale.ROOT)));
      this.pages = Math.max(1, (all.size() + ROWS.length - 1) / ROWS.length);
      this.page = Math.min(this.page, this.pages - 1);
      int from = this.page * ROWS.length;
      this.shownMembers.clear();
      this.shownMembers.addAll(all.subList(from, Math.min(all.size(), from + ROWS.length)));
      boolean canManage = Protection.hasPermission(menu.state(), company, menu.player().getUUID(), Permission.MEMBERS_MANAGE);
      for (int i = 0; i < this.shownMembers.size(); i++) {
         UUID id = this.shownMembers.get(i);
         NationRole role = company.roleOf(id);
         boolean online = server.getPlayerList().getPlayer(id) != null;
         List<String> lore = new ArrayList<>();
         lore.add(Msg.raw("warmod.ui.company_members.7") + role.coloured());
         lore.add(online ? Msg.raw("warmod.ui.company_members.8") : Msg.raw("warmod.ui.company_members.9"));
         lore.add("");
         lore.add(Msg.raw("warmod.ui.company_members.10"));
         if (canManage && this.outranks(menu, company, id)) {
            lore.add(Msg.raw("warmod.ui.company_members.11"));
         }

         // En el libro, debajo del nombre, el rol.
         menu.container().setItem(ROWS[i], MenuMirror.withScreenText(Icons.playerHead(id, PlayerNames.plain(server, id), lore), role.coloured()));
         if (id.equals(this.selected)) {
            ItemStack marker = Icons.of(Items.GLOWSTONE_DUST, Msg.raw("warmod.ui.company_members.12") + PlayerNames.plain(server, id));
            marker.setCount(i + 1);
            menu.container().setItem(SELECTED_ROW, marker);
         }
      }

      this.pager(menu);
   }

   /** Los roles que se le pueden dar al elegido: los que están por debajo del de quien mira. */
   private void roleList(NationMenu menu, Organization company) {
      menu.container().setItem(MODE, Icons.of(Items.NAME_TAG, Msg.raw("warmod.ui.company_members.13")));
      int viewerRank = viewerRank(menu, company);
      NationRole current = company.roleOf(this.selected);
      List<NationRole> roles = new ArrayList<>();
      for (NationRole role : company.rolesByRank()) {
         // El de mercenario no se reparte: lo pone un contrato.
         if (role.rank > viewerRank && !role.isMercenary()) {
            roles.add(role);
         }
      }

      this.pages = Math.max(1, (roles.size() + ROWS.length - 1) / ROWS.length);
      this.page = Math.min(this.page, this.pages - 1);
      int from = this.page * ROWS.length;
      this.shownRoles.clear();
      for (int i = 0; i < ROWS.length && from + i < roles.size(); i++) {
         NationRole role = roles.get(from + i);
         this.shownRoles.add(role.id);
         boolean isCurrent = role.id.equals(current.id);
         List<String> lore = new ArrayList<>();
         if (role.description != null) {
            lore.add("§7" + role.description);
         }

         lore.add(Msg.raw("warmod.ui.company_members.14") + (role.rank + 1) + Msg.raw("warmod.ui.company_members.15"));
         lore.add(isCurrent ? Msg.raw("warmod.ui.company_members.16") : Msg.raw("warmod.ui.company_members.17"));
         // En el libro, debajo del nombre, su descripción; «§r» y no vacío, que FancyMenu escribiría «0».
         menu.container().setItem(ROWS[i], MenuMirror.withScreenText(Icons.titled(Icons.roleItem(role), role.coloured(), lore),
            role.description == null ? "§r" : role.description));
         if (isCurrent) {
            // El que lleva ahora se marca como la fila elegida.
            ItemStack marker = Icons.of(Items.GLOWSTONE_DUST, Msg.raw("warmod.ui.company_members.18") + role.coloured());
            marker.setCount(i + 1);
            menu.container().setItem(SELECTED_ROW, marker);
         }
      }

      menu.container().setItem(CHANGE_ROLE, Icons.of(Items.ARROW, Msg.raw("warmod.ui.company_members.19"), Msg.raw("warmod.ui.company_members.20")));
      this.pager(menu);
   }

   private void pager(NationMenu menu) {
      if (this.page > 0) {
         menu.container().setItem(LIST_PREV, Icons.of(Items.ARROW, Msg.raw("warmod.ui.company_members.21")));
      }

      if (this.page < this.pages - 1) {
         menu.container().setItem(LIST_NEXT, Icons.of(Items.ARROW, Msg.raw("warmod.ui.company_members.22")));
      }
   }

   /** La ficha del elegido: cabeza (para la skin), equipo, nombre, clase y nivel, y rol; y sus botones. */
   private void selectedCard(NationMenu menu, Organization company, MinecraftServer server) {
      UUID id = this.selected;
      String name = PlayerNames.plain(server, id);
      menu.container().setItem(PROFILE, Icons.playerHead(id, name, List.of(Msg.raw("warmod.ui.company_members.23"))));
      ItemStack[] worn = equipment(server, id);
      for (int i = 0; i < EQUIPMENT.length; i++) {
         menu.container().setItem(PROFILE + 1 + i, worn[i]);
      }

      var invented = DemoMenu.person(id);
      String classLabel = invented.map(DemoMenu.Person::classLabel).orElseGet(() ->
         com.warmod.classes.ClassStore.get(id).map(c -> com.warmod.api.CharacterApi.classLabel(c.id).orElse(c.id)).orElse(Msg.raw("warmod.ui.company_members.24")));
      int level = invented.map(DemoMenu.Person::level).orElseGet(() -> com.warmod.skills.SkillManager.earnedPoints(com.warmod.skills.SkillStore.get(id)));
      menu.container().setItem(NAME, Icons.of(Items.NAME_TAG, name));
      menu.container().setItem(CLASS, Icons.of(Items.BOOK, classLabel + Msg.raw("warmod.ui.company_members.25") + level));
      menu.container().setItem(ROLE, Icons.of(Items.LEATHER_HELMET, company.roleOf(id).coloured()));

      if (this.pickingRole) {
         return;
      }

      boolean canManage = Protection.hasPermission(menu.state(), company, menu.player().getUUID(), Permission.MEMBERS_MANAGE);
      if (!canManage || !this.outranks(menu, company, id)) {
         // Se ven, pero apagados, con el motivo.
         String reason = !canManage ? Msg.raw("warmod.ui.company_members.26")
            : id.equals(menu.player().getUUID()) ? Msg.raw("warmod.ui.company_members.27") : Msg.raw("warmod.ui.company_members.28");
         menu.container().setItem(CHANGE_ROLE, Icons.disabled(Msg.raw("warmod.ui.company_members.29"), reason));
         menu.container().setItem(KICK, Icons.disabled(Msg.raw("warmod.ui.company_members.30"), reason));
         return;
      }

      menu.container().setItem(CHANGE_ROLE, Icons.of(Items.NAME_TAG, Msg.raw("warmod.ui.company_members.31"), Msg.raw("warmod.ui.company_members.32")));
      ItemStack kick = Icons.of(this.armedKick ? Items.BARRIER : Items.IRON_DOOR, this.armedKick ? Msg.raw("warmod.ui.company_members.33") : Msg.raw("warmod.ui.company_members.34"),
         Msg.raw(ofNation(company, "warmod.ui.company_members.35")), "", this.armedKick ? Msg.raw("warmod.ui.company_members.36") : Msg.raw("warmod.ui.company_members.37"));
      // El panel de confirmación del libro.
      menu.container().setItem(KICK, this.armedKick ? MenuMirror.withScreenText(kick,
         name + Msg.raw(ofNation(company, "warmod.ui.company_members.38"))) : kick);
   }

   /** Lo que lleva puesto: del jugador si está conectado; si no, de su ficha del mundo. Vacío si no hay. */
   static ItemStack[] equipment(MinecraftServer server, UUID id) {
      // La gente de los menús de ejemplo no tiene ficha: lleva lo que se le inventó.
      var invented = DemoMenu.person(id);
      if (invented.isPresent()) {
         return invented.get().equipment();
      }

      ItemStack[] out = new ItemStack[EQUIPMENT.length];
      java.util.Arrays.fill(out, ItemStack.EMPTY);
      ServerPlayer online = server.getPlayerList().getPlayer(id);
      if (online != null) {
         for (int i = 0; i < EQUIPMENT.length; i++) {
            out[i] = online.getItemBySlot(EQUIPMENT[i]).copy();
         }

         return out;
      }

      Path file = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(id + ".dat");
      if (!Files.isRegularFile(file)) {
         return out;
      }

      try {
         CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
         HolderLookup.Provider registries = server.registryAccess();
         int selectedSlot = tag.getInt("SelectedItemSlot");
         ListTag inventory = tag.getList("Inventory", Tag.TAG_COMPOUND);
         for (int i = 0; i < inventory.size(); i++) {
            CompoundTag entry = inventory.getCompound(i);
            int slot = entry.getByte("Slot");
            int index = switch (slot) {
               case 103 -> 0;
               case 102 -> 1;
               case 101 -> 2;
               case 100 -> 3;
               case -106 -> 5;
               default -> slot == selectedSlot ? 4 : -1;
            };
            if (index >= 0) {
               out[index] = ItemStack.parse(registries, entry).orElse(ItemStack.EMPTY);
            }
         }
      } catch (java.io.IOException | RuntimeException e) {
         com.warmod.WarMod.LOGGER.warn("No se pudo leer lo que lleva {} de su ficha", id, e);
      }

      return out;
   }

   /** ¿Manda quien mira sobre este otro? Solo se toca a quien lleva un rol más bajo. */
   private boolean outranks(NationMenu menu, Organization company, UUID target) {
      UUID viewer = menu.player().getUUID();
      if (viewer.equals(target)) {
         return false;
      }

      // Quien gobierna desde la capital manda sobre toda la colonia.
      if (!company.isInhabitant(viewer) && menu.state().canGovern(viewer, company)) {
         return true;
      }

      return company.roleOf(viewer).rank < company.roleOf(target).rank;
   }

   private static int viewerRank(NationMenu menu, Organization company) {
      UUID viewer = menu.player().getUUID();
      // Quien gobierna desde la capital reparte todos los roles de la colonia.
      return !company.isInhabitant(viewer) && menu.state().canGovern(viewer, company) ? -1 : company.roleOf(viewer).rank;
   }

   @Override
   public void onClick(NationMenu menu, Organization org, int slot, int button, ClickType input, ServerPlayer player) {
      Organization company = org;
      if (company instanceof Company book && CompanyBook.tabClick(menu, book, slot, player, this)) {
         return;
      }

      WarState state = menu.state();
      boolean canManage = Protection.hasPermission(state, company, player.getUUID(), Permission.MEMBERS_MANAGE);
      switch (slot) {
         case BACK -> menu.show(menu.home());
         case MANAGE_ROLES -> {
            if (Protection.hasPermission(state, company, player.getUUID(), Permission.ROLES)) {
               // En el libro, su propio apartado de roles; en el cofre, la lista de siempre.
               boolean book = company instanceof Company ? !MenuMirror.guiFor(player, CompanyBook.KEY_PREFIX + "roles").isEmpty()
                  : MenuMirror.inNativeBook(player);
               menu.show(book ? new CompanyRolesScreen() : new RolesScreen());
            }
         }
         case LIST_PREV, LIST_NEXT -> {
            this.page = Math.max(0, Math.min(this.pages - 1, this.page + (slot == LIST_NEXT ? 1 : -1)));
            this.armedKick = false;
            menu.refresh();
         }
         case CHANGE_ROLE -> {
            this.armedKick = false;
            if (this.pickingRole) {
               this.pickingRole = false;
               this.page = 0;
            } else if (this.selected != null && canManage && this.outranks(menu, company, this.selected)) {
               this.pickingRole = true;
               this.page = 0;
            }

            menu.refresh();
         }
         case KICK -> {
            if (this.selected == null || !canManage || !this.outranks(menu, company, this.selected)) {
               return;
            }

            if (!this.armedKick) {
               this.armedKick = true;
               menu.refresh();
               return;
            }

            this.armedKick = false;
            UUID target = this.selected;
            WarState.KickResult result = state.kick(company, target);
            MinecraftServer server = player.server;
            if (result == WarState.KickResult.OK) {
               player.sendSystemMessage(Msg.ok("warmod.nation.kick.ok", PlayerNames.plain(server, target), company.displayName()));
               this.selected = null;
            } else if (result == WarState.KickResult.MERCENARY) {
               player.sendSystemMessage(Msg.err("warmod.contract.err.mercenary_kick", PlayerNames.plain(server, target)));
            } else if (result == WarState.KickResult.IS_LEADER) {
               player.sendSystemMessage(Msg.err("warmod.nation.kick.is_leader", PlayerNames.plain(server, target)));
            }

            menu.refresh();
         }
         default -> {
            int index = indexOf(slot);
            if (index < 0) {
               if (this.armedKick) {
                  this.armedKick = false;
                  menu.refresh();
               }

               return;
            }

            this.armedKick = false;
            if (this.pickingRole) {
               this.pickRole(menu, company, index, player);
            } else if (index < this.shownMembers.size()) {
               this.selected = this.shownMembers.get(index);
               CompanyBook.pageTurn(player);
               menu.refresh();
            }
         }
      }
   }

   private void pickRole(NationMenu menu, Organization company, int index, ServerPlayer player) {
      if (index >= this.shownRoles.size() || this.selected == null
         || !Protection.hasPermission(menu.state(), company, player.getUUID(), Permission.MEMBERS_MANAGE)
         || !this.outranks(menu, company, this.selected)) {
         return;
      }

      String roleId = this.shownRoles.get(index);
      if (!roleId.equals(company.roleOf(this.selected).id)) {
         if (!menu.state().setMemberRole(company, this.selected, roleId)) {
            player.sendSystemMessage(Msg.err("warmod.nation.role.err.last_leader"));
            return;
         }

         player.sendSystemMessage(Msg.ok("warmod.nation.role.assigned",
            PlayerNames.plain(player.server, this.selected), company.roles().get(roleId).displayName));
      }

      this.pickingRole = false;
      this.page = 0;
      menu.refresh();
   }

   /** La clave de un texto que nombra a la compañía, o la suya propia si la página es de una nación. */
   static String ofNation(Organization org, String key) {
      return org.kind() == Organization.Kind.COMPANY ? key : key + ".nation";
   }

   private static int indexOf(int slot) {
      for (int i = 0; i < ROWS.length; i++) {
         if (ROWS[i] == slot) {
            return i;
         }
      }

      return -1;
   }
}
