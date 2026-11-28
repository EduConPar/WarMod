package com.warmod.client.fancymenu;

import com.warmod.i18n.Msg;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import de.keksuccino.fancymenu.customization.element.SerializedElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;
import net.minecraft.network.chat.Component;

/**
 * El elemento «Lista que se arrastra» del editor de FancyMenu. Sus propiedades van en el fichero del
 * layout: {@code menu_slots} (las casillas de las filas, de arriba abajo, separadas por comas),
 * {@code hover_texture}, {@code ghost_texture}, {@code grip_texture}, {@code lock_texture}, {@code texture_scale},
 * {@code icon_x}, {@code text_x} y {@code line_color}.
 */
public class DragListBuilder extends ElementBuilder<DragListElement, DragListEditorElement> {
   public DragListBuilder() {
      super("warmod_drag_list");
   }

   @Override
   public DragListElement buildDefaultInstance() {
      DragListElement element = new DragListElement(this);
      element.baseWidth = 140;
      element.baseHeight = 144;
      return element;
   }

   @Override
   public DragListElement deserializeElement(SerializedElement serialized) {
      DragListElement element = this.buildDefaultInstance();
      element.slots = text(serialized, "menu_slots", "");
      element.hoverTexture = text(serialized, "hover_texture", "");
      element.ghostTexture = text(serialized, "ghost_texture", "");
      element.gripTexture = text(serialized, "grip_texture", "");
      element.lockTexture = text(serialized, "lock_texture", "");
      try {
         element.textureScale = Float.parseFloat(text(serialized, "texture_scale", "1.5"));
         element.iconX = Integer.parseInt(text(serialized, "icon_x", "3"));
         element.textX = Integer.parseInt(text(serialized, "text_x", "22"));
      } catch (NumberFormatException e) {
         // Se quedan los de por defecto.
      }

      String line = text(serialized, "line_color", "").replace("#", "");
      if (line.matches("[0-9A-Fa-f]{6}")) {
         element.lineColor = 0xFF000000 | Integer.parseInt(line, 16);
      } else if (line.matches("[0-9A-Fa-f]{8}")) {
         element.lineColor = (int)Long.parseLong(line, 16);
      }

      return element;
   }

   private static String text(SerializedElement serialized, String key, String fallback) {
      String value = serialized.getValue(key);
      return value == null || value.isBlank() ? fallback : value.trim();
   }

   @Override
   protected SerializedElement serializeElement(DragListElement element, SerializedElement serialized) {
      serialized.putProperty("menu_slots", element.slots);
      serialized.putProperty("hover_texture", element.hoverTexture);
      serialized.putProperty("ghost_texture", element.ghostTexture);
      serialized.putProperty("grip_texture", element.gripTexture);
      serialized.putProperty("lock_texture", element.lockTexture);
      serialized.putProperty("texture_scale", String.valueOf(element.textureScale));
      serialized.putProperty("icon_x", String.valueOf(element.iconX));
      serialized.putProperty("text_x", String.valueOf(element.textX));
      serialized.putProperty("line_color", String.format("%08X", element.lineColor));
      return serialized;
   }

   @Override
   public DragListEditorElement wrapIntoEditorElement(DragListElement element, LayoutEditorScreen editor) {
      return new DragListEditorElement(element, editor);
   }

   @Override
   public Component getDisplayName(AbstractElement element) {
      return Component.literal(Msg.raw("warmod.ui.fm_drag.1"));
   }

   @Override
   public Component[] getDescription(AbstractElement element) {
      return new Component[]{
         Component.literal(Msg.raw("warmod.ui.fm_drag.2")),
         Component.literal(Msg.raw("warmod.ui.fm_drag.3")),
         Component.literal(Msg.raw("warmod.ui.fm_drag.4"))
      };
   }
}
