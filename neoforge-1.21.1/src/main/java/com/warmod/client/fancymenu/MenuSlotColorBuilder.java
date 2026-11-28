package com.warmod.client.fancymenu;

import com.warmod.i18n.Msg;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import de.keksuccino.fancymenu.customization.element.SerializedElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;
import net.minecraft.network.chat.Component;

/** El elemento «Color de casilla» del editor de FancyMenu. La casilla va en la propiedad {@code menu_slot}. */
public class MenuSlotColorBuilder extends ElementBuilder<MenuSlotColorElement, MenuSlotColorEditorElement> {
   public MenuSlotColorBuilder() {
      super("warmod_menu_color");
   }

   @Override
   public MenuSlotColorElement buildDefaultInstance() {
      MenuSlotColorElement element = new MenuSlotColorElement(this);
      element.baseWidth = 16;
      element.baseHeight = 16;
      return element;
   }

   @Override
   public MenuSlotColorElement deserializeElement(SerializedElement serialized) {
      MenuSlotColorElement element = this.buildDefaultInstance();
      try {
         element.slot = Integer.parseInt(String.valueOf(serialized.getValue("menu_slot")).trim());
      } catch (NumberFormatException e) {
         element.slot = 0;
      }

      return element;
   }

   @Override
   protected SerializedElement serializeElement(MenuSlotColorElement element, SerializedElement serialized) {
      serialized.putProperty("menu_slot", String.valueOf(element.slot));
      return serialized;
   }

   @Override
   public MenuSlotColorEditorElement wrapIntoEditorElement(MenuSlotColorElement element, LayoutEditorScreen editor) {
      return new MenuSlotColorEditorElement(element, editor);
   }

   @Override
   public Component getDisplayName(AbstractElement element) {
      return Component.literal(Msg.raw("warmod.ui.fm_slot_color.1") + (element instanceof MenuSlotColorElement color ? " " + color.slot : ""));
   }

   @Override
   public Component[] getDescription(AbstractElement element) {
      return new Component[]{
         Component.literal(Msg.raw("warmod.ui.fm_slot_color.2")),
         Component.literal(Msg.raw("warmod.ui.fm_slot_color.3")),
         Component.literal(Msg.raw("warmod.ui.fm_slot_color.4"))
      };
   }
}
