package com.warmod.calendar;

import com.warmod.WarMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * La cuenta de días del calendario: <b>un día in-game es un día de calendario</b>.
 *
 * <p>Antes la fecha salía del ciclo de estaciones, y eso ataba el mes a la subestación de Serene
 * Seasons. Como las doce subestaciones miden todas lo mismo y los meses no (de 28 a 31 días), por ahí
 * el 1 a 1 era imposible: o los meses duraban todos igual, o la fecha avanzaba a saltos. Así que la
 * fecha lleva ahora su propia cuenta.
 *
 * <p>Es simplemente el día del mundo más un desplazamiento que se guarda en disco y que solo mueve
 * {@code /fecha set}. Y la conversión de esa cuenta a una fecha la hace {@link LocalDate}, o sea el
 * calendario gregoriano de la biblioteca estándar: meses de 30 y 31 días, febrero de 28 y de 29 en
 * los bisiestos, con la regla de los siglos incluida. No hay aritmética propia que pueda salir mal.
 *
 * <p>El día 0 es el <b>1 de marzo del año 1</b>, que es donde arrancaba el ciclo antes (subestación 0,
 * Inicios de Primavera), así que el punto de partida no cambia.
 */
public final class CalendarDays {
   /** Día 0 de la cuenta. Coincide con el arranque del ciclo de estaciones. */
   public static final LocalDate EPOCH = LocalDate.of(1, 3, 1);

   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

   private static Path file;
   private static long offset;

   private CalendarDays() {
   }

   public static void load(Path stateFile) {
      file = stateFile;
      offset = 0L;
      if (Files.exists(stateFile)) {
         try {
            State state = GSON.fromJson(Files.readString(stateFile, StandardCharsets.UTF_8), State.class);
            if (state != null) {
               offset = state.offset;
            }
         } catch (IOException | RuntimeException e) {
            WarMod.LOGGER.error("No se pudo leer {}; la fecha vuelve al 1 de marzo del año 1", stateFile, e);
         }
      }
   }

   /** La fecha que corresponde a ese día del mundo. */
   public static LocalDate dateFor(long totalWorldDay) {
      return EPOCH.plusDays(Math.max(0L, totalWorldDay + offset));
   }

   /** Mueve el calendario para que ese día del mundo caiga en la fecha pedida. Lo usa {@code /fecha set}. */
   public static void setDate(long totalWorldDay, LocalDate date) {
      offset = EPOCH.until(date, java.time.temporal.ChronoUnit.DAYS) - totalWorldDay;
      save();
   }

   private static void save() {
      if (file == null) {
         return;
      }

      try {
         Files.createDirectories(file.getParent());
         Files.writeString(file, GSON.toJson(new State(offset)), StandardCharsets.UTF_8);
      } catch (IOException e) {
         WarMod.LOGGER.error("No se pudo guardar {}", file, e);
      }
   }

   private record State(long offset) {
   }
}
