package com.warmod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;

/**
 * Lo que los paquetes del servidor hacen en el cliente y toca clases que solo existen en él.
 *
 * <p>Va aparte para que el servidor dedicado no tenga que cargarlas nunca: los manejadores de paquetes
 * se registran en los dos lados, pero solo llaman aquí al ejecutarse.
 */
public final class ClientHooks {
   private ClientHooks() {
   }

   public static void openChat(String text) {
      Minecraft.getInstance().setScreen(new ChatScreen(text));
   }

   public static void openSkillTree() {
      Minecraft.getInstance().setScreen(new SkillTreeScreen());
   }

   public static void setPartyLocator(java.util.List<com.warmod.party.PartyLocatorPayload.Point> points) {
      PartyLocatorBar.set(points);
   }
}
