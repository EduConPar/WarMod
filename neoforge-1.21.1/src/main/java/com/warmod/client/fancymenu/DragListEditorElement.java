package com.warmod.client.fancymenu;

import de.keksuccino.fancymenu.customization.element.editor.AbstractEditorElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;

/** La lista que se arrastra en el editor: nada propio; las propiedades se cambian en el fichero del layout. */
public class DragListEditorElement extends AbstractEditorElement<DragListEditorElement, DragListElement> {
   public DragListEditorElement(DragListElement element, LayoutEditorScreen editor) {
      super(element, editor);
   }
}
