package com.warmod.client;

import yesman.epicfight.api.client.event.EpicFightClientEventHooks;

/**
 * Que Epic Fight deje dibujar el busto a Minecraft.
 *
 * <p>Epic Fight sustituye el modelo de todos los jugadores por el suyo, y con una figura que no está en el
 * mundo falla: el giro del cuerpo se queda a 0 y las armaduras de GeckoLib (las de mago de Iron's
 * Spellbooks) pierden el torso. Su evento {@code VALIDATE_PLAYER_MODEL_TO_RENDER} deja decir «este no».
 *
 * <p>Se compila contra Epic Fight: solo se carga si está instalado.
 */
public final class EpicFightBustCompat {
   private EpicFightBustCompat() {
   }

   public static void register() {
      EpicFightClientEventHooks.Render.VALIDATE_PLAYER_MODEL_TO_RENDER.registerEvent(event -> {
         if (event.getPlayerPatch().getOriginal() instanceof BustMannequin) {
            event.setShouldRender(false);
         }
      });
   }
}
