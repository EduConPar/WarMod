package com.warmod.client.fancymenu;

import de.keksuccino.fancymenu.customization.element.editor.AbstractEditorElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;

/** El texto de casilla en el editor: nada propio; la casilla se cambia en el fichero del layout. */
public class MenuSlotTextEditorElement extends AbstractEditorElement<MenuSlotTextEditorElement, MenuSlotTextElement> {
   public MenuSlotTextEditorElement(MenuSlotTextElement element, LayoutEditorScreen editor) {
      super(element, editor);
   }
}
