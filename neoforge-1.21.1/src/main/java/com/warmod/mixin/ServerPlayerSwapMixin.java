package com.warmod.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.warmod.fancymenu.MenuMirror;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Pasar de un menú a otro dentro del libro que pinta el cliente, sin cerrar el primero en el cliente.
 *
 * <p>Al abrir un menú con otro abierto, vanilla manda cerrar el viejo: el cliente se queda un momento
 * sin pantalla, se ve el mundo y el ratón vuelve al centro. En el libro eso pasa al cambiar de pestaña.
 * Aquí el viejo se cierra solo en el servidor y el cliente cambia una pantalla por la otra.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerSwapMixin {
   @WrapOperation(
      method = "openMenu(Lnet/minecraft/world/MenuProvider;Ljava/util/function/Consumer;)Ljava/util/OptionalInt;",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;closeContainer()V"))
   private void warmod$swapInBook(ServerPlayer player, Operation<Void> close) {
      if (MenuMirror.inNativeBook(player)) {
         player.doCloseContainer();
      } else {
         close.call(player);
      }
   }
}
