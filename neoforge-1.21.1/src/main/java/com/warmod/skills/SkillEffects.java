package com.warmod.skills;

import com.warmod.WarMod;
import com.warmod.config.WarModConfig;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Lo que hacen las estadísticas de verdad.
 *
 * <p>Hay dos tipos y cada uno va por su sitio:
 *
 * <ul>
 *   <li><b>Las que ya son un atributo</b> de otro mod —stamina, maná, regeneración de maná y el poder de
 *       cada escuela— van como modificador sobre ese atributo, igual que {@code ClassAttributes}. Así
 *       salen en las pantallas de esos mods y se suman a lo que den el equipo y las pociones.</li>
 *   <li><b>Las que no existen como atributo</b> —fuerza, destreza y resistencia— se aplican al calcular
 *       el daño. La fuerza no puede ser un modificador del daño de ataque porque solo cuenta con
 *       ciertas armas, y el daño de ataque es uno para todo.</li>
 * </ul>
 *
 * <p>Los modificadores llevan ids fijos distintos de los de la clase, para que aplicar uno no borre el
 * otro, y se recalculan enteros cada vez: aplicar dos veces deja lo mismo.
 */
public final class SkillEffects {
   /** Armas que sube la fuerza. Vacía de momento: se rellena en el JSON sin tocar código. */
   public static final TagKey<Item> STRENGTH_WEAPONS = TagKey.create(Registries.ITEM, id("armas_fuerza"));
   /** Armas que sube la destreza. */
   public static final TagKey<Item> DEXTERITY_WEAPONS = TagKey.create(Registries.ITEM, id("armas_destreza"));

   private static final ResourceLocation STAMINA_ID = id("skill_max_stamina");
   private static final ResourceLocation HEALTH_ID = id("skill_max_health");
   private static final ResourceLocation MANA_ID = id("skill_max_mana");
   private static final ResourceLocation CHARISMA_ID = id("skill_mana_regen");
   private static final ResourceLocation POWER_ID = id("skill_spell_power");

   private static final ResourceLocation MAX_STAMINA = ResourceLocation.fromNamespaceAndPath("epicfight", "stamina");
   private static final ResourceLocation MAX_MANA = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "max_mana");
   private static final ResourceLocation MANA_REGEN = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "mana_regen");
   /** Los atributos de poder de Iron's Spellbooks se llaman todos {@code <escuela>_spell_power}. */
   private static final String POWER_SUFFIX = "_spell_power";

   private SkillEffects() {
   }

   /** Deja los modificadores del jugador exactamente como dicen sus estadísticas. */
   public static void apply(ServerPlayer player, Map<String, Integer> totals) {
      clear(player);
      WarModConfig config = WarMod.config;

      add(player, MAX_STAMINA, STAMINA_ID, total(totals, SkillStat.STAMINA) * config.skillStaminaPerPoint, AttributeModifier.Operation.ADD_VALUE);
      // La vida la fija la clase con un valor absoluto; esto va encima con su propio id y se suma.
      addVanilla(player, net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH, HEALTH_ID,
         total(totals, SkillStat.HEALTH) * config.skillHealthPerPoint);
      add(player, MAX_MANA, MANA_ID, total(totals, SkillStat.MANA) * config.skillManaPerPoint, AttributeModifier.Operation.ADD_VALUE);
      add(player, MANA_REGEN, CHARISMA_ID, total(totals, SkillStat.CHARISMA) * config.skillCharismaPerPoint, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);

      totals.forEach((key, amount) -> SkillStat.school(key).ifPresent(school -> {
         ResourceLocation schoolId = ResourceLocation.tryParse(school);
         if (schoolId != null) {
            add(
               player,
               schoolId.withPath(schoolId.getPath() + POWER_SUFFIX),
               POWER_ID,
               amount * config.skillSpellPowerPerPoint,
               AttributeModifier.Operation.ADD_MULTIPLIED_BASE
            );
         }
      }));

      // Subir la stamina o el maná máximos no llena la barra, pero bajarlos sí puede dejarla por encima
      // del tope; eso lo recorta cada mod a su manera en su siguiente tick.
   }

   /**
    * Lo que multiplica la recuperación de stamina de warMod: 1.0 si no hay puntos de regeneración.
    *
    * <p>No es un atributo porque la regeneración no lo es: la lleva {@code EpicFightCompat} a mano, y este
    * multiplicador se aplica ahí, igual que el del descanso de hoguera.
    */
   public static double staminaRegenMultiplier(Map<String, Integer> totals) {
      double extra = total(totals, SkillStat.STAMINA_REGEN) * WarMod.config.skillStaminaRegenPerPoint;
      return 1.0 + Math.max(0.0, Math.min(WarMod.config.skillStaminaRegenMax, extra));
   }

   /** Quita todos los modificadores de los árboles, en todos los atributos que pueden llevarlos. */
   public static void clear(ServerPlayer player) {
      remove(player, MAX_STAMINA, STAMINA_ID);
      java.util.Optional.ofNullable(player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH))
         .ifPresent(instance -> instance.removeModifier(HEALTH_ID));
      remove(player, MAX_MANA, MANA_ID);
      remove(player, MANA_REGEN, CHARISMA_ID);
      for (ResourceLocation attribute : BuiltInRegistries.ATTRIBUTE.keySet()) {
         if (attribute.getPath().endsWith(POWER_SUFFIX)) {
            remove(player, attribute, POWER_ID);
         }
      }
   }

   /**
    * El multiplicador del daño que hace el jugador con esa fuente: fuerza y destreza.
    *
    * <p>Solo cuenta el arma con la que se golpea. Los hechizos de Iron's Spellbooks se quedan fuera
    * aunque el jugador lleve un arma en la mano, porque su daño ya lo sube el poder mágico.
    */
   public static float outgoingMultiplier(ServerPlayer attacker, DamageSource source, Map<String, Integer> totals) {
      if (source.typeHolder().unwrapKey().map(key -> key.location().getNamespace().equals("irons_spellbooks")).orElse(false)) {
         return 1.0F;
      }

      // La joyería entra aquí y no por su cuenta para que **se sume** a fuerza y destreza en vez de
      // multiplicarlas. Va antes de mirar el arma porque el anillo vale con cualquiera, también a puño
      // limpio, que es lo que hacía cuando daba daño de ataque de Minecraft.
      double bonus = JewelryDamage.bonus(attacker);

      ItemStack weapon = source.getWeaponItem();
      if ((weapon == null || weapon.isEmpty()) && source.getDirectEntity() == attacker) {
         weapon = attacker.getMainHandItem();
      }

      if (weapon == null || weapon.isEmpty()) {
         return (float)(1.0 + bonus);
      }

      if (weapon.is(STRENGTH_WEAPONS)) {
         bonus += total(totals, SkillStat.STRENGTH) * WarMod.config.skillStrengthDamagePerPoint;
      }

      if (weapon.is(DEXTERITY_WEAPONS)) {
         bonus += total(totals, SkillStat.DEXTERITY) * WarMod.config.skillDexterityDamagePerPoint;
      }

      return (float)(1.0 + bonus);
   }

   /** El multiplicador del daño que recibe el jugador: resistencia, con su tope. */
   public static float incomingMultiplier(Map<String, Integer> totals) {
      double reduction = total(totals, SkillStat.RESISTANCE) * WarMod.config.skillResistancePerPoint;
      reduction = Math.max(0.0, Math.min(WarMod.config.skillResistanceMax, reduction));
      return (float)(1.0 - reduction);
   }

   /** Lo que vale un punto de cada estadística, para mandárselo al cliente. */
   public static Map<String, Double> scaling() {
      WarModConfig config = WarMod.config;
      return Map.of(
         SkillStat.HEALTH.key, config.skillHealthPerPoint,
         SkillStat.STAMINA_REGEN.key, config.skillStaminaRegenPerPoint,
         SkillStat.STRENGTH.key, config.skillStrengthDamagePerPoint,
         SkillStat.DEXTERITY.key, config.skillDexterityDamagePerPoint,
         SkillStat.RESISTANCE.key, config.skillResistancePerPoint,
         SkillStat.STAMINA.key, config.skillStaminaPerPoint,
         SkillStat.MANA.key, config.skillManaPerPoint,
         SkillStat.CHARISMA.key, config.skillCharismaPerPoint,
         SkillStat.SPELL_POWER.key, config.skillSpellPowerPerPoint
      );
   }

   private static int total(Map<String, Integer> totals, SkillStat stat) {
      return totals.getOrDefault(stat.key, 0);
   }

   /** Lo mismo para un atributo de vanilla, que se pide con su holder y no por nombre. */
   private static void addVanilla(
      ServerPlayer player, Holder<Attribute> attribute, ResourceLocation modifier, double amount
   ) {
      if (amount == 0.0) {
         return;
      }

      java.util.Optional.ofNullable(player.getAttribute(attribute)).ifPresent(
         instance -> instance.addOrReplacePermanentModifier(new AttributeModifier(modifier, amount, AttributeModifier.Operation.ADD_VALUE))
      );
   }

   private static void add(ServerPlayer player, ResourceLocation attribute, ResourceLocation modifier, double amount, AttributeModifier.Operation operation) {
      if (amount == 0.0) {
         return;
      }

      instance(player, attribute).ifPresent(instance -> instance.addOrReplacePermanentModifier(new AttributeModifier(modifier, amount, operation)));
   }

   private static void remove(ServerPlayer player, ResourceLocation attribute, ResourceLocation modifier) {
      instance(player, attribute).ifPresent(instance -> instance.removeModifier(modifier));
   }

   private static Optional<AttributeInstance> instance(ServerPlayer player, ResourceLocation attribute) {
      Optional<Holder.Reference<Attribute>> holder = BuiltInRegistries.ATTRIBUTE.getHolder(attribute);
      return holder.map(player::getAttribute);
   }

   private static ResourceLocation id(String path) {
      return ResourceLocation.fromNamespaceAndPath(WarMod.MOD_ID, path);
   }
}
