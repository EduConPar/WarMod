package com.warmod.mixin;

import com.warmod.book.BookSignatureData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Same fix as CraftingScreenHandlerMixin, but for the player's own 2x2 crafting grid,
 * which has its own separate quickMove implementation that vanilla never routes
 * through Item#onCraftByPlayer.
 */
@Mixin(InventoryMenu.class)
public abstract class PlayerScreenHandlerMixin {
    @Inject(method = "quickMoveStack", at = @At("HEAD"))
    private void warmod$fillCopierBeforeSplit(Player player, int slot, CallbackInfoReturnable<ItemStack> cir) {
        if (slot == 0) {
            ItemStack stack = ((AbstractContainerMenu) (Object) this).getSlot(0).getItem();
            BookSignatureData.fillPendingCopier(stack, player);
        }
    }
}
