package com.warmod.client.fancymenu;

import de.keksuccino.fancymenu.customization.element.editor.AbstractEditorElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;

/** El busto en el editor: nada propio, solo lo de cualquier elemento (posición, tamaño, requisitos). */
public class CharacterBustEditorElement extends AbstractEditorElement<CharacterBustEditorElement, CharacterBustElement> {
   public CharacterBustEditorElement(CharacterBustElement element, LayoutEditorScreen editor) {
      super(element, editor);
   }
}
