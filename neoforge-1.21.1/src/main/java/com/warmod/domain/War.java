package com.warmod.domain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class War {
   public String id;
   public String attackerZoneId;
   public String attackerFactionId;
   public String defenderZoneId;
   public String defenderFactionId;
   /**
    * El motivo con el que se declaró la guerra. Es obligatorio al declararla y al unirse, y se
    * guarda para que la crónica pueda contar por qué empezó cada cosa, no solo quién contra quién.
    */
   public String casusBelli;
   public Set<String> attackerAllyZoneIds = new HashSet<>();
   public Set<String> defenderAllyZoneIds = new HashSet<>();
   /**
    * Frentes separados dentro de la misma guerra. Clave: id del participante que entró por su cuenta;
    * valor: el id de aquel a quien le declaró la guerra, que es lo que da nombre al frente.
    *
    * <p>Quien no figura aquí pelea en el frente original, el de la declaración que abrió la guerra.
    * Sirve para el caso de que una nación declare la guerra a otra que ya estaba en guerra: entra
    * contra ella y solo contra ella, sin volverse aliada de quien ya la estaba atacando.
    */
   public Map<String, String> fronts = new HashMap<>();
   /**
    * Zonas que se han salido de esta guerra. Una colonia entra en las guerras de su capital por
    * arrastre, y declarar la independencia es precisamente dejar de estar arrastrada.
    */
   public Set<String> secededZoneIds = new HashSet<>();
   /** Guerra de independencia: una colonia contra su propia capital. */
   public boolean independence;
   public War.Battle battle;
   // Simulacro: no transfiere territorio, no aplica efectos de capital perdida,
   // no se guarda en el historial ni se persiste al disco.
   public boolean practice;
   public List<War.PendingConquest> pendingConquests = new ArrayList<>();
   public Map<String, Integer> points = new HashMap<>();

   public void normalize() {
      if (this.attackerAllyZoneIds == null) {
         this.attackerAllyZoneIds = new HashSet<>();
      }

      if (this.defenderAllyZoneIds == null) {
         this.defenderAllyZoneIds = new HashSet<>();
      }

      if (this.pendingConquests == null) {
         this.pendingConquests = new ArrayList<>();
      }

      if (this.points == null) {
         this.points = new HashMap<>();
      }

      if (this.fronts == null) {
         this.fronts = new HashMap<>();
      }

      if (this.secededZoneIds == null) {
         this.secededZoneIds = new HashSet<>();
      }

      if (this.battle != null) {
         this.battle.normalize();
      }

      for (War.PendingConquest p : this.pendingConquests) {
         p.normalize();
      }
   }

   public static class Battle {
      public long startAt;
      public long durationMillis;
      public long captureMillis;
      public long cooldownMillis;
      public List<String> regions = new ArrayList<>();
      /**
       * El frente al que pertenece la batalla, o null para el original. Con varios atacantes que no
       * son aliados entre sí, cada batalla la pelean solo los suyos: los del otro frente no reciben
       * estandarte, no cuentan en el área de combate y no salen como participantes en el Dynmap.
       */
      public String front;
      public boolean started;

      void normalize() {
         if (this.regions == null) {
            this.regions = new ArrayList<>();
         }
      }
   }

   public static class PendingConquest {
      public String region;
      public String fromZoneId;
      public String factionId;
      public Set<Long> chunks = new HashSet<>();

      void normalize() {
         if (this.chunks == null) {
            this.chunks = new HashSet<>();
         }
      }
   }
}
