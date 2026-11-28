package com.warmod.client.fancymenu;

import com.warmod.i18n.Msg;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.ElementBuilder;
import de.keksuccino.fancymenu.customization.element.SerializedElement;
import de.keksuccino.fancymenu.customization.layout.editor.LayoutEditorScreen;
import net.minecraft.network.chat.Component;

/**
 * El elemento «Busto de personaje N» del editor de FancyMenu. Hay uno por hueco en vez de uno con un
 * campo para el número: así no hace falta menú propio en el editor, basta con colocarlo y darle tamaño.
 */
public class CharacterBustBuilder extends ElementBuilder<CharacterBustElement, CharacterBustEditorElement> {
   private final int slot;

   public CharacterBustBuilder(int slot) {
      super("warmod_character_bust_" + slot);
      this.slot = slot;
   }

   @Override
   public CharacterBustElement buildDefaultInstance() {
      CharacterBustElement element = new CharacterBustElement(this, this.slot);
      element.baseWidth = 56;
      element.baseHeight = 70;
      return element;
   }

   @Override
   public CharacterBustElement deserializeElement(SerializedElement serialized) {
      return this.buildDefaultInstance();
   }

   @Override
   protected SerializedElement serializeElement(CharacterBustElement element, SerializedElement serialized) {
      return serialized;
   }

   @Override
   public CharacterBustEditorElement wrapIntoEditorElement(CharacterBustElement element, LayoutEditorScreen editor) {
      return new CharacterBustEditorElement(element, editor);
   }

   @Override
   public Component getDisplayName(AbstractElement element) {
      return Component.literal(Msg.raw("warmod.ui.fm_bust.1") + this.slot);
   }

   @Override
   public Component[] getDescription(AbstractElement element) {
      return new Component[]{
         Component.literal(Msg.raw("warmod.ui.fm_bust.2")),
         Component.literal(Msg.raw("warmod.ui.fm_bust.3") + this.slot + "."),
         Component.literal(Msg.raw("warmod.ui.fm_bust.4"))
      };
   }
}
