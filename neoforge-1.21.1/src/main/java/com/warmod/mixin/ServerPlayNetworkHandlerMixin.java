package com.warmod.mixin;

import com.warmod.WarMod;
import com.warmod.book.BookSignatureData;
import com.warmod.book.BookSignatureRegistry;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.network.FilteredText;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla's book signing only stores author/title/pages. This stamps the freshly
 * signed written book with WarMod's own signature data (signer + server/real date),
 * the same way Camerapture stamps its pictures, so the book's tooltip shows when (and
 * by whom) it was signed.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerPlayNetworkHandlerMixin {
    @Shadow
    public ServerPlayer player;

    @Inject(method = "signBook", at = @At("TAIL"))
    private void warmod$stampSignature(FilteredText title, List<FilteredText> pages, int slotId, CallbackInfo ci) {
        if (!WarMod.config.enableBookSignatures) {
            return;
        }

        ItemStack stack = this.player.getInventory().getItem(slotId);
        WrittenBookContent content = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
        if (content != null) {
            stack.set(BookSignatureRegistry.BOOK_SIGNATURE, BookSignatureData.signed(content.author()));
        }
    }
}
