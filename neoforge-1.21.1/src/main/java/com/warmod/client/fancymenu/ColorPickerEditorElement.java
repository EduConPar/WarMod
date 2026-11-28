package com.warmod.client.fancymenu;

import de.keksuccino.fancymenu.customization.element.editor.AbstractEditorElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;

/** La rueda de color en el editor: nada propio; la variable se cambia en el fichero del layout. */
public class ColorPickerEditorElement extends AbstractEditorElement<ColorPickerEditorElement, ColorPickerElement> {
   public ColorPickerEditorElement(ColorPickerElement element, LayoutEditorScreen editor) {
      super(element, editor);
   }
}
