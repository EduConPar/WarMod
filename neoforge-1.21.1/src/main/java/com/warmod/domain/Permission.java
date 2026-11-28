package com.warmod.domain;

import java.util.List;

/**
 * Un permiso que se reparte por roles, sea de una nación o de una compañía.
 *
 * <p>Los roles guardan sus permisos como texto por su {@link #id()}, así que dos catálogos distintos
 * pueden convivir sin tocar {@link NationRole}. Los que existen en los dos lados —ver y administrar
 * miembros, invitar, roles, personalizar— comparten id a propósito: las pantallas de miembros y roles
 * preguntan por esos ids y sirven igual para una nación que para una compañía.
 */
public interface Permission {
   String MEMBERS_VIEW = "members_view";
   String MEMBERS_MANAGE = "members_manage";
   String INVITES = "invites";
   String ROLES = "roles";
   String CUSTOMIZE = "customize";

   String id();

   String label();

   /** ¿Lo lleva el rol Miembro recién creado? */
   boolean memberDefault();

   /** ¿Es de los que se reparten con cuentagotas? Los del día a día no lo son. */
   boolean admin();

   /** Los del día a día de un catálogo, en su orden. */
   static <P extends Permission> List<P> everyday(List<P> catalog) {
      return catalog.stream().filter(p -> !p.admin()).toList();
   }

   /** Los de administración de un catálogo, en su orden. */
   static <P extends Permission> List<P> administration(List<P> catalog) {
      return catalog.stream().filter(Permission::admin).toList();
   }
}
