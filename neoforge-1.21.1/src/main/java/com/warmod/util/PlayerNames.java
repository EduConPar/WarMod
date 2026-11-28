package com.warmod.util;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import com.mojang.authlib.GameProfile;

/**
 * El nombre de un jugador tal y como se lee en el chat.
 *
 * <p>Si hay LuckPerms, el chat suele llevar delante un prefijo de rango, y una lista de miembros que
 * no lo enseñe no se parece a lo que la gente ve. LuckPerms se consulta por reflexión a propósito:
 * es opcional, y atarse a su API obligaría a tenerlo instalado para que el mod arranque.
 */
public final class PlayerNames {
   private static boolean checked;
   private static Method getUserManager;
   private static Method getUser;
   private static Method getCachedData;
   private static Method getMetaData;
   private static Method getPrefix;
   private static Method getSuffix;
   private static Object luckPerms;
   /** Jugadores que no existen, con su nombre: los de los menús de ejemplo. */
   private static final java.util.Map<UUID, String> PLACEHOLDERS = new java.util.concurrent.ConcurrentHashMap<>();

   private PlayerNames() {
   }

   /** Da nombre a un jugador inventado, para que se lea como uno de verdad. */
   public static void placeholder(UUID id, String name) {
      PLACEHOLDERS.put(id, name);
   }

   /** El nombre suelto, sin adornos: el del perfil, o el uuid recortado si no se conoce. */
   public static String plain(MinecraftServer server, UUID id) {
      String invented = id == null ? null : PLACEHOLDERS.get(id);
      if (invented != null) {
         return invented;
      }

      if (server == null) {
         return shortId(id);
      }

      ServerPlayer online = server.getPlayerList().getPlayer(id);
      return online != null
         ? online.getGameProfile().getName()
         : server.getProfileCache().get(id).<String>map(GameProfile::getName).orElseGet(() -> shortId(id));
   }

   /** El nombre con el prefijo y el sufijo que LuckPerms le ponga, si es que hay LuckPerms. */
   public static String chatName(MinecraftServer server, UUID id) {
      String name = plain(server, id);
      Optional<String> prefix = meta(id, true);
      Optional<String> suffix = meta(id, false);
      if (prefix.isEmpty() && suffix.isEmpty()) {
         return "§f" + name;
      }

      return prefix.orElse("") + "§f" + name + suffix.orElse("");
   }

   private static Optional<String> meta(UUID id, boolean prefix) {
      if (!resolve()) {
         return Optional.empty();
      }

      try {
         Object userManager = getUserManager.invoke(luckPerms);
         Object user = getUser.invoke(userManager, id);
         if (user == null) {
            return Optional.empty();
         }

         Object metaData = getMetaData.invoke(getCachedData.invoke(user));
         Object value = (prefix ? getPrefix : getSuffix).invoke(metaData);
         String text = value == null ? null : value.toString();
         return text == null || text.isEmpty() ? Optional.empty() : Optional.of(legacy(text));
      } catch (ReflectiveOperationException | RuntimeException e) {
         return Optional.empty();
      }
   }

   /** LuckPerms escribe los colores con '&'; el juego los quiere con el símbolo de sección. */
   private static String legacy(String text) {
      return text.replace('&', '§');
   }

   private static synchronized boolean resolve() {
      if (checked) {
         return luckPerms != null;
      }

      checked = true;
      try {
         Class<?> provider = Class.forName("net.luckperms.api.LuckPermsProvider");
         Class<?> api = Class.forName("net.luckperms.api.LuckPerms");
         Class<?> userManager = Class.forName("net.luckperms.api.model.user.UserManager");
         Class<?> user = Class.forName("net.luckperms.api.model.user.User");
         Class<?> cachedData = Class.forName("net.luckperms.api.cacheddata.CachedDataManager");
         Class<?> metaData = Class.forName("net.luckperms.api.cacheddata.CachedMetaData");
         luckPerms = provider.getMethod("get").invoke(null);
         getUserManager = api.getMethod("getUserManager");
         getUser = userManager.getMethod("getUser", UUID.class);
         getCachedData = user.getMethod("getCachedData");
         getMetaData = cachedData.getMethod("getMetaData");
         getPrefix = metaData.getMethod("getPrefix");
         getSuffix = metaData.getMethod("getSuffix");
      } catch (ReflectiveOperationException | RuntimeException e) {
         // Sin LuckPerms se enseña el nombre pelado, que es exactamente lo que se ve en el chat.
         luckPerms = null;
      }

      return luckPerms != null;
   }

   private static String shortId(UUID id) {
      return id == null ? "?" : id.toString().substring(0, 8);
   }
}
