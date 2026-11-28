package com.warmod.client.fancymenu;

import de.keksuccino.fancymenu.customization.element.editor.AbstractEditorElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;

/** El objeto de casilla en el editor: nada propio; la casilla se cambia en el fichero del layout. */
public class MenuSlotItemEditorElement extends AbstractEditorElement<MenuSlotItemEditorElement, MenuSlotItemElement> {
   public MenuSlotItemEditorElement(MenuSlotItemElement element, LayoutEditorScreen editor) {
      super(element, editor);
   }
}
