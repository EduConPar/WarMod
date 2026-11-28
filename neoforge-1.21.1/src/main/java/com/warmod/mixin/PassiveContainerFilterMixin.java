package com.warmod.mixin;

import com.warmod.WarMod;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import yesman.epicfight.skill.SkillCategories;
import yesman.epicfight.skill.SkillCategory;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.world.capabilities.skill.PlayerSkills;
import yesman.epicfight.world.gamerule.EpicFightGameRules;

/**
 * Hace que el jugador tenga de verdad solo tantos huecos de pasiva como permita la regla, en vez de
 * dieciséis con un límite puesto por encima.
 *
 * <p>Esto ataca el problema en su origen. Al pulsar «Learn», el libro pide los contenedores de la
 * categoría y, si hay más de uno, abre {@code SlotSelectScreen} con el conjunto entero — de ahí los
 * dieciséis cuadrados. Recortar ese conjunto arregla la pantalla sin tocarla: la lista de huecos que
 * dibuja sale ya con tres.
 *
 * <p>Se filtra aquí y no en la pantalla porque la pantalla guarda su lista con {@code toList()}, que
 * es inmutable, y además recalcula la visibilidad de los botones al hacer scroll: cualquier intento de
 * esconderlos se desharía solo al primer movimiento de rueda.
 *
 * <p>Solo hay tres sitios que llamen a este método —esta misma clase, el editor de habilidades y el
 * libro—, así que el efecto es acotado y coherente: allá donde se pregunte cuántos huecos de pasiva
 * hay, la respuesta es la misma.
 *
 * <p>De propina, {@code getFirstEmptyContainer} y {@code hasEmptyContainer} se apoyan en esto, así que
 * con los tres llenos el botón de aprender se apaga solo en vez de dejar intentarlo y fallar.
 */
@Mixin(value = PlayerSkills.class, remap = false)
public abstract class PassiveContainerFilterMixin {
   @Inject(method = "getSkillContainersFor", at = @At("RETURN"), cancellable = true, remap = false)
   private void warmod$limitPassiveContainers(SkillCategory category, CallbackInfoReturnable<Set<SkillContainer>> cir) {
      if (WarMod.config == null || !WarMod.config.epicFightEnforcePassiveLimit || category != SkillCategories.PASSIVE) {
         return;
      }

      Set<SkillContainer> all = cir.getReturnValue();
      if (all == null || all.size() <= 1) {
         return;
      }

      // El nivel hace falta para leer la regla, y PlayerSkills no guarda al jugador: se llega por el
      // ejecutor de cualquiera de los contenedores.
      SkillContainer any = all.iterator().next();
      if (any.getExecutor() == null || any.getExecutor().getOriginal() == null) {
         return;
      }

      int limit = EpicFightGameRules.MAX_PASSIVE_SKILLS.getRuleValue(any.getExecutor().getOriginal().level());
      if (limit < 0 || all.size() <= limit) {
         return;
      }

      // Se conservan los primeros por orden de hueco —PASSIVE1, 2, 3— y no los que devuelva el mapa,
      // que no promete ningún orden: si no, los tres visibles cambiarían de una apertura a otra.
      cir.setReturnValue(
         all.stream()
            .sorted(Comparator.comparingInt(container -> container.getSlot().universalOrdinal()))
            .limit(limit)
            .collect(Collectors.toCollection(LinkedHashSet::new))
      );
   }
}
