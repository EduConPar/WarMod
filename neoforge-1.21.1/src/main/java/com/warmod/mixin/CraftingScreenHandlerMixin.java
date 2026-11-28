package com.warmod.mixin;

import com.warmod.book.BookSignatureData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Shift-clicking (quick-moving) the crafting table's result slot routes the stack
 * through AbstractContainerMenu#insertItem before CraftingResultSlot#onTakeItem ever runs,
 * and insertItem always splits/merges the stack into new or pre-existing inventory
 * stacks - by the time onTakeItem fires, the reference it receives is an already
 * emptied leftover, disconnected from whatever actually landed in the inventory.
 * Filling in the pending copier here, at the very start of quickMove, mutates the
 * still-intact result stack before any of that splitting happens.
 */
@Mixin(CraftingMenu.class)
public abstract class CraftingScreenHandlerMixin {
    @Inject(method = "quickMoveStack", at = @At("HEAD"))
    private void warmod$fillCopierBeforeSplit(Player player, int slot, CallbackInfoReturnable<ItemStack> cir) {
        if (slot == 0) {
            ItemStack stack = ((AbstractContainerMenu) (Object) this).getSlot(0).getItem();
            BookSignatureData.fillPendingCopier(stack, player);
        }
    }
}
