package com.warmod.client;

import com.warmod.WarMod;
import com.warmod.skills.SkillClientState;
import com.warmod.skills.SkillEffects;
import com.warmod.skills.SkillRules;
import com.warmod.skills.SkillStat;
import com.warmod.skills.SkillTree;
import com.warmod.skills.SkillTrees;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Dice en el propio objeto si un arma es de fuerza o de destreza.
 *
 * <p>Las dos estadísticas suben el daño de listas de armas distintas ({@code warmod:armas_fuerza} y
 * {@code warmod:armas_destreza}), y sin verlo escrito no hay manera de saber con cuál cuenta una espada.
 * Si además ya se tienen puntos de esa estadística, la línea dice cuánto daño extra se está haciendo con
 * ella ahora mismo.
 */
public final class WeaponStatTooltips {
   private WeaponStatTooltips() {
   }

   public static void onTooltip(ItemTooltipEvent event) {
      if (WarMod.config == null || !WarMod.config.enableSkillTrees) {
         return;
      }

      ItemStack stack = event.getItemStack();
      Component line;
      if (stack.is(SkillEffects.STRENGTH_WEAPONS)) {
         line = label("warmod.skills.weapon.strength", SkillStat.STRENGTH, ChatFormatting.RED);
      } else if (stack.is(SkillEffects.DEXTERITY_WEAPONS)) {
         line = label("warmod.skills.weapon.dexterity", SkillStat.DEXTERITY, ChatFormatting.AQUA);
      } else {
         return;
      }

      // Justo debajo del nombre: es de lo que es el arma, no un detalle al final de todo.
      event.getToolTip().add(Math.min(1, event.getToolTip().size()), line);
   }

   private static Component label(String key, SkillStat stat, ChatFormatting colour) {
      int points = points(stat);
      if (points <= 0) {
         return Component.translatable(key).withStyle(colour);
      }

      double bonus = points * SkillClientState.perPoint(stat) * 100.0;
      return Component.translatable(key).withStyle(colour)
         .append(Component.translatable("warmod.skills.weapon.bonus", format(bonus)).withStyle(ChatFormatting.GOLD));
   }

   /** Los puntos de esa estadística sumando todos los árboles a los que se tiene acceso. */
   private static int points(SkillStat stat) {
      Map<String, Integer> totals = new LinkedHashMap<>();
      for (SkillTree tree : SkillTrees.all().values()) {
         if (SkillClientState.hasAccess(tree)) {
            SkillRules.addTotals(totals, tree, SkillClientState.unlocked(tree.id()));
         }
      }

      return totals.getOrDefault(stat.key, 0);
   }

   private static String format(double value) {
      double rounded = Math.round(value * 10.0) / 10.0;
      return rounded == Math.rint(rounded) ? String.valueOf((long)rounded) : String.valueOf(rounded);
   }
}
