package com.warmod.calendar;

/**
 * Una fecha del calendario, ya resuelta.
 *
 * <p>Antes esto guardaba solo el índice de subestación de Serene Seasons y derivaba el mes de él, lo
 * que obligaba a que los doce meses durasen exactamente lo mismo. Ahora el mes y el día son datos
 * gregorianos de verdad —30 o 31 días según el mes, 28 o 29 en febrero— y el índice de subestación
 * viaja aparte, porque ya no coinciden: una subestación de Serene Seasons es siempre una doceava
 * parte del ciclo, y los meses no.
 *
 * @param monthNumber      mes, 1 = enero
 * @param dayOfMonth       día del mes, desde 1
 * @param monthLengthDays  días que tiene <i>ese</i> mes en <i>ese</i> año
 * @param dayOfYear        día del año, contando desde el 1 de enero
 * @param yearLengthDays   365, o 366 si el año mostrado es bisiesto
 * @param subSeasonIndex   subestación de Serene Seasons, 0 = Inicios de Primavera
 * @param cycleDay         día in-game dentro del ciclo de estaciones, desde 1
 * @param cycleLengthDays  días in-game que dura un ciclo completo
 * @param cycleTicks       ticks del ciclo, tal cual los da Serene Seasons
 */
public record CalendarInfo(
   int monthNumber,
   int dayOfMonth,
   int monthLengthDays,
   int dayOfYear,
   int yearLengthDays,
   int subSeasonIndex,
   int cycleDay,
   int cycleLengthDays,
   int cycleTicks
) {
   private static final String[] MONTH_NAMES = {
      "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio", "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre"
   };
   private static final String[] SUB_SEASON_NAMES = {
      "Inicios de Primavera",
      "Mediados de Primavera",
      "Finales de Primavera",
      "Inicios de Verano",
      "Mediados de Verano",
      "Finales de Verano",
      "Inicios de Otoño",
      "Mediados de Otoño",
      "Finales de Otoño",
      "Inicios de Invierno",
      "Mediados de Invierno",
      "Finales de Invierno"
   };
   private static final String[] SEASON_NAMES = {"Primavera", "Verano", "Otoño", "Invierno"};

   public String monthName() {
      // Las tablas de arriba son la referencia; el nombre sale en el idioma del servidor.
      return com.warmod.i18n.Msg.raw("warmod.ui.month." + this.monthNumber);
   }

   public String subSeasonName() {
      return com.warmod.i18n.Msg.raw("warmod.ui.subseason." + this.subSeasonIndex);
   }

   public String seasonName() {
      return com.warmod.i18n.Msg.raw("warmod.ui.season." + this.subSeasonIndex / 3);
   }

   /** true si el año mostrado tiene 366 días. */
   public boolean leapYear() {
      return this.yearLengthDays == 366;
    }

   public String dateString(int year) {
      return String.format("%02d/%02d/%d", this.dayOfMonth, this.monthNumber, year);
   }
}
