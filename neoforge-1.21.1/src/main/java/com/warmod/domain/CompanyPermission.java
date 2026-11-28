package com.warmod.domain;

import java.util.List;

/**
 * Lo que un rol de una compañía puede hacer.
 *
 * <p>Los cinco primeros comparten id con los de nación (ver {@link Permission}) para que las pantallas
 * de miembros y roles sirvan a las dos. El resto es propio de una compañía: su campamento, su correo y
 * sus contratos.
 */
public enum CompanyPermission implements Permission {
   MEMBERS_VIEW(Permission.MEMBERS_VIEW, "Ver miembros", true),
   MEMBERS_MANAGE(Permission.MEMBERS_MANAGE, "Administrar miembros", false),
   /** Poner y romper bloques dentro del campamento. */
   BUILD("build", "Construir en el campamento", true),
   /** Abrir cofres y demás contenedores dentro del campamento. */
   CONTAINERS("containers", "Abrir contenedores", true),
   /** Meter y sacar cosas del almacén del nexo. */
   STORAGE("storage", "Usar el almacén del nexo", true),
   INVITES(Permission.INVITES, "Administrar invitaciones", false),
   ROLES(Permission.ROLES, "Administrar roles", false),
   CUSTOMIZE(Permission.CUSTOMIZE, "Administrar personalización", false),
   /** Leer y escribir el correo de la compañía. */
   MAIL("mail", "Correo de la compañía", false),
   /** Ofrecer, aceptar y cerrar contratos. */
   CONTRACTS("contracts", "Administrar contratos", false),
   /** Colocar, retirar y mover el nexo. */
   NEXUS("nexus", "Mover el nexo", false),
   /** Las decisiones que atan a toda la compañía: disolverla o convertirla en nación. */
   COMPANY("company", "Administrar la compañía", false);

   private final String id;
   private final String label;
   private final boolean memberDefault;

   CompanyPermission(String id, String label, boolean memberDefault) {
      this.id = id;
      this.label = label;
      this.memberDefault = memberDefault;
   }

   @Override
   public String id() {
      return this.id;
   }

   @Override
   public String label() {
      // this.label es la referencia en español; se enseña en el idioma del servidor.
      return com.warmod.i18n.Msg.raw("warmod.ui.perm.company." + this.name().toLowerCase(java.util.Locale.ROOT));
   }

   @Override
   public boolean memberDefault() {
      return this.memberDefault;
   }

   /** Igual que en las naciones: lo que no lleva un miembro de base es de administración. */
   @Override
   public boolean admin() {
      return !this.memberDefault;
   }

   public static List<CompanyPermission> catalog() {
      return List.of(values());
   }
}
