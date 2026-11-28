package com.warmod.classes;

import java.util.Locale;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Las tres clases que se pueden elegir al entrar por primera vez.
 *
 * <p>Cada una es un puñado de números —vida máxima, multiplicador del daño cuerpo a cuerpo y maná
 * máximo— más un conjunto de permisos que no vive aquí, sino en las etiquetas de
 * {@code data/warmod/tags/} y en {@link ClassRules}. La idea es que ampliar el sistema («este objeto
 * solo lo usan los magos») sea añadir una línea a un JSON, no tocar Java.
 *
 * <p>Los valores de vida y maná son <b>absolutos</b>, no incrementos: el modificador que se aplica se
 * calcula contra el valor base del atributo (ver {@link ClassAttributes}). Así «8 corazones» siguen
 * siendo 8 corazones aunque otro mod cambie la vida base.
 */
public enum PlayerClass {
   /**
    * Minecraft de toda la vida: sin retoques de vida, daño ni maná. Lo único que le distingue es lo
    * que no puede tocar, que son las armaduras de mago.
    */
   WARRIOR("guerrero", "§cGuerrero", "§c", null, Items.IRON_SWORD, 20.0, 1.0, 100.0, 100.0),

   /**
    * Frágil y flojo con la espada, pero es el único que entra en las mesas de Iron's Spellbooks y el
    * que más maná tiene. 16 de vida son los 8 corazones pedidos.
    */
   MAGE("mago", "§dMago", "§d", "irons_spellbooks:wandering_magician_helmet", Items.ENCHANTED_BOOK, 16.0, 0.5, 200.0, 50.0),

   /**
    * El único que puede fabricar a mano cosas de Create y sus derivados. A cambio de la fábrica paga
    * con maná: se queda en la mitad del que tiene todo el mundo por defecto.
    */
   ENGINEER("ingeniero", "§6Ingeniero", "§6", "create:wrench", Items.CRAFTING_TABLE, 20.0, 1.0, 50.0, 75.0);

   /**
    * El nombre de la clase en todas partes: lo que se guarda en {@code classes.json}, lo que se
    * escribe en {@code /clase set} y el nombre de sus tres etiquetas en {@code data/warmod/tags/}
    * ({@code warmod:mago_only}, {@code warmod:mago_craft_only}, {@code warmod:mago_blocks}).
    *
    * <p>Uno solo a propósito: en cuanto hay dos nombres para la misma clase, se acaban desalineando
    * y la restricción deja de aplicarse sin dar ni un error —una etiqueta que no existe está vacía, no
    * falla—. Cambiarlo obliga a renombrar los ficheros de etiqueta y rompe los datos guardados.
    */
   public final String id;

   /** El nombre con su color, en el idioma del servidor: «§cGuerrero» / «§cWarrior». */
   public String label() {
      return this.color + com.warmod.i18n.Msg.raw("warmod.ui.class." + this.id);
   }
   /** El nombre con su color, para chat y menú. */
   /** El nombre en español, de referencia; el que se enseña sale de {@link #label()}. */
   private final String spanishLabel;
   /** Solo el código de color, para componer líneas propias. */
   public final String color;
   /** Icono preferido, si el mod que lo trae está instalado. Puede ser null. */
   private final String preferredIcon;
   /** El icono de siempre, para cuando el preferido no exista. */
   private final Item fallbackIcon;

   /** Vida máxima absoluta, en medios corazones. */
   public final double maxHealth;
   /** Multiplicador del daño cuerpo a cuerpo: 0.5 es «la mitad». */
   public final double meleeMultiplier;
   /** Maná máximo absoluto. Se ignora si Iron's Spellbooks no está instalado. */
   public final double maxMana;
   /**
    * Stamina máxima absoluta. Se ignora si Epic Fight no está instalado.
    *
    * <p>Guerrero 100, ingeniero 75, mago 50. Epic Fight de fábrica da 15, que se queda muy corto para
    * cualquiera de los tres. El reparto es el que ordena el resto de la clase: el guerrero vive del
    * cuerpo a cuerpo y el mago no debería poder sostener un intercambio de golpes.
    */
   public final double maxStamina;

   PlayerClass(
      String id,
      String label,
      String color,
      String preferredIcon,
      Item fallbackIcon,
      double maxHealth,
      double meleeMultiplier,
      double maxMana,
      double maxStamina
   ) {
      this.id = id;
      this.spanishLabel = label;
      this.color = color;
      this.preferredIcon = preferredIcon;
      this.fallbackIcon = fallbackIcon;
      this.maxHealth = maxHealth;
      this.meleeMultiplier = meleeMultiplier;
      this.maxMana = maxMana;
      this.maxStamina = maxStamina;
   }

   /**
    * El icono del menú. Se prefiere el del mod correspondiente —el sombrero del mago, la llave
    * inglesa del ingeniero— y se cae al de vanilla si ese mod no está: el menú tiene que pintarse
    * igual en un servidor sin Iron's Spellbooks ni Create.
    */
   public Item icon() {
      if (this.preferredIcon != null) {
         Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(this.preferredIcon));
         if (item != Items.AIR) {
            return item;
         }
      }

      return this.fallbackIcon;
   }

   /** El nombre sin código de color, para los mensajes que ya traen el suyo. */
   public String plainLabel() {
      String label = this.label();
      return label.length() > 2 ? label.substring(2) : label;
   }

   public static Optional<PlayerClass> byId(String id) {
      if (id == null) {
         return Optional.empty();
      }

      String wanted = id.toLowerCase(Locale.ROOT);
      for (PlayerClass value : values()) {
         if (value.id.equals(wanted) || value.name().toLowerCase(Locale.ROOT).equals(wanted)) {
            return Optional.of(value);
         }
      }

      return Optional.empty();
   }
}
