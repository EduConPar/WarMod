package com.warmod.client.fancymenu;

import de.keksuccino.fancymenu.customization.element.editor.AbstractEditorElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;

/** El jugador de casilla en el editor: nada propio; la casilla se cambia en el fichero del layout. */
public class MenuSlotPlayerEditorElement extends AbstractEditorElement<MenuSlotPlayerEditorElement, MenuSlotPlayerElement> {
   public MenuSlotPlayerEditorElement(MenuSlotPlayerElement element, LayoutEditorScreen editor) {
      super(element, editor);
   }
}
