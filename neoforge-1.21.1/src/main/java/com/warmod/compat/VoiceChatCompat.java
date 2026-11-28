package com.warmod.compat;

import de.maxhenkel.voicechat.api.Group;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import java.util.UUID;

/**
 * Los grupos de voz de las parties. Solo se toca detrás de {@code WarMod.voiceChatLoaded}: se compila
 * contra la API de Simple Voice Chat y cargarla sin el mod revienta.
 *
 * <p>El grupo es privado (con contraseña aleatoria y oculto en la lista) y no persistente: cuando se
 * queda vacío, SVC lo borra solo, y a partir de ahí la party ya no tiene grupo al que meter a nadie.
 * Mover a alguien con la API se salta la contraseña, así que los miembros no la necesitan.
 */
public final class VoiceChatCompat {
   private VoiceChatCompat() {
   }

   /**
    * Crea el grupo de una party recién fundada y mete dentro al líder.
    *
    * @return el id del grupo, o null si no se crea: SVC aún no ha arrancado o el líder ya estaba en un
    *     grupo, y en ese caso la regla no se aplica.
    */
   public static UUID createGroup(UUID leader, String name) {
      VoicechatServerApi api = VoiceChatPlugin.api;
      if (api == null) {
         return null;
      }

      VoicechatConnection connection = api.getConnectionOf(leader);
      if (connection != null && connection.isInGroup()) {
         return null;
      }

      Group group = api.groupBuilder()
         .setName(name)
         .setPassword(UUID.randomUUID().toString())
         .setHidden(true)
         .setPersistent(false)
         .setType(Group.Type.NORMAL)
         .build();
      if (connection != null) {
         connection.setGroup(group);
      }

      return group.getId();
   }

   /** ¿Sigue existiendo ese grupo? Si no, la party ya no tiene grupo propio. */
   public static boolean exists(UUID groupId) {
      VoicechatServerApi api = VoiceChatPlugin.api;
      return api != null && api.getGroup(groupId) != null;
   }

   /** Mete al jugador en el grupo, salvo que ya esté en otro (o en ese). */
   public static void joinIfFree(UUID groupId, UUID player) {
      VoicechatServerApi api = VoiceChatPlugin.api;
      if (api == null) {
         return;
      }

      Group group = api.getGroup(groupId);
      VoicechatConnection connection = api.getConnectionOf(player);
      if (group != null && connection != null && !connection.isInGroup()) {
         connection.setGroup(group);
      }
   }

   /** Saca al jugador del grupo si está en ese; si se ha ido a otro, se le deja donde está. */
   public static void leaveIfIn(UUID groupId, UUID player) {
      VoicechatServerApi api = VoiceChatPlugin.api;
      if (api == null) {
         return;
      }

      VoicechatConnection connection = api.getConnectionOf(player);
      if (connection != null && connection.getGroup() != null && connection.getGroup().getId().equals(groupId)) {
         connection.setGroup(null);
      }
   }

   public static void remove(UUID groupId) {
      VoicechatServerApi api = VoiceChatPlugin.api;
      if (api != null && api.getGroup(groupId) != null) {
         api.removeGroup(groupId);
      }
   }
}
