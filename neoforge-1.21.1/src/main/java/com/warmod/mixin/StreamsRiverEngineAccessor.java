package com.warmod.mixin;

import dev.streamsreflowing.core.RiverEngine;
import dev.streamsreflowing.core.plate.PlateLattice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** La retícula de placas de Streams Reflowing, que el motor guarda en un campo privado ({@code i} en la 2.13.1). */
@Mixin(value = RiverEngine.class, remap = false)
public interface StreamsRiverEngineAccessor {
   @Accessor(value = "i", remap = false)
   PlateLattice warmod$lattice();
}
