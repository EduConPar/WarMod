package com.warmod.client.fancymenu;

import de.keksuccino.fancymenu.customization.element.editor.AbstractEditorElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;

/** El nexo de casilla en el editor: nada propio; la casilla se cambia en el fichero del layout. */
public class MenuSlotNexusEditorElement extends AbstractEditorElement<MenuSlotNexusEditorElement, MenuSlotNexusElement> {
   public MenuSlotNexusEditorElement(MenuSlotNexusElement element, LayoutEditorScreen editor) {
      super(element, editor);
   }
}
