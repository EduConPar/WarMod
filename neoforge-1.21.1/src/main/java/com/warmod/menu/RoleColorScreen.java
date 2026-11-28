package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.domain.Organization;
import com.warmod.domain.Permission;
import com.warmod.domain.NationRole;
import com.warmod.protection.Protection;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * El color de un rol, en su propia pantalla.
 *
 * <p>Son dieciséis lanas y en la pantalla de edición se comían dos filas enteras compitiendo con los
 * permisos, que es lo que de verdad se va a mirar. Aquí caben holgadas y con su nombre.
 */
public class RoleColorScreen implements MenuScreen {
   private static final int BACK = 45;
   private static final int FIRST = 19;

   /**
    * La lana de cada código de color del chat, en su orden (0-9, a-f).
    *
    * <p>No hay una lana por color: el chat trae parejas oscuro/claro del mismo tono y las lanas no.
    * Los pares §1/§9 y §4/§c comparten lana a propósito, porque la alternativa —meter una lana de
    * otro tono para desempatar— enseñaría un color que no es el que se va a ver en el texto. El
    * nombre de cada lana va escrito con su propio color, que es lo que los distingue.
    */
   private static final DyeColor[] SWATCHES = {
      DyeColor.BLACK,      // §0 negro
      DyeColor.BLUE,       // §1 azul oscuro
      DyeColor.GREEN,      // §2 verde oscuro
      DyeColor.CYAN,       // §3 turquesa
      DyeColor.RED,        // §4 rojo oscuro
      DyeColor.PURPLE,     // §5 morado
      DyeColor.ORANGE,     // §6 dorado
      DyeColor.LIGHT_GRAY, // §7 gris claro
      DyeColor.GRAY,       // §8 gris
      DyeColor.BLUE,       // §9 azul
      DyeColor.LIME,       // §a verde
      DyeColor.LIGHT_BLUE, // §b cian
      DyeColor.RED,        // §c rojo
      DyeColor.MAGENTA,    // §d rosa
      DyeColor.YELLOW,     // §e amarillo
      DyeColor.WHITE       // §f blanco
   };

   private static final String[] NAMES = {
      Msg.raw("warmod.ui.role_color.1"), Msg.raw("warmod.ui.role_color.2"), Msg.raw("warmod.ui.role_color.3"), Msg.raw("warmod.ui.role_color.4"), Msg.raw("warmod.ui.role_color.5"), Msg.raw("warmod.ui.role_color.6"),
      Msg.raw("warmod.ui.role_color.7"), Msg.raw("warmod.ui.role_color.8"), Msg.raw("warmod.ui.role_color.9"), Msg.raw("warmod.ui.role_color.10"), Msg.raw("warmod.ui.role_color.11"), Msg.raw("warmod.ui.role_color.12"), Msg.raw("warmod.ui.role_color.13"), Msg.raw("warmod.ui.role_color.14"), Msg.raw("warmod.ui.role_color.15"), Msg.raw("warmod.ui.role_color.16")
   };

   private final String roleId;

   public RoleColorScreen(String roleId) {
      this.roleId = roleId;
   }

   @Override
   public void build(NationMenu menu, Organization org) {
      for (int i = 0; i < NationMenu.SIZE; i++) {
         menu.container().setItem(i, Icons.filler());
      }

      NationRole role = org.roles().get(this.roleId);
      if (role == null) {
         menu.show(new RolesScreen());
         return;
      }

      menu.container().setItem(4, Icons.titled(Icons.roleItem(role), role.coloured(),
         List.of(Msg.raw("warmod.ui.role_color2.1"), Msg.raw("warmod.ui.role_color2.2"),
            "", Msg.raw("warmod.ui.role_color2.3"))));

      for (int i = 0; i < NationRole.COLORS.size(); i++) {
         String code = NationRole.COLORS.get(i);
         boolean current = code.equals(role.color);
         menu.container()
            .setItem(
               slotFor(i),
               Icons.of(wool(SWATCHES[i]), "§" + code + NAMES[i],
                  current ? Msg.raw("warmod.ui.role_color2.4") : Msg.raw("warmod.ui.role_color2.5"))
            );
      }

      menu.container().setItem(BACK, Icons.back());
   }

   /** Dos filas de ocho, centradas: dieciséis no caben en una fila de nueve. */
   private static int slotFor(int index) {
      return index < 8 ? FIRST + index : FIRST + 9 + (index - 8);
   }

   private static Item wool(DyeColor color) {
      return BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(color.getSerializedName() + "_wool"));
   }

   @Override
   public void onClick(NationMenu menu, Organization org, int slot, int button, ClickType input, ServerPlayer player) {
      if (slot == BACK) {
         menu.show(new RoleEditScreen(this.roleId));
         return;
      }

      if (!Protection.hasPermission(menu.state(), org, player.getUUID(), Permission.ROLES)) {
         return;
      }

      for (int i = 0; i < NationRole.COLORS.size(); i++) {
         if (slotFor(i) == slot) {
            menu.state().setRoleColor(org, this.roleId, NationRole.COLORS.get(i));
            menu.refresh();
            return;
         }
      }
   }
}
