package com.warmod.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.warmod.WarMod;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.nodes.PermissionDynamicContext;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Deja entrar a los jugadores cuando LuckPerms todavía no puede responder.
 *
 * <p>Al colocar a un jugador, {@code PlayerList.placeNewPlayer} le manda el árbol de comandos, y para
 * eso evalúa el {@code requires()} de cada nodo. Cualquier mod que ahí consulte la
 * {@link PermissionAPI} —en este servidor, Custom Time Cycle— acaba en LuckPerms, que aún no ha
 * inicializado la capability de ese jugador: la inicializa en {@code PlayerLoggedInEvent}, que
 * NeoForge dispara <b>después</b> de ese punto. LuckPerms lanza entonces «Capability has not been
 * initialised», {@code placeNewPlayer} revienta y el servidor desconecta con el motivo genérico
 * «Invalid player data». No es un fallo de los datos del jugador y no depende de qué permisos tenga
 * concedidos: la excepción salta al consultar, no al responder, así que nadie puede entrar.
 *
 * <p>La salida es que cada nodo de permiso lleva su propio resolutor por defecto, el que se usaría si
 * no hubiera ningún gestor de permisos instalado (normalmente, «¿eres op?»). Si el gestor no puede
 * contestar todavía, se responde con eso en vez de tirar la conexión. Solo actúa cuando la
 * alternativa era el crash, así que en marcha normal no cambia ningún permiso; y en ese instante del
 * login nadie está ejecutando comandos, solo se está decidiendo qué nodos verá en el autocompletado,
 * que se recalculan en cuanto LuckPerms termina.
 *
 * <p>Va contra la API de NeoForge y no contra LuckPerms ni Custom Time Cycle a propósito: así vale
 * para cualquier mod que caiga en lo mismo y sobrevive a que actualicen cualquiera de los dos.
 */
@Mixin(value = PermissionAPI.class, remap = false)
public class PermissionApiFallbackMixin {
   private static volatile boolean warmod$announced;

   @WrapMethod(method = "getPermission")
   private static <T> T warmod$fallbackWhenUninitialised(
      ServerPlayer player, PermissionNode<T> node, PermissionDynamicContext<?>[] context, Operation<T> original
   ) {
      try {
         return original.call(player, node, context);
      } catch (IllegalStateException e) {
         if (!warmod$announced) {
            warmod$announced = true;
            WarMod.LOGGER.warn(
               "El gestor de permisos no puede resolver {} todavía (jugador {}); se usa el permiso por defecto del nodo. Normal durante el login.",
               node.getNodeName(), player.getGameProfile().getName(), e
            );
         }

         return node.getDefaultResolver().resolve(player, player.getUUID(), context);
      }
   }
}
