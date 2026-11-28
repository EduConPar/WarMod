package com.warmod.client.fancymenu;

import com.warmod.WarMod;
import de.keksuccino.fancymenu.customization.action.ActionInstance;
import de.keksuccino.fancymenu.customization.action.Executable;
import de.keksuccino.fancymenu.customization.action.blocks.GenericExecutableBlock;
import de.keksuccino.fancymenu.customization.element.AbstractElement;
import de.keksuccino.fancymenu.customization.element.elements.button.custombutton.ButtonElement;
import de.keksuccino.fancymenu.customization.element.elements.inputfield.InputFieldElement;
import de.keksuccino.fancymenu.customization.element.elements.text.v2.TextElement;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayer;
import de.keksuccino.fancymenu.customization.layer.ScreenCustomizationLayerHandler;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;

/**
 * Lo que las pantallas que sustituyen a un menú (ver {@link com.warmod.client.MenuMirrorClient})
 * necesitan de dentro de FancyMenu: que Enter mande lo escrito, y que un texto con scroll vuelva arriba
 * cuando cambia lo que enseña. Solo se carga con FancyMenu.
 */
public final class MirrorScreens {
   /** El texto de un elemento de texto, que FancyMenu guarda protegido y sin getter. */
   private static final Field TEXT_SOURCE = textSource();

   private MirrorScreens() {
   }

   /**
    * Enter en un cuadro de texto de FancyMenu: pulsa el botón visible que manda ese cuadro con
    * {@code /pantalla texto}, igual que si se pulsara a mano. Así hace lo que diga el botón en el
    * layout (en el libro, mandar y vaciar el cuadro), y si el botón está escondido, nada.
    *
    * @return si el Enter era de un cuadro ligado a una variable: entonces ya se ha usado
    */
   public static boolean submit(Screen screen) {
      if (!(screen.getFocused() instanceof EditBox box) || !box.isFocused()) {
         return false;
      }

      List<AbstractElement> elements = elements(screen);
      String variable = null;
      for (AbstractElement element : elements) {
         if (element instanceof InputFieldElement input && input.editBox == box) {
            variable = input.linkedVariable;
            break;
         }
      }

      if (variable == null || variable.isBlank()) {
         return false;
      }

      String reference = "\"" + variable.trim() + "\"";
      for (AbstractElement element : elements) {
         if (element instanceof ButtonElement button && button.shouldRender() && sends(button.getExecutableBlock(), reference)) {
            button.getExecutableBlock().execute();
            return true;
         }
      }

      return true;
   }

   /** ¿Manda ese botón la variable con {@code /pantalla texto}? */
   private static boolean sends(GenericExecutableBlock block, String reference) {
      if (block == null) {
         return false;
      }

      for (Executable executable : block.getExecutables()) {
         if (executable instanceof ActionInstance action
            && action.action != null
            && "sendmessage".equals(action.action.getIdentifier())
            && action.value != null
            && action.value.trim().startsWith("/pantalla texto")
            && action.value.contains(reference)) {
            return true;
         }
      }

      return false;
   }

   /**
    * Los textos con scroll que enseñan la descripción de alguna de esas casillas vuelven arriba: el hilo
    * que se acaba de abrir o de contestar se lee desde el principio, que es lo último.
    */
   public static void scrollToTop(Screen screen, Set<Integer> slots) {
      if (TEXT_SOURCE == null || slots.isEmpty()) {
         return;
      }

      for (AbstractElement element : elements(screen)) {
         if (element instanceof TextElement text && text.enableScrolling && text.scrollArea != null) {
            String source = source(text);
            for (int slot : slots) {
               if (source.contains("pantalla_" + slot + "_descripcion")) {
                  text.scrollArea.verticalScrollBar.setScroll(0.0F);
                  break;
               }
            }
         }
      }
   }

   /** La variable del cuadro de texto que tiene el foco, o null si no hay ninguno. */
   public static String focusedVariable(Screen screen) {
      if (!(screen.getFocused() instanceof EditBox box) || !box.isFocused()) {
         return null;
      }

      for (AbstractElement element : elements(screen)) {
         if (element instanceof InputFieldElement input && input.editBox == box) {
            return input.linkedVariable;
         }
      }

      return null;
   }

   /** Quita el foco del cuadro de texto que lo tenga. */
   public static void blur(Screen screen) {
      screen.setFocused(null);
   }

   private static List<AbstractElement> elements(Screen screen) {
      ScreenCustomizationLayer layer = ScreenCustomizationLayerHandler.getLayerOfScreen(screen);
      return layer == null || layer.allElements == null ? List.of() : layer.allElements;
   }

   private static String source(TextElement text) {
      try {
         return TEXT_SOURCE.get(text) instanceof String source ? source : "";
      } catch (IllegalAccessException e) {
         return "";
      }
   }

   private static Field textSource() {
      try {
         Field field = TextElement.class.getDeclaredField("source");
         field.setAccessible(true);
         return field;
      } catch (ReflectiveOperationException | RuntimeException e) {
         WarMod.LOGGER.warn("FancyMenu: no se encontró el texto de los elementos de texto; no volverán arriba al cambiar", e);
         return null;
      }
   }
}
