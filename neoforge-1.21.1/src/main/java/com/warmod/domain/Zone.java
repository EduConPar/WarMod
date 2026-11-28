package com.warmod.domain;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Zone implements Organization {
   public String id;
   public String displayName;
   public String world;
   public MarkerRef marker;
   public Set<UUID> leaders = new HashSet<>();
   public Set<UUID> members = new HashSet<>();
   // Color del borde del área en Dynmap (su atributo 'color').
   public Integer color;
   // Color del relleno en Dynmap (su atributo 'fillcolor'). Si es null se usa el del borde, que es
   // como se comportaban las zonas cuando ambos eran el mismo valor.
   public Integer fillColor;
   public String parentZoneId;
   /**
    * Una zona abandonada es puro decorado: se pinta en el mapa como cualquier otra pero nadie la
    * gobierna. No entra en guerras, no se une a facciones y no admite ni echa a nadie.
    */
   public boolean abandoned;
   public String factionId;
   public BannerData banner;
   public String capitalRegion;
   public Set<Long> chunks = new HashSet<>();
   public Map<String, Set<Long>> regions = new HashMap<>();

   /**
    * Depósito de la protección, en hierro equivalente. No es una fecha: se consume a un ritmo que
    * depende de cuántos chunks haya, así que ampliar el territorio acorta lo que queda sin tener que
    * recalcular nada. A cero, el territorio deja de estar protegido.
    */
   public double protectionFuel;
   /** Última vez que se descontó del depósito, para poder consumirlo aunque el servidor esté parado. */
   public long protectionUpdatedAt;
   /**
    * Protección gratis de nación recién fundada, en chunk-días: se gasta un chunk-día por chunk y día,
    * así que con un chunk dura tantos días como vale y con nueve, la novena parte. Se gasta antes que
    * el depósito pagado. Hacerse colonia o renunciar a ella la deja a cero.
    */
   public double starterProtection;
   /** Cuándo se fundó, para la gracia contra la guerra. 0 en las naciones de antes: esas no tienen gracia. */
   public long foundedAt;

   /** Roles de la nación, por id. */
   public Map<String, NationRole> roles = new HashMap<>();
   /** Qué rol lleva cada miembro. Quien no aparezca usa el rol por defecto. */
   public Map<UUID, String> memberRoles = new HashMap<>();
   /**
    * Los permisos que esta zona ha llegado a ver alguna vez.
    *
    * <p>Sirve para distinguir dos cosas que en el fichero se ven igual: que el líder apagara un
    * permiso a propósito, y que el permiso no existiera cuando se guardó. Sin esto, añadir un
    * permiso nuevo dejaría a los miembros de las naciones ya creadas sin él —y si es de los de base,
    * como abrir cofres, de un día para otro no podrían.
    */
   public Set<String> knownPermissions = new HashSet<>();

   public Zone() {
   }

   public Zone(String id, String displayName, String world, MarkerRef marker, UUID leader) {
      this.id = id;
      this.displayName = displayName;
      this.world = world;
      this.marker = marker;
      this.leaders.add(leader);
   }

   public boolean isColony() {
      return this.parentZoneId != null;
   }

   public boolean isAbandoned() {
      return this.abandoned;
   }

   // --- Organization -----------------------------------------------------------------------------
   // La lógica de roles (roleOf, rolesByRank, ensureBaseRoles...) vive en Organization, compartida
   // con las compañías. Aquí solo se exponen los campos.

   @Override
   public Kind kind() {
      return Kind.NATION;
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
   public List<NationPermission> permissionCatalog() {
      return NationPermission.catalog();
   }

   /** Una colonia puede quedarse sin líder propio: la gobierna su capital. */
   @Override
   public boolean canBeLeaderless() {
      return this.isColony();
   }

   public void normalize() {
      if (this.leaders == null) {
         this.leaders = new HashSet<>();
      }

      if (this.members == null) {
         this.members = new HashSet<>();
      }

      if (this.chunks == null) {
         this.chunks = new HashSet<>();
      }

      if (this.regions == null) {
         this.regions = new HashMap<>();
      }

      if (this.roles == null) {
         this.roles = new HashMap<>();
      }

      this.roles.values().forEach(NationRole::normalize);
      if (this.memberRoles == null) {
         this.memberRoles = new HashMap<>();
      }

      this.ensureBaseRoles();
      this.grantNewDefaults();

      // Zonas guardadas antes de separar borde y relleno: se fija el relleno al color que ya tenían.
      // Sin esto el relleno no tendría valor propio y acabaría siguiendo al borde cada vez que se
      // cambiara, que es justo lo que se quiere evitar al separarlos.
      if (this.fillColor == null && this.color != null) {
         this.fillColor = this.color;
      }
   }
}
