package com.warmod.mixin;

import com.warmod.WarMod;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Streams Reflowing crea tantos hilos de muestreo de terreno como núcleos vea la JVM menos dos, con
 * prioridad mínima; pero en Linux Java ignora esa prioridad, así que compiten de igual a igual con el
 * hilo principal. En un host compartido la JVM puede ver todos los núcleos de la máquina.
 *
 * <p>Con {@code -Dwarmod.streamsSamplerThreads=N} se limitan a N. Sin la propiedad no cambia nada.
 */
@Mixin(targets = "dev.streamsreflowing.core.grid.LowResGrid", remap = false)
public class StreamsSamplerMixin {
   @Redirect(method = "<clinit>", at = @At(value = "INVOKE", target = "Ljava/lang/Runtime;availableProcessors()I"), require = 0)
   private static int warmod$samplerThreads(Runtime runtime) {
      int cores = runtime.availableProcessors();
      Integer wanted = Integer.getInteger("warmod.streamsSamplerThreads");
      if (wanted == null || wanted < 1) {
         return cores;
      }

      WarMod.LOGGER.info("Streams Reflowing: hilos de muestreo limitados a {} (la JVM ve {} núcleos)", wanted, cores);
      // El mod resta dos a lo que devuelve esto.
      return wanted + 2;
   }
}
