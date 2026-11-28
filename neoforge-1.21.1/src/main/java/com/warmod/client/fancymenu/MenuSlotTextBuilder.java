package com.warmod.client.fancymenu;

import com.warmod.i18n.Msg;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import de.keksuccino.fancymenu.customization.element.SerializedElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;
import net.minecraft.network.chat.Component;

/**
 * El elemento «Texto de casilla» del editor de FancyMenu: el nombre del objeto de una casilla, en su
 * color y con contorno si lo trae. La casilla va en la propiedad {@code menu_slot} del layout.
 */
public class MenuSlotTextBuilder extends ElementBuilder<MenuSlotTextElement, MenuSlotTextEditorElement> {
   public MenuSlotTextBuilder() {
      super("warmod_menu_text");
   }

   @Override
   public MenuSlotTextElement buildDefaultInstance() {
      MenuSlotTextElement element = new MenuSlotTextElement(this);
      element.baseWidth = 100;
      element.baseHeight = 16;
      return element;
   }

   @Override
   public MenuSlotTextElement deserializeElement(SerializedElement serialized) {
      MenuSlotTextElement element = this.buildDefaultInstance();
      try {
         element.slot = Integer.parseInt(String.valueOf(serialized.getValue("menu_slot")).trim());
      } catch (NumberFormatException e) {
         element.slot = 0;
      }

      String align = serialized.getValue("text_align");
      element.align = align == null || align.isBlank() ? "center" : align.trim();
      try {
         String scale = serialized.getValue("text_scale");
         element.scale = scale == null || scale.isBlank() ? 0.0F : Float.parseFloat(scale.trim());
      } catch (NumberFormatException e) {
         element.scale = 0.0F;
      }

      element.shadow = "true".equals(String.valueOf(serialized.getValue("text_shadow")).trim());
      return element;
   }

   @Override
   protected SerializedElement serializeElement(MenuSlotTextElement element, SerializedElement serialized) {
      serialized.putProperty("menu_slot", String.valueOf(element.slot));
      serialized.putProperty("text_align", element.align);
      serialized.putProperty("text_scale", String.valueOf(element.scale));
      serialized.putProperty("text_shadow", String.valueOf(element.shadow));
      return serialized;
   }

   @Override
   public MenuSlotTextEditorElement wrapIntoEditorElement(MenuSlotTextElement element, LayoutEditorScreen editor) {
      return new MenuSlotTextEditorElement(element, editor);
   }

   @Override
   public Component getDisplayName(AbstractElement element) {
      return Component.literal(Msg.raw("warmod.ui.fm_slot_text.1") + (element instanceof MenuSlotTextElement text ? " " + text.slot : ""));
   }

   @Override
   public Component[] getDescription(AbstractElement element) {
      return new Component[]{
         Component.literal(Msg.raw("warmod.ui.fm_slot_text.2")),
         Component.literal(Msg.raw("warmod.ui.fm_slot_text.3")),
         Component.literal(Msg.raw("warmod.ui.fm_slot_text.4"))
      };
   }
}
