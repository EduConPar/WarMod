package com.warmod.domain;

import java.util.ArrayList;
import java.util.List;

public class WarRecord {
   public String warId;
   public String name;
   public long startedAt;
   public long endedAt;
   // Fecha del calendario in-game de WarMod en el momento de este evento (p.ej. "08/03/97"),
   // capturada al crear el registro. Null si WarMod no estaba instalado/activo en ese momento
   // (registros antiguos también lo tendrán null) — en ese caso solo se muestra la fecha real.
   public String startedAtServerDate;
   public String endedAtServerDate;
   public int totalDeaths;
   // Bando vencedor, tal y como se muestra en la crónica. Null mientras no se haya declarado.
   public String winner;
   /** Motivo con el que se declaró la guerra, tal cual lo escribió quien la declaró. */
   public String casusBelli;
   /**
    * Quién atacó y quién se defendió, por id y por nombre.
    *
    * <p>El id sirve para buscar la nación y sacar su estandarte; el nombre, para cuando ya no exista.
    * Los registros anteriores a esto los traen a null y se apañan partiendo {@link #name}, que
    * siempre se escribió como «atacante vs defensor».
    */
   public String attackerId;
   public String defenderId;
   public String attackerName;
   public String defenderName;
   /** Guerra de independencia: una colonia contra su capital. */
   public boolean independence;
   // Crónica escrita a mano por un admin. Si está presente sustituye al resumen generado.
   public WarRecord.BookRecord book;
   public List<String> participants = new ArrayList<>();
   public List<WarRecord.BattleRecord> battles = new ArrayList<>();
   public List<WarRecord.EventRecord> events = new ArrayList<>();

   public void normalize() {
      // Registros de antes de guardar los bandos: el nombre siempre fue «atacante vs defensor».
      if (this.attackerName == null && this.name != null && this.name.contains(" vs ")) {
         String[] sides = this.name.split(" vs ", 2);
         this.attackerName = sides[0].trim();
         this.defenderName = sides[1].trim();
      }

      if (this.book != null) {
         this.book.normalize();
      }

      if (this.participants == null) {
         this.participants = new ArrayList<>();
      }

      if (this.battles == null) {
         this.battles = new ArrayList<>();
      }

      if (this.events == null) {
         this.events = new ArrayList<>();
      }

      for (WarRecord.BattleRecord battle : this.battles) {
         battle.normalize();
      }
   }

   /** Contenido de un libro firmado, guardado como texto plano para que sobreviva al JSON. */
   public static class BookRecord {
      public String title;
      public String author;
      public List<String> pages = new ArrayList<>();

      void normalize() {
         if (this.pages == null) {
            this.pages = new ArrayList<>();
         }
      }
   }

   public static class BattleRecord {
      public String name;
      public long foughtAt;
      public String foughtAtServerDate;
      public long durationMillis;
      public int deaths;
      /**
       * Una batalla por la capital dura el doble y decide mucho más, así que se anota aparte en vez
       * de deducirlo de la duración: una batalla normal que se alargue no es lo mismo.
       */
      public boolean forCapital;
      /**
       * Lo remarcable que pasó durante la batalla: capitales tomadas, regiones conquistadas. Va aquí
       * y no solo en la crónica de la guerra porque lo que da sentido a una batalla es lo que se
       * ganó o se perdió en ella, y leerlo suelto en una lista de sucesos lo desconecta.
       */
      public List<String> highlights = new ArrayList<>();
      public List<String> participants = new ArrayList<>();

      void normalize() {
         if (this.participants == null) {
            this.participants = new ArrayList<>();
         }

         if (this.highlights == null) {
            this.highlights = new ArrayList<>();
         }
      }

      /** Cuánto tenía que durar: una hora, o dos si se peleaba una capital. */
      public long plannedMinutes() {
         return this.forCapital ? 120L : 60L;
      }

      /** Muertos por hora de pelea, que es lo que dice si fue encarnizada o un paseo. */
      public double deathsPerHour() {
         double minutes = Math.max(1.0, this.durationMillis / 60000.0);
         return this.deaths * 60.0 / minutes;
      }
   }

   public static class EventRecord {
      public long at;
      public String serverDate;
      public String message;

      public EventRecord() {
      }

      public EventRecord(long at, String serverDate, String message) {
         this.at = at;
         this.serverDate = serverDate;
         this.message = message;
      }
   }
}
