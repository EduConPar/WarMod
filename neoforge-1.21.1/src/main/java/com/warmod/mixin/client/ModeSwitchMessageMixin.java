package com.warmod.mixin.client;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Quita el «Mode switching is disabled» que Epic Fight escribe en el chat cada vez que se pulsa R.
 *
 * <p>La tecla de cambiar de modo está apagada a propósito ({@code canSwitchPlayerMode = false} en la config
 * de warMod), porque el modo lo cambia {@code BattleModeSwitcher} según lo que se lleve en la mano. Pero la
 * R la comparten otras cosas —la rueda de emotes, JEI, los carros—, así que el aviso salía a todas horas
 * sin que nadie hubiera intentado cambiar de modo. Solo se tapa ese mensaje: la regla sigue igual.
 */
@Mixin(targets = "yesman.epicfight.client.events.engine.ControlEngine", remap = false)
public class ModeSwitchMessageMixin {
   // require = 0: es un método privado de Epic Fight; si cambia, vuelve el mensaje y nada más.
   @Redirect(
      method = "switchMode",
      at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent;addMessage(Lnet/minecraft/network/chat/Component;)V"),
      require = 0
   )
   private void warmod$silenceDisabledMessage(ChatComponent chat, Component message) {
   }
}
