package com.warmod.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lo que tienen en común una nación y una compañía: gente, roles con permisos y estandarte.
 *
 * <p>Existe para que los menús de miembros y roles sirvan a las dos sin duplicarlos. Todo lo que es
 * propio de una nación —territorio, colonias, facción, Dynmap— sigue estando solo en {@link Zone}.
 *
 * <p>Los métodos de rol viven aquí como {@code default} y no en cada clase porque la lógica es la
 * misma letra por letra; lo único que cambia es el catálogo de permisos que se reparte.
 */
public interface Organization {
   enum Kind {
      NATION,
      COMPANY
   }

   Kind kind();

   String id();

   String displayName();

   BannerData banner();

   void setBanner(BannerData banner);

   Set<UUID> leaders();

   Set<UUID> members();

   /** Roles por id. */
   Map<String, NationRole> roles();

   /** Qué rol lleva cada miembro. Quien no aparezca usa el rol por defecto. */
   Map<UUID, String> memberRoles();

   /** Permisos que la organización ha llegado a ver, para dar los nuevos de base sin pisar lo apagado a mano. */
   Set<String> knownPermissions();

   void setKnownPermissions(Set<String> known);

   /** El catálogo de permisos que se reparte en esta organización. */
   List<? extends Permission> permissionCatalog();

   /**
    * ¿Puede quedarse sin ningún líder propio? Una colonia sí, porque la gobierna su capital; una
    * nación independiente o una compañía no.
    */
   default boolean canBeLeaderless() {
      return false;
   }

   default boolean isInhabitant(UUID player) {
      return this.leaders().contains(player) || this.members().contains(player);
   }

   /** Toda organización tiene siempre los roles de base; se crean al vuelo si faltan. */
   default void ensureBaseRoles() {
      this.roles().computeIfAbsent(NationRole.LEADER_ID, k -> NationRole.leader(this.permissionCatalog()));
      this.roles().computeIfAbsent(NationRole.MEMBER_ID, k -> NationRole.member(this.permissionCatalog()));
      // El líder no se edita: aunque algo lo hubiera tocado en disco, vuelve a su sitio.
      NationRole leader = this.roles().get(NationRole.LEADER_ID);
      leader.rank = 0;
      leader.permissions = NationRole.leader(this.permissionCatalog()).permissions;
   }

   /**
    * Da al rol de base los permisos de base que no existían la última vez. Solo los que nunca se
    * habían visto: lo que se apagó a mano se queda apagado.
    */
   default void grantNewDefaults() {
      if (this.knownPermissions() == null) {
         this.setKnownPermissions(new HashSet<>());
      }

      NationRole member = this.roles().get(NationRole.MEMBER_ID);
      for (Permission permission : this.permissionCatalog()) {
         if (this.knownPermissions().add(permission.id()) && permission.memberDefault() && member != null) {
            member.permissions.add(permission.id());
         }
      }
   }

   /** El rol que lleva alguien. Quien manda lleva el de líder; el resto, el suyo o el de base. */
   default NationRole roleOf(UUID player) {
      this.ensureBaseRoles();
      this.grantNewDefaults();
      if (this.leaders().contains(player)) {
         return this.roles().get(NationRole.LEADER_ID);
      }

      NationRole role = this.roles().get(this.memberRoles().get(player));
      return role != null ? role : this.roles().get(NationRole.MEMBER_ID);
   }

   /** Los roles de arriba abajo, que es el orden en que se enseñan y en que se comparan. */
   default List<NationRole> rolesByRank() {
      this.ensureBaseRoles();
      this.grantNewDefaults();
      List<NationRole> ordered = new ArrayList<>(this.roles().values());
      ordered.sort(Comparator.comparingInt((NationRole r) -> r.rank).thenComparing(r -> r.displayName));
      return ordered;
   }

   /** ¿Tiene este jugador ese permiso por su rol? Solo cuenta a su gente; gobernar desde fuera va aparte. */
   default boolean hasPermission(UUID player, String permissionId) {
      return this.leaders().contains(player) || this.isInhabitant(player) && this.roleOf(player).has(permissionId);
   }
}
