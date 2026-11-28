package com.warmod.mixin;

import com.warmod.WarMod;
import com.warmod.classes.ClassRules;
import com.warmod.classes.PlayerClass;
import com.warmod.i18n.Msg;
import java.util.Optional;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * El libro de habilidades de Epic Fight no se abre si no es de tu clase.
 *
 * <p>Se corta en {@code SkillBookItem.use}, y las dos veces anteriores que se intentó por otro sitio
 * fallaron por un motivo distinto cada una:
 *
 * <ul>
 *   <li>Cancelar {@code PlayerInteractEvent} solo valía en el servidor, y la ventana la abre el
 *       cliente: se cancelaba el uso pero el menú salía igual.</li>
 *   <li>Cancelar {@code PlayerPatch.openSkillBook} tampoco: <b>{@code LocalPlayerPatch} lo
 *       sobrescribe</b>, así que en el cliente corría la versión de la subclase y el mixin sobre la
 *       clase base no se ejecutaba nunca. De ahí que el libro siguiera abriéndose y gastándose.</li>
 * </ul>
 *
 * <p>El objeto es el único punto por el que pasan las dos. Además solo hay <b>una</b> clase de libro:
 * el hechizo que contiene es un componente del objeto, no un item distinto. Así que cortar aquí cubre
 * de una vez todas las habilidades que vienen de un libro —pasivas, guardia, esquive, activas y
 * especiales— sin tener que enumerarlas.
 *
 * <p>Devolver {@code fail} y no {@code pass} es lo que evita que el libro se consuma.
 */
@Mixin(targets = "yesman.epicfight.world.item.SkillBookItem", remap = false)
public class SkillBookMixin {
   @Inject(method = "use", at = @At("HEAD"), cancellable = true, remap = false)
   private void warmod$onlyForItsClass(
      Level level, Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResultHolder<ItemStack>> cir
   ) {
      ItemStack stack = player.getItemInHand(hand);

      // En creativo se abre siempre, para consultar qué hace cada habilidad. Aprenderla desde ahí lo corta
      // SkillBookScreenMixin, así que abrirlo no se salta el árbol.
      if (player.getAbilities().instabuild) {
         return;
      }

      // Lo que da un árbol de habilidades —rodar o paso— no se aprende de un libro: si no, la elección
      // del árbol no significaría nada. Va antes que la regla de clase porque vale para todas.
      // Con epicFightSkillsOnlyFromTree no vale ningún libro: todo se consigue en el árbol, y un libro
      // que quedara de antes —o que diera un admin— sería una puerta trasera.
      if (com.warmod.skills.SkillBookLoot.enabled() && com.warmod.skills.SkillBookLoot.isSkillBook(stack)) {
         if (!level.isClientSide) {
            player.sendSystemMessage(Msg.err("warmod.skills.err.book_disabled"));
         }

         cir.setReturnValue(InteractionResultHolder.fail(stack));
         return;
      }

      String skill = WarMod.epicFightLoaded ? com.warmod.compat.EpicFightCompat.bookSkill(stack) : null;
      if (skill != null && com.warmod.skills.SkillTrees.grantsEpicFightSkill(skill)) {
         if (!level.isClientSide) {
            player.sendSystemMessage(Msg.err("warmod.skills.err.book_from_tree"));
         }

         cir.setReturnValue(InteractionResultHolder.fail(stack));
         return;
      }

      Optional<PlayerClass> owner = ClassRules.useOwner(stack);
      if (owner.isEmpty()) {
         return;
      }

      if (ClassRules.of(player).filter(actual -> actual == owner.get()).isEmpty()) {
         if (!level.isClientSide) {
            player.sendSystemMessage(Msg.err("warmod.class.denied_item", owner.get().label()));
         }

         cir.setReturnValue(InteractionResultHolder.fail(stack));
      }
   }
}
