package com.warmod.client;

import com.warmod.WarMod;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.WeaponCategory;

/**
 * El modo de combate deja de ser una tecla: se enciende al empuñar un arma cuerpo a cuerpo y se apaga
 * al guardarla.
 *
 * <p>No hace falta desactivar la tecla de Epic Fight ni tocar su mapeo. Esto se ejecuta al final de
 * cada tick de cliente y deja el modo en el que corresponde, así que una pulsación se deshace dentro
 * del mismo tick, antes de dibujar nada: el resultado es que la tecla no hace nada, sin haber tenido
 * que pelearse con su gestión de entrada.
 *
 * <p>Qué cuenta como arma cuerpo a cuerpo sale de la <b>categoría</b> que Epic Fight le da al objeto,
 * no de una lista de ids. Así entra cualquier arma de cualquier mod que declare su categoría, sin
 * tener que enumerarlas. Pico, pala y azada tienen categoría en Epic Fight pero no están en la lista:
 * son herramientas, y empuñarlas no debería meterte en postura de combate.
 *
 * <p>Esto es lo que hacía <i>Epic Fight - Smart Items Addon</i>, pero al revés: su lista es de objetos
 * que <b>fuerzan</b> el modo vanilla, así que para dejar solo las armas habría que enumerar el resto
 * del juego. Con ese mod instalado los dos se pelearían cada tick; conviene quitarlo.
 */
public final class BattleModeSwitcher {
   private BattleModeSwitcher() {
   }

   /** Se llama en cada tick de cliente desde {@link WarModClient}. */
   public static void tick(Minecraft client) {
      if (client.player == null || client.level == null || !WarMod.config.epicFightAutoBattleMode) {
         return;
      }

      LocalPlayerPatch patch = EpicFightCapabilities.getEntityPatch(client.player, LocalPlayerPatch.class);
      if (patch == null) {
         return;
      }

      boolean wantsBattle = isMeleeWeapon(client.player.getMainHandItem());

      // Se comprueba antes de cambiar: toEpicFightMode y toVanillaMode reinician la animación, y
      // llamarlos cada tick dejaría al jugador congelado en el primer fotograma de la postura.
      if (wantsBattle && patch.isVanillaMode()) {
         patch.toEpicFightMode(true);
      } else if (!wantsBattle && patch.isEpicFightMode()) {
         patch.toVanillaMode(true);
      }
   }

   private static boolean isMeleeWeapon(ItemStack stack) {
      if (stack.isEmpty()) {
         return false;
      }

      CapabilityItem capability = EpicFightCapabilities.getItemStackCapability(stack);
      if (capability == null) {
         return false;
      }

      // Por la categoría efectiva: la declarada deja las hachas en «fist» (ver EpicFightCategories).
      WeaponCategory category = com.warmod.compat.EpicFightCategories.of(capability);
      if (category == null) {
         return false;
      }

      Set<String> wanted = WarMod.config.epicFightBattleModeCategories;
      for (String name : wanted) {
         WeaponCategory resolved = WeaponCategory.ENUM_MANAGER.get(name.toUpperCase(Locale.ROOT));
         if (resolved == category) {
            return true;
         }
      }

      return false;
   }
}
