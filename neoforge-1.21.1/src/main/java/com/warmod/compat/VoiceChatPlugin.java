package com.warmod.compat;

import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;

/**
 * El plugin de warMod para Simple Voice Chat. SVC lo encuentra solo por la anotación, y solo si está
 * instalado: sin él esta clase no se carga nunca. Lo único que hace es quedarse con la API del
 * servidor para que {@link VoiceChatCompat} pueda crear y mover grupos.
 */
@ForgeVoicechatPlugin
public final class VoiceChatPlugin implements VoicechatPlugin {
   static volatile VoicechatServerApi api;

   @Override
   public String getPluginId() {
      return "warmod";
   }

   @Override
   public void registerEvents(EventRegistration registration) {
      registration.registerEvent(VoicechatServerStartedEvent.class, event -> api = event.getVoicechat());
      registration.registerEvent(VoicechatServerStoppedEvent.class, event -> api = null);
   }
}
