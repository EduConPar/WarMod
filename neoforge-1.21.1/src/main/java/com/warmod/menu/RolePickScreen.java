package com.warmod.menu;

import com.warmod.domain.Organization;
import com.warmod.domain.Permission;
import com.warmod.domain.NationRole;
import com.warmod.i18n.Msg;
import com.warmod.protection.Protection;
import com.warmod.util.PlayerNames;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A qué rol se mueve a alguien. Solo salen los que están por debajo del de quien reparte, que es lo
 * que impide ascender a un igual o a uno mismo.
 */
public class RolePickScreen implements MenuScreen {
   private static final int BACK = 45;
   private static final int FIRST = 9;
   private static final int SLOTS = 27;

   private final UUID target;
   private final List<String> shown = new ArrayList<>();

   public RolePickScreen(UUID target) {
      this.target = target;
   }

   @Override
   public void build(NationMenu menu, Organization org) {
      for (int i = 0; i < NationMenu.SIZE; i++) {
         menu.container().setItem(i, Icons.filler());
      }

      this.shown.clear();
      var server = menu.player().level().getServer();
      NationRole current = org.roleOf(this.target);
      int viewerRank = viewerRank(menu, org);

      menu.container().setItem(4, Icons.playerHead(this.target, PlayerNames.chatName(server, this.target),
         List.of(Msg.raw("warmod.ui.role_pick.1") + current.coloured(),
            "",
            Msg.raw("warmod.ui.role_pick.2"))));

      List<ItemStack> cards = new ArrayList<>();
      for (NationRole role : org.rolesByRank()) {
         // El de mercenario no se reparte: lo pone un contrato.
         if (role.rank <= viewerRank || role.isMercenary()) {
            continue;
         }

         boolean isCurrent = role.id.equals(current.id);
         this.shown.add(role.id);
         List<String> lore = new ArrayList<>();
         lore.add(Msg.raw("warmod.ui.role_pick.3") + (role.rank + 1) + Msg.raw("warmod.ui.role_pick.4"));
         lore.add(isCurrent ? Msg.raw("warmod.ui.role_pick.5") : Msg.raw("warmod.ui.role_pick.6"));
         cards.add(Icons.titled(isCurrent ? Items.LIME_DYE : Items.GRAY_DYE, role.coloured(), lore));
      }

      for (int i = 0; i < cards.size() && i < SLOTS; i++) {
         menu.container().setItem(FIRST + i, cards.get(i));
      }

      menu.container().setItem(BACK, Icons.back());
   }

   /** El rango desde el que se reparte. Quien manda desde la capital reparte como si fuera líder. */
   private static int viewerRank(NationMenu menu, Organization org) {
      UUID viewer = menu.player().getUUID();
      if (!org.isInhabitant(viewer) && menu.state().canGovern(viewer, org)) {
         return 0;
      }

      return org.roleOf(viewer).rank;
   }

   @Override
   public void onClick(NationMenu menu, Organization org, int slot, int button, ClickType input, ServerPlayer player) {
      if (slot == BACK) {
         menu.show(new MembersScreen());
         return;
      }

      int index = slot - FIRST;
      if (index < 0 || index >= this.shown.size()) {
         return;
      }

      if (!Protection.hasPermission(menu.state(), org, player.getUUID(), Permission.MEMBERS_MANAGE)) {
         return;
      }

      String roleId = this.shown.get(index);
      if (roleId.equals(org.roleOf(this.target).id)) {
         return;
      }

      if (!menu.state().setMemberRole(org, this.target, roleId)) {
         player.sendSystemMessage(Msg.err("warmod.nation.role.err.last_leader"));
         return;
      }

      var server = player.level().getServer();
      player.sendSystemMessage(
         Msg.ok("warmod.nation.role.assigned", PlayerNames.plain(server, this.target), org.roles().get(roleId).displayName)
      );
      menu.show(new MembersScreen());
   }
}
