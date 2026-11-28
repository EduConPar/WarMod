package com.warmod.fancymenu;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Lo que hay en el menú abierto, para que una pantalla de FancyMenu lo enseñe en su lugar.
 *
 * @param containerId el del menú, para no aplicarlo a otro que se haya abierto entretanto
 * @param key         la clave del menú (ver {@link MenuKeys})
 * @param gui         la pantalla de FancyMenu que lo sustituye; vacía para volver al cofre
 * @param slots       las casillas del menú que no son del inventario del jugador y tienen algo
 */
public record MenuMirrorPayload(int containerId, String key, String gui, List<SlotView> slots) implements CustomPacketPayload {
   public static final Type<MenuMirrorPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("warmod", "menu_mirror"));
   public static final StreamCodec<RegistryFriendlyByteBuf, MenuMirrorPayload> CODEC = StreamCodec.composite(
      ByteBufCodecs.VAR_INT, MenuMirrorPayload::containerId,
      ByteBufCodecs.STRING_UTF8, MenuMirrorPayload::key,
      ByteBufCodecs.STRING_UTF8, MenuMirrorPayload::gui,
      SlotView.CODEC.apply(ByteBufCodecs.list()), MenuMirrorPayload::slots,
      MenuMirrorPayload::new
   );

   /** Una casilla: su número en el menú (el de {@code /pantalla clic}) y lo que se ve de su objeto. */
   public record SlotView(int slot, String item, int count, String name, String lore) {
      public static final StreamCodec<RegistryFriendlyByteBuf, SlotView> CODEC = StreamCodec.composite(
         ByteBufCodecs.VAR_INT, SlotView::slot,
         ByteBufCodecs.STRING_UTF8, SlotView::item,
         ByteBufCodecs.VAR_INT, SlotView::count,
         ByteBufCodecs.STRING_UTF8, SlotView::name,
         ByteBufCodecs.STRING_UTF8, SlotView::lore,
         SlotView::new
      );
   }

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }
}
