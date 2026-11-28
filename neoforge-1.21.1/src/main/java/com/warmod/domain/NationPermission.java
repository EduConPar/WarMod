package com.warmod.domain;

import java.util.Arrays;
import java.util.List;

/**
 * Lo que un rol puede hacer. Se guarda por su {@link #id()} en texto, para que añadir permisos más
 * adelante no invalide lo ya escrito en disco.
 *
 * <p>Los permisos van en parejas de ver y administrar donde tiene sentido: enseñar la lista de
 * colonias no es lo mismo que poder liberarlas, y un rol bajo suele querer lo primero sin lo segundo.
 */
public enum NationPermission implements Permission {
   /** Ver la lista de gente de la nación y qué rol lleva cada uno. */
   MEMBERS_VIEW(Permission.MEMBERS_VIEW, "Ver miembros", true),
   /** Cambiar el rol de otros y expulsarlos. */
   MEMBERS_MANAGE(Permission.MEMBERS_MANAGE, "Administrar miembros", false),
   /** Poner y romper bloques dentro del territorio protegido de la nación. */
   BUILD("build", "Construir", true),
   /** Abrir cofres, barriles, hornos y demás cacharros con inventario. */
   CONTAINERS("containers", "Abrir contenedores", true),
   /** Aportar material al depósito de la protección. */
   PROTECTION("protection", "Administrar protección", true),
   /** Ver las colonias de la nación. */
   COLONIES_VIEW("colonies_view", "Ver colonias", true),
   /** Liberar colonias y entrar en su menú. */
   COLONIES_MANAGE("colonies_manage", "Administrar colonias", false),
   /** Ver a quién se le garantiza la independencia. */
   GUARANTEES_VIEW("guarantees_view", "Ver garantías", true),
   /** Dar y retirar garantías. */
   GUARANTEES_MANAGE("guarantees_manage", "Administrar garantías", false),
   /** Nombre, colores y estandarte. */
   CUSTOMIZE(Permission.CUSTOMIZE, "Administrar personalización", false),
   /** Invitar gente a la nación. */
   INVITES(Permission.INVITES, "Administrar invitaciones", false),
   /** Reclamar, soltar y traspasar territorio. */
   CHUNKS("chunks", "Administrar chunks", false),
   /** Crear, borrar y repartir regiones, y elegir capital. */
   REGIONS("regions", "Administrar regiones", false),
   /** Declarar guerras, unirse a ellas y firmar la paz. */
   WARS("wars", "Administrar guerras", false),
   /** Las decisiones que atan a la nación entera: hacerse colonia, entrar en una facción. */
   NATION("nation", "Administrar la nación", false),
   /** Leer y escribir el correo de la nación. */
   MAIL("mail", "Correo de la nación", false),
   /** Ofrecer, aceptar y cerrar contratos con compañías de mercenarios. */
   CONTRACTS("contracts", "Administrar contratos", false),
   /** Crear roles, borrarlos y repartir permisos, siempre por debajo del propio. */
   ROLES(Permission.ROLES, "Administrar roles", false);

   private final String id;
   private final String label;
   private final boolean memberDefault;
   private final boolean admin;

   NationPermission(String id, String label, boolean memberDefault) {
      // Lo que no lleva un miembro de base es, por definición, lo que se le confía a alguien de
      // arriba: la separación entre el día a día y la administración sale sola de ahí.
      this(id, label, memberDefault, !memberDefault);
   }

   NationPermission(String id, String label, boolean memberDefault, boolean admin) {
      this.id = id;
      this.label = label;
      this.memberDefault = memberDefault;
      this.admin = admin;
   }

   @Override
   public String id() {
      return this.id;
   }

   @Override
   public String label() {
      // this.label es la referencia en español; se enseña en el idioma del servidor.
      return com.warmod.i18n.Msg.raw("warmod.ui.perm.nation." + this.name().toLowerCase(java.util.Locale.ROOT));
   }

   @Override
   public boolean memberDefault() {
      return this.memberDefault;
   }

   @Override
   public boolean admin() {
      return this.admin;
   }

   /** Todo el catálogo, en el orden en que se enseña. */
   public static List<NationPermission> catalog() {
      return List.of(values());
   }

   /** Los del día a día, en el orden en que se enseñan. */
   public static List<NationPermission> everyday() {
      return Arrays.stream(values()).filter(p -> !p.admin).toList();
   }

   /** Los de administración, en el orden en que se enseñan. */
   public static List<NationPermission> administration() {
      return Arrays.stream(values()).filter(NationPermission::admin).toList();
   }

   public static NationPermission byId(String id) {
      for (NationPermission p : values()) {
         if (p.id.equals(id)) {
            return p;
         }
      }

      return null;
   }
}
