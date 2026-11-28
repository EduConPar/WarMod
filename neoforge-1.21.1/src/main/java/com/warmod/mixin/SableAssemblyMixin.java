package com.warmod.mixin;

import com.warmod.company.CompanyService;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lleva el nexo con los bloques que lo sostienen cuando Sable los convierte en nave.
 *
 * <p>Sable pasa bloques a una parcela nueva en dos casos: al montar una nave con bloques del mundo y
 * al partirse una nave en trozos. En los dos solo arrastra cuadros y cosas colgadas; el nexo se
 * quedaría flotando donde estaba. Con esto va con el bloque que pisa: si montan una nave debajo de un
 * campamento, el campamento sube a bordo, y si la nave se parte, el nexo sigue en su trozo.
 */
@Mixin(value = SubLevelAssemblyHelper.class, remap = false)
public class SableAssemblyMixin {
   // require = 0: si una versión de Sable cambia este método, se pierde solo el arrastre del nexo, no el servidor.
   @Inject(method = "moveOtherStuff", at = @At("HEAD"), require = 0)
   private static void warmod$carryNexus(
      ServerLevel level, SubLevelAssemblyHelper.AssemblyTransform transform, Iterable<BlockPos> blocks, BoundingBox3ic bounds, CallbackInfo ci
   ) {
      CompanyService service = CompanyService.get();
      if (service != null) {
         service.onShipAssembly(level, transform::apply, blocks, bounds.toAABB());
      }
   }
}
