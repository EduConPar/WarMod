package com.warmod.mixin;

import com.warmod.book.BookSignatureData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.ResultSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * when) once the player actually takes the crafted copy out of the result slot, so the
 * copier is whoever crafted it rather than whoever merely previewed the output.
 */
@Mixin(ResultSlot.class)
public class CraftingResultSlotMixin {
    @Inject(method = "onTake", at = @At("HEAD"))
    private void warmod$fillCopier(Player player, ItemStack stack, CallbackInfo ci) {
        BookSignatureData.fillPendingCopier(stack, player);
    }
}
