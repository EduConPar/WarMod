package com.warmod.domain;

import com.warmod.i18n.Msg;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Un rol dentro de una nación: un nombre, un color, un sitio en la jerarquía y lo que se le deja
 * hacer a quien lo lleva.
 *
 * <p>La jerarquía la marca {@link #rank}, y cuanto más bajo el número más manda. El líder es siempre
 * el 0 y nadie se pone por encima; lo demás se ordena por debajo. Sirve para lo único que hace falta
 * decidir sin ambigüedad: quién puede tocar a quién. Nadie cambia ni el rol propio ni uno de arriba.
 *
 * <p>Los permisos se guardan por su nombre en texto y no como campos sueltos, así que añadir uno
 * nuevo no obliga a migrar lo ya escrito en disco.
 */
public class NationRole {
   /** El rol del que manda: no se borra, no se edita y siempre lo puede todo. */
   public static final String LEADER_ID = "leader";
   /** El rol de base de cualquiera que entre: no se borra, pero sus permisos sí se tocan. */
   public static final String MEMBER_ID = "member";
   /**
    * El rol de quien entra en una nación por un contrato de permanencia. Lo pone y lo quita el contrato:
    * nadie lo borra, nadie lo mueve de sitio y nadie más lo lleva. Sus permisos sí se editan.
    */
   public static final String MERCENARY_ID = "mercenary";

   /** Los códigos de color admitidos, los mismos dieciséis del chat. */
   public static final List<String> COLORS = List.of(
      "0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "a", "b", "c", "d", "e", "f"
   );

   public String id;
   public String displayName;
   /** Código de color del chat, sin el símbolo de sección. Con {@link #rgb}, el de los 16 más parecido. */
   public String color = "7";
   /**
    * El color exacto, si se eligió con la rueda del libro; null si es uno de los 16 del chat. Donde solo
    * caben códigos de chat (el cofre, los mensajes) sale {@link #color}, el más parecido.
    */
   public Integer rgb;
   /** Cuanto más bajo, más manda. El líder es el 0. */
   public int rank = 1;
   /** El objeto con el que se enseña el rol, por su id. Sin fijar, cada rol usa el suyo de siempre. */
   public String icon;
   /** Para qué es el rol, en una frase; null si no tiene. Sale debajo de su nombre en el libro. */
   public String description;
   public Set<String> permissions = new HashSet<>();

   public NationRole() {
   }

   public NationRole(String id, String displayName, String color, int rank, Set<String> permissions) {
      this.id = id;
      this.displayName = displayName;
      this.color = color;
      this.rank = rank;
      this.permissions = new HashSet<>(permissions);
   }

   /** El rol del líder de una nación: rango 0 y todos los permisos, siempre. */
   public static NationRole leader() {
      return leader(NationPermission.catalog());
   }

   /** El rol de base de una nación: ver lo que pasa y mantener la protección. */
   public static NationRole member() {
      return member(NationPermission.catalog());
   }

   /** El rol del líder con todos los permisos de ese catálogo. */
   public static NationRole leader(Collection<? extends Permission> catalog) {
      Set<String> all = new HashSet<>();
      catalog.forEach(p -> all.add(p.id()));
      return new NationRole(LEADER_ID, Msg.raw("warmod.ui.nation_role.1"), "c", 0, all);
   }

   /** El rol de base con los permisos que ese catálogo da por defecto. */
   public static NationRole member(Collection<? extends Permission> catalog) {
      Set<String> defaults = new HashSet<>();
      catalog.stream().filter(Permission::memberDefault).forEach(p -> defaults.add(p.id()));
      return new NationRole(MEMBER_ID, Msg.raw("warmod.ui.nation_role.2"), "7", 1, defaults);
   }

   /** Ni el líder ni el miembro se borran: la nación se quedaría sin quien mande o sin dónde entrar. */
   public boolean isBuiltin() {
      return LEADER_ID.equals(this.id) || MEMBER_ID.equals(this.id) || this.isMercenary();
   }

   public boolean isMercenary() {
      return MERCENARY_ID.equals(this.id);
   }

   /** El rol de mercenario, con lo que un miembro de base puede hacer en el día a día. */
   public static NationRole mercenary(int rank) {
      NationRole role = member(NationPermission.catalog());
      role.id = MERCENARY_ID;
      role.displayName = Msg.raw("warmod.ui.nation_role.3");
      role.color = "6";
      role.rank = rank;
      role.icon = "minecraft:iron_sword";
      return role;
   }

   /** Los permisos del líder no se tocan: manda por definición. */
   public boolean isLeader() {
      return LEADER_ID.equals(this.id);
   }

   public boolean has(Permission permission) {
      return this.has(permission.id());
   }

   /** Por id, que es como se guardan y como preguntan las pantallas compartidas. */
   public boolean has(String permissionId) {
      return this.isLeader() || this.permissions.contains(permissionId);
   }

   /** El color del rol en RGB: el exacto si lo tiene, o el del código del chat. */
   public int rgb() {
      if (this.rgb != null) {
         return this.rgb & 0xFFFFFF;
      }

      net.minecraft.ChatFormatting format = net.minecraft.ChatFormatting.getByCode(this.color == null || this.color.isEmpty() ? '7' : this.color.charAt(0));
      return format != null && format.getColor() != null ? format.getColor() : 0xAAAAAA;
   }

   /** Le pone un color exacto, con el código del chat más parecido para donde no cabe otro. */
   public void setRgb(int rgb) {
      this.rgb = rgb & 0xFFFFFF;
      this.color = nearestCode(this.rgb);
   }

   /** El código de los 16 del chat que más se parece a ese color. */
   public static String nearestCode(int rgb) {
      String best = "7";
      long bestDistance = Long.MAX_VALUE;
      for (String code : COLORS) {
         net.minecraft.ChatFormatting format = net.minecraft.ChatFormatting.getByCode(code.charAt(0));
         if (format == null || format.getColor() == null) {
            continue;
         }

         int other = format.getColor();
         long dr = (rgb >> 16 & 0xFF) - (other >> 16 & 0xFF);
         long dg = (rgb >> 8 & 0xFF) - (other >> 8 & 0xFF);
         long db = (rgb & 0xFF) - (other & 0xFF);
         // Con peso por cómo ve el ojo cada canal: el verde cuenta más que el azul.
         long distance = 3 * dr * dr + 4 * dg * dg + 2 * db * db;
         if (distance < bestDistance) {
            bestDistance = distance;
            best = code;
         }
      }

      return best;
   }

   /** El nombre ya coloreado, que es como se enseña en todos lados. */
   public String coloured() {
      return "§" + (this.color == null || this.color.isEmpty() ? "7" : this.color) + this.displayName;
   }

   public void normalize() {
      if (this.permissions == null) {
         this.permissions = new HashSet<>();
      }

      if (this.color == null || !COLORS.contains(this.color)) {
         this.color = "7";
      }

      if (this.displayName == null || this.displayName.isBlank()) {
         this.displayName = this.id;
      }
   }
}
