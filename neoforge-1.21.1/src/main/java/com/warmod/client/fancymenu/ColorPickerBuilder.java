package com.warmod.client.fancymenu;

import com.warmod.i18n.Msg;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import de.keksuccino.fancymenu.customization.element.SerializedElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;
import net.minecraft.network.chat.Component;

/** El elemento «Rueda de color» del editor de FancyMenu: la variable va en la propiedad {@code picker_variable}. */
public class ColorPickerBuilder extends ElementBuilder<ColorPickerElement, ColorPickerEditorElement> {
   public ColorPickerBuilder() {
      super("warmod_color_picker");
   }

   @Override
   public ColorPickerElement buildDefaultInstance() {
      ColorPickerElement element = new ColorPickerElement(this);
      element.baseWidth = 80;
      element.baseHeight = 70;
      return element;
   }

   @Override
   public ColorPickerElement deserializeElement(SerializedElement serialized) {
      ColorPickerElement element = this.buildDefaultInstance();
      String variable = serialized.getValue("picker_variable");
      if (variable != null && !variable.isBlank()) {
         element.variable = variable.trim();
      }

      return element;
   }

   @Override
   protected SerializedElement serializeElement(ColorPickerElement element, SerializedElement serialized) {
      serialized.putProperty("picker_variable", element.variable);
      return serialized;
   }

   @Override
   public ColorPickerEditorElement wrapIntoEditorElement(ColorPickerElement element, LayoutEditorScreen editor) {
      return new ColorPickerEditorElement(element, editor);
   }

   @Override
   public Component getDisplayName(AbstractElement element) {
      return Component.literal(Msg.raw("warmod.ui.fm_color.1"));
   }

   @Override
   public Component[] getDescription(AbstractElement element) {
      return new Component[]{
         Component.literal(Msg.raw("warmod.ui.fm_color.2")),
         Component.literal(Msg.raw("warmod.ui.fm_color.3")),
         Component.literal(Msg.raw("warmod.ui.fm_color.4"))
      };
   }
}
