package com.warmod.client.fancymenu;

import de.keksuccino.fancymenu.customization.element.editor.AbstractEditorElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;

/** El color de casilla en el editor: nada propio; la casilla se cambia en el fichero del layout. */
public class MenuSlotColorEditorElement extends AbstractEditorElement<MenuSlotColorEditorElement, MenuSlotColorElement> {
   public MenuSlotColorEditorElement(MenuSlotColorElement element, LayoutEditorScreen editor) {
      super(element, editor);
   }
}
