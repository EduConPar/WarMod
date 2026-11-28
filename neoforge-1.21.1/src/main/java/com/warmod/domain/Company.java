package com.warmod.domain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Una compañía de mercenarios: gente con roles y estandarte, como una nación, pero sin territorio fijo.
 *
 * <p>No es una {@link Zone} a propósito. Las naciones se recorren en decenas de sitios —el mapa, las
 * guerras, las facciones, las colonias— y una compañía no debe aparecer en ninguno. Siendo otra clase,
 * no hay forma de que se cuele en ellos por un filtro olvidado.
 */
public class Company implements Organization {
   public String id;
   public String displayName;
   public BannerData banner;
   /**
    * Colores de la compañía, como los de una nación: el de relleno pinta su nombre y el de borde su
    * contorno en el libro. Null si no se han elegido; entonces salen del estandarte.
    */
   public Integer color;
   public Integer fillColor;
   public long createdAt;
   public Set<UUID> leaders = new HashSet<>();
   public Set<UUID> members = new HashSet<>();
   public Map<String, NationRole> roles = new HashMap<>();
   public Map<UUID, String> memberRoles = new HashMap<>();
   public Set<String> knownPermissions = new HashSet<>();
   /**
    * Última vez que se vio conectado a cada miembro, en milisegundos. Si nadie de la compañía entra en
    * el plazo de inactividad, la compañía se disuelve.
    */
   public Map<UUID, Long> lastSeen = new HashMap<>();

   // --- campamento -------------------------------------------------------------------------------
   /** Dónde está plantado el nexo, o null si ahora mismo no hay ninguno. */
   public Nexus nexus;
   /**
    * El almacén del nexo: 54 casillas, cada una la pila codificada en texto (vacía = cadena vacía).
    * Vive en la compañía y no en la entidad, así que retirar el nexo y plantarlo en otro sitio no
    * pierde nada.
    */
   public List<String> storage = new ArrayList<>();
   /**
    * Hasta cuándo tiene la compañía para volver a plantar el nexo, en milisegundos. 0 si no corre
    * ningún plazo. Si vence sin nexo, la compañía se disuelve con lo que tuviera.
    */
   public long relocateDeadline;
   /** Si el plazo corre porque le rompieron el nexo, y no porque lo retiraran ellos. */
   public boolean nexusDestroyed;
   /** Antes de esta hora no se puede retirar el nexo recién plantado. */
   public long moveCooldownUntil;

   /**
    * El sitio del nexo. En tierra, el área protegida son los 3×3 chunks con el del nexo en el centro;
    * a bordo de una nave, la nave entera y ningún chunk.
    */
   public static class Nexus {
      /** Id de dimensión, p. ej. {@code minecraft:overworld}. */
      public String dimension;
      public double x;
      public double y;
      public double z;
      public int chunkX;
      public int chunkZ;
      public long placedAt;
      /** La entidad que lo representa, para encontrarla al retirarlo. */
      public String entityUuid;
      /**
       * La nave de Create Aeronautics en la que va, o null si está en tierra. Con nave, las
       * coordenadas son las del último sitio del mundo donde se le vio, que cambian según navega.
       */
      public String ship;

      public Nexus() {
      }

      public Nexus(String dimension, double x, double y, double z, long placedAt) {
         this.dimension = dimension;
         this.x = x;
         this.y = y;
         this.z = z;
         this.chunkX = (int)Math.floor(x) >> 4;
         this.chunkZ = (int)Math.floor(z) >> 4;
         this.placedAt = placedAt;
      }

      public boolean mobile() {
         return this.ship != null;
      }

      /** Apunta dónde está ahora. @return si ha cambiado de chunk */
      public boolean moveTo(double x, double y, double z) {
         int oldX = this.chunkX;
         int oldZ = this.chunkZ;
         this.x = x;
         this.y = y;
         this.z = z;
         this.chunkX = (int)Math.floor(x) >> 4;
         this.chunkZ = (int)Math.floor(z) >> 4;
         return oldX != this.chunkX || oldZ != this.chunkZ;
      }

      /** ¿Cae este chunk dentro del campamento? Un nexo en una nave no tiene campamento en tierra. */
      public boolean covers(String dimension, int chunkX, int chunkZ) {
         return !this.mobile() && this.dimension.equals(dimension) && Math.abs(chunkX - this.chunkX) <= 1 && Math.abs(chunkZ - this.chunkZ) <= 1;
      }

      /** Los nueve chunks del campamento, empaquetados como {@link ChunkKey}. */
      public List<Long> area() {
         List<Long> keys = new ArrayList<>(9);
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               keys.add(ChunkKey.pack(this.chunkX + dx, this.chunkZ + dz));
            }
         }

         return keys;
      }
   }

   public Company() {
   }

   public Company(String id, String displayName, UUID leader, long now) {
      this.id = id;
      this.displayName = displayName;
      this.createdAt = now;
      this.leaders.add(leader);
      this.lastSeen.put(leader, now);
   }

   /** Toda la gente de la compañía, líderes incluidos. */
   public Set<UUID> everyone() {
      Set<UUID> all = new HashSet<>(this.leaders);
      all.addAll(this.members);
      return all;
   }

   /** La última vez que se vio a cualquiera de la compañía. */
   public long lastActivity() {
      long latest = this.createdAt;
      for (UUID id : this.everyone()) {
         latest = Math.max(latest, this.lastSeen.getOrDefault(id, 0L));
      }

      return latest;
   }

   @Override
   public Kind kind() {
      return Kind.COMPANY;
   }

   @Override
   public String id() {
      return this.id;
   }

   @Override
   public String displayName() {
      return this.displayName;
   }

   @Override
   public BannerData banner() {
      return this.banner;
   }

   @Override
   public void setBanner(BannerData banner) {
      this.banner = banner;
   }

   @Override
   public Set<UUID> leaders() {
      return this.leaders;
   }

   @Override
   public Set<UUID> members() {
      return this.members;
   }

   @Override
   public Map<String, NationRole> roles() {
      return this.roles;
   }

   @Override
   public Map<UUID, String> memberRoles() {
      return this.memberRoles;
   }

   @Override
   public Set<String> knownPermissions() {
      return this.knownPermissions;
   }

   @Override
   public void setKnownPermissions(Set<String> known) {
      this.knownPermissions = known;
   }

   @Override
   public List<CompanyPermission> permissionCatalog() {
      return CompanyPermission.catalog();
   }

   public void normalize() {
      if (this.leaders == null) {
         this.leaders = new HashSet<>();
      }

      if (this.members == null) {
         this.members = new HashSet<>();
      }

      if (this.roles == null) {
         this.roles = new HashMap<>();
      }

      this.roles.values().forEach(NationRole::normalize);
      if (this.memberRoles == null) {
         this.memberRoles = new HashMap<>();
      }

      if (this.lastSeen == null) {
         this.lastSeen = new HashMap<>();
      }

      if (this.storage == null) {
         this.storage = new ArrayList<>();
      }

      this.ensureBaseRoles();
      this.grantNewDefaults();
   }
}
