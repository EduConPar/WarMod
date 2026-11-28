package com.warmod.mixin;

import com.warmod.WarMod;
import dev.streamsreflowing.core.RiverEngine;
import dev.streamsreflowing.core.plate.PlateDomain;
import dev.streamsreflowing.core.plate.PlateKey;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Streams Reflowing adelanta el trazado de ríos por placas alrededor de cada jugador y en la dirección
 * en la que se mueve, en hilos de fondo. Con el mundo pregenerado eso acaba trazando placas enteras
 * donde no hay ni un chunk generado, y cada una cuesta minutos de CPU con terreno de Tectonic: en las
 * pruebas con jugadores simulados era un 15–30 % de la CPU del servidor, compitiendo con el hilo
 * principal.
 *
 * <p>Aquí se descartan solo esos encargos anticipados de placas donde el overworld no tiene todavía
 * ningún archivo de región en disco. Los que pide la generación de un chunk de verdad (prioridad -1)
 * pasan siempre: si alguien sale de lo generado, los ríos de esa zona se trazan al generarla, con
 * algo más de tirón en ese momento, en vez de por adelantado.
 */
@Mixin(targets = "dev.streamsreflowing.worldgen.StreamPrefetcher", remap = false)
public class StreamsPrefetchMixin {
   private static final int CHUNK_DEMAND = -1;
   /** Lado de un archivo de región en bloques. */
   private static final int REGION_BLOCKS = 512;
   /** Cada cuánto se vuelve a mirar el disco para una placa que no tenía nada generado. */
   private static final long RECHECK_MS = 30_000L;

   /** Placas con terreno ya generado: una vez generado, no deja de estarlo. */
   private static final Map<PlateKey, Boolean> warmod$generated = new ConcurrentHashMap<>();
   /** Placas sin terreno y cuándo se miró por última vez. */
   private static final Map<PlateKey, Long> warmod$emptySince = new ConcurrentHashMap<>();
   private static volatile boolean warmod$announced;

   // require = 0: el método es interno y ofuscado; si otra versión lo cambia, se pierde el ahorro, no el servidor.
   @Inject(
      method = "a(Ldev/streamsreflowing/core/RiverEngine;Ldev/streamsreflowing/core/plate/PlateKey;I)V",
      at = @At("HEAD"),
      cancellable = true,
      require = 0
   )
   private static void warmod$skipUngeneratedPlates(RiverEngine engine, PlateKey plate, int priority, CallbackInfo ci) {
      if (priority == CHUNK_DEMAND || warmod$generated.containsKey(plate)) {
         return;
      }

      long now = System.currentTimeMillis();
      Long checked = warmod$emptySince.get(plate);
      if (checked != null && now - checked < RECHECK_MS) {
         ci.cancel();
         return;
      }

      MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
      if (server == null) {
         return;
      }

      PlateDomain domain = new PlateDomain(((StreamsRiverEngineAccessor) (Object) engine).warmod$lattice(), plate);
      if (warmod$hasRegionFiles(server, domain)) {
         warmod$generated.put(plate, Boolean.TRUE);
         warmod$emptySince.remove(plate);
         return;
      }

      warmod$emptySince.put(plate, now);
      if (!warmod$announced) {
         warmod$announced = true;
         WarMod.LOGGER.info("Streams Reflowing: se omite el trazado anticipado de placas sin terreno generado (primera: {}, {})", plate.cx(), plate.cz());
      }

      ci.cancel();
   }

   /** ¿Hay algún archivo de región del overworld que se solape con la placa? */
   private static boolean warmod$hasRegionFiles(MinecraftServer server, PlateDomain domain) {
      Path regions = DimensionType.getStorageFolder(Level.OVERWORLD, server.getWorldPath(LevelResource.ROOT)).resolve("region");
      int minRx = Math.floorDiv(domain.minX, REGION_BLOCKS);
      int maxRx = Math.floorDiv(domain.maxX, REGION_BLOCKS);
      int minRz = Math.floorDiv(domain.minZ, REGION_BLOCKS);
      int maxRz = Math.floorDiv(domain.maxZ, REGION_BLOCKS);
      for (int rx = minRx; rx <= maxRx; rx++) {
         for (int rz = minRz; rz <= maxRz; rz++) {
            if (Files.isRegularFile(regions.resolve("r." + rx + "." + rz + ".mca"))) {
               return true;
            }
         }
      }

      return false;
   }
}
