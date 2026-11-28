package com.warmod.book;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Pinta la firma del libro en su tooltip.
 *
 * <p>En Fabric bastaba con apuntar el componente en
 * {@code ItemComponentTooltipProviderRegistry}, que lo colaba detrás del contenido del libro. En
 * 1.21.1 vanilla solo consulta {@link net.minecraft.world.item.component.TooltipProvider} para los
 * componentes que el propio item conoce, así que en NeoForge la vía es el evento de tooltip: se
 * añaden las líneas al final, que es justo donde caían antes.
 */
public final class BookSignatureTooltip {
    private BookSignatureTooltip() {
    }

    public static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        BookSignatureData data = stack.get(BookSignatureRegistry.BOOK_SIGNATURE.get());
        if (data != null) {
            data.addToTooltip(event.getContext(), event.getToolTip()::add, event.getFlags());
        }
    }
}
