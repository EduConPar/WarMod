package com.warmod.client.fancymenu;

import com.warmod.i18n.Msg;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import de.keksuccino.fancymenu.customization.element.SerializedElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;
import net.minecraft.network.chat.Component;

/**
 * El elemento «Nexo de casilla» del editor de FancyMenu. La casilla va en la propiedad
 * {@code menu_slot} del layout; en el editor sale un nexo blanco para poder colocarlo.
 */
public class MenuSlotNexusBuilder extends ElementBuilder<MenuSlotNexusElement, MenuSlotNexusEditorElement> {
   public MenuSlotNexusBuilder() {
      super("warmod_menu_nexus");
   }

   @Override
   public MenuSlotNexusElement buildDefaultInstance() {
      MenuSlotNexusElement element = new MenuSlotNexusElement(this);
      element.baseWidth = 40;
      element.baseHeight = 90;
      return element;
   }

   @Override
   public MenuSlotNexusElement deserializeElement(SerializedElement serialized) {
      MenuSlotNexusElement element = this.buildDefaultInstance();
      try {
         element.slot = Integer.parseInt(String.valueOf(serialized.getValue("menu_slot")).trim());
      } catch (NumberFormatException e) {
         element.slot = 0;
      }

      return element;
   }

   @Override
   protected SerializedElement serializeElement(MenuSlotNexusElement element, SerializedElement serialized) {
      serialized.putProperty("menu_slot", String.valueOf(element.slot));
      return serialized;
   }

   @Override
   public MenuSlotNexusEditorElement wrapIntoEditorElement(MenuSlotNexusElement element, LayoutEditorScreen editor) {
      return new MenuSlotNexusEditorElement(element, editor);
   }

   @Override
   public Component getDisplayName(AbstractElement element) {
      return Component.literal(Msg.raw("warmod.ui.fm_slot_nexus.1") + (element instanceof MenuSlotNexusElement nexus ? " " + nexus.slot : ""));
   }

   @Override
   public Component[] getDescription(AbstractElement element) {
      return new Component[]{
         Component.literal(Msg.raw("warmod.ui.fm_slot_nexus.2")),
         Component.literal(Msg.raw("warmod.ui.fm_slot_nexus.3")),
         Component.literal(Msg.raw("warmod.ui.fm_slot_nexus.4"))
      };
   }
}
