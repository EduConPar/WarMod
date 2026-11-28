package com.warmod.skills;

import com.warmod.WarMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * El daño que aporta la joyería, para que **se sume** a fuerza y destreza en vez de multiplicarlas.
 *
 * <p>Sin esto, un anillo de daño y los puntos del árbol se multiplican entre sí: cada uno es un factor
 * aparte, y el resultado crece más rápido de lo que suman sus números por separado. Metiendo el anillo en
 * el mismo saco que la fuerza, el daño queda en (arma + calidad del herrero) × (1 + fuerza + destreza +
 * joyas), que es una sola cuenta y se entiende de un vistazo.
 *
 * <p>El anillo no puede sumarse ahí por su cuenta porque fuerza y destreza no son atributos: se aplican
 * al golpear, y dependen del arma. Así que el anillo deja de dar daño de ataque de Minecraft y da este
 * atributo, que solo lee warMod. El cambio se le hace a Iron's Jewelry por datapack desde el mod de la
 * forja (ver {@code tools/balance_joyas.py}).
 *
 * <p>Va en centésimas —un anillo de +1,5 % vale 1.5— para que en la descripción del anillo se lea como
 * un porcentaje y no como un 0,015 que no dice nada.
 */
public final class JewelryDamage {
   private static final DeferredRegister<Attribute> ATTRIBUTES =
      DeferredRegister.create(Registries.ATTRIBUTE, WarMod.MOD_ID);

   public static final net.neoforged.neoforge.registries.DeferredHolder<Attribute, Attribute> DAMAGE = ATTRIBUTES.register(
      "dano_joyas",
      () -> new RangedAttribute("attribute.warmod.dano_joyas", 0.0, -1000.0, 1000.0).setSyncable(true)
   );

   public static void register(IEventBus modBus) {
      ATTRIBUTES.register(modBus);
      modBus.addListener(JewelryDamage::addToPlayers);
   }

   /** Un atributo propio no existe en nadie hasta que se le añade; aquí, solo a los jugadores. */
   private static void addToPlayers(EntityAttributeModificationEvent event) {
      event.add(EntityType.PLAYER, DAMAGE);
   }

   /** Lo que la joyería suma al multiplicador, ya en tanto por uno. */
   public static double bonus(net.minecraft.world.entity.LivingEntity entity) {
      var instance = entity.getAttributes().getInstance(DAMAGE);
      return instance == null ? 0.0 : instance.getValue() / 100.0;
   }

   private JewelryDamage() {
   }
}
