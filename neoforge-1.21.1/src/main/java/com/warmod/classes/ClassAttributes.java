package com.warmod.classes;

import com.warmod.WarMod;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Traduce los números de una {@link PlayerClass} a modificadores de atributo sobre el jugador.
 *
 * <p>Tres modificadores, cada uno con un id fijo. Que el id sea fijo es lo que hace que aplicar la
 * clase sea idempotente y que cambiarla no deje rastro: {@code addOrReplacePermanentModifier} pisa el
 * anterior con el mismo id, y antes de aplicar nada se borran los tres, así que un mago que pasa a
 * guerrero recupera sus corazones y su daño sin que quede nada colgando.
 *
 * <p>Los modificadores son <b>permanentes</b>, o sea que se guardan en el NBT del jugador. Aun así se
 * vuelven a aplicar al entrar y al reaparecer: es barato, y así un mundo al que se le quitó el mod y
 * se le volvió a poner queda consistente solo.
 *
 * <p>Los valores de la clase son absolutos («16 de vida», «200 de maná») y lo que se guarda en el
 * modificador es la diferencia contra el valor <i>base</i> del atributo. Es un detalle que importa:
 * si otro mod sube la vida base a 24, el mago sigue teniendo exactamente 16 y no 20.
 */
public final class ClassAttributes {
   private static final ResourceLocation HEALTH_ID = ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, "class_max_health");
   private static final ResourceLocation MELEE_ID = ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, "class_melee");
   private static final ResourceLocation MANA_ID = ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, "class_max_mana");
   private static final ResourceLocation STAMINA_ID = ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, "class_max_stamina");

   /** El maná de Iron's Spellbooks. Se busca por nombre para no atar la compilación a ese mod. */
   private static final ResourceLocation MAX_MANA = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "max_mana");

   /** La stamina de Epic Fight. Se busca por nombre, igual que el maná, para no atar la compilación. */
   private static final ResourceLocation MAX_STAMINA = ResourceLocation.fromNamespaceAndPath("epicfight", "stamina");

   private ClassAttributes() {
   }

   /** Deja al jugador exactamente con lo que le toca por su clase. */
   public static void apply(ServerPlayer player, PlayerClass playerClass) {
      clear(player);

      instance(player, Attributes.MAX_HEALTH)
         .ifPresent(health -> {
            double delta = playerClass.maxHealth - health.getBaseValue();
            if (delta != 0.0) {
               health.addOrReplacePermanentModifier(new AttributeModifier(HEALTH_ID, delta, AttributeModifier.Operation.ADD_VALUE));
            }
         });

      // ADD_MULTIPLIED_TOTAL y no ADD_VALUE: el daño del arma en 1.21 es también un modificador sobre
      // este mismo atributo, y multiplicar sobre el total es lo único que reduce a la mitad tanto el
      // puñetazo como el hachazo. Con un ADD_VALUE fijo, un arma buena dejaría la penalización en nada.
      if (playerClass.meleeMultiplier != 1.0) {
         instance(player, Attributes.ATTACK_DAMAGE)
            .ifPresent(
               melee -> melee.addOrReplacePermanentModifier(
                  new AttributeModifier(MELEE_ID, playerClass.meleeMultiplier - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)
               )
            );
      }

      byName(MAX_MANA)
         .flatMap(attribute -> instance(player, attribute))
         .ifPresent(mana -> {
            double delta = playerClass.maxMana - mana.getBaseValue();
            if (delta != 0.0) {
               mana.addOrReplacePermanentModifier(new AttributeModifier(MANA_ID, delta, AttributeModifier.Operation.ADD_VALUE));
            }
         });

      byName(MAX_STAMINA)
         .flatMap(attribute -> instance(player, attribute))
         .ifPresent(stamina -> {
            double delta = playerClass.maxStamina - stamina.getBaseValue();
            if (delta != 0.0) {
               stamina.addOrReplacePermanentModifier(new AttributeModifier(STAMINA_ID, delta, AttributeModifier.Operation.ADD_VALUE));
            }
         });

      // Bajar la vida máxima no baja la actual: un mago recién elegido se quedaría con 20 de vida
      // sobre un máximo de 16 y la barra saldría desbordada hasta el primer golpe.
      if (player.getHealth() > player.getMaxHealth()) {
         player.setHealth(player.getMaxHealth());
      }
   }

   /** Quita los tres modificadores. Se usa al cambiar de clase y al apagar el sistema. */
   public static void clear(ServerPlayer player) {
      instance(player, Attributes.MAX_HEALTH).ifPresent(health -> health.removeModifier(HEALTH_ID));
      instance(player, Attributes.ATTACK_DAMAGE).ifPresent(melee -> melee.removeModifier(MELEE_ID));
      byName(MAX_MANA).flatMap(attribute -> instance(player, attribute)).ifPresent(mana -> mana.removeModifier(MANA_ID));
      byName(MAX_STAMINA).flatMap(attribute -> instance(player, attribute)).ifPresent(stamina -> stamina.removeModifier(STAMINA_ID));
   }

   /**
    * Un atributo de otro mod, si ese mod está instalado. Se resuelve cada vez en vez de cachearse: el
    * registro está congelado desde antes de que entre nadie, así que la búsqueda es un acceso a un
    * mapa, y de paso esto funciona igual si el mod no está.
    */
   private static Optional<Holder<Attribute>> byName(ResourceLocation id) {
      return BuiltInRegistries.ATTRIBUTE.getHolder(id).map(holder -> (Holder<Attribute>)holder);
   }

   /**
    * El atributo puede no existir en el jugador aunque exista en el registro: quién tiene cada
    * atributo lo decide el suministro por tipo de entidad, no el registro.
    */
   private static Optional<AttributeInstance> instance(ServerPlayer player, Holder<Attribute> attribute) {
      return Optional.ofNullable(player.getAttribute(attribute));
   }
}
