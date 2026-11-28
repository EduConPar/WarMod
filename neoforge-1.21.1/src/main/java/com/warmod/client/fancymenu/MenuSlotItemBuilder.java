package com.warmod.client.fancymenu;

import com.warmod.i18n.Msg;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import de.keksuccino.fancymenu.customization.element.SerializedElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;
import net.minecraft.network.chat.Component;

/**
 * El elemento «Objeto de casilla» del editor de FancyMenu. La casilla va en la propiedad
 * {@code menu_slot} del layout; en el editor sale una cabeza para poder colocarlo.
 */
public class MenuSlotItemBuilder extends ElementBuilder<MenuSlotItemElement, MenuSlotItemEditorElement> {
   public MenuSlotItemBuilder() {
      super("warmod_menu_item");
   }

   @Override
   public MenuSlotItemElement buildDefaultInstance() {
      MenuSlotItemElement element = new MenuSlotItemElement(this);
      element.baseWidth = 16;
      element.baseHeight = 16;
      return element;
   }

   @Override
   public MenuSlotItemElement deserializeElement(SerializedElement serialized) {
      MenuSlotItemElement element = this.buildDefaultInstance();
      try {
         element.slot = Integer.parseInt(String.valueOf(serialized.getValue("menu_slot")).trim());
      } catch (NumberFormatException e) {
         element.slot = 0;
      }

      return element;
   }

   @Override
   protected SerializedElement serializeElement(MenuSlotItemElement element, SerializedElement serialized) {
      serialized.putProperty("menu_slot", String.valueOf(element.slot));
      return serialized;
   }

   @Override
   public MenuSlotItemEditorElement wrapIntoEditorElement(MenuSlotItemElement element, LayoutEditorScreen editor) {
      return new MenuSlotItemEditorElement(element, editor);
   }

   @Override
   public Component getDisplayName(AbstractElement element) {
      return Component.literal(Msg.raw("warmod.ui.fm_slot_item.1") + (element instanceof MenuSlotItemElement item ? " " + item.slot : ""));
   }

   @Override
   public Component[] getDescription(AbstractElement element) {
      return new Component[]{
         Component.literal(Msg.raw("warmod.ui.fm_slot_item.2")),
         Component.literal(Msg.raw("warmod.ui.fm_slot_item.3")),
         Component.literal(Msg.raw("warmod.ui.fm_slot_item.4"))
      };
   }
}
