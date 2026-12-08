package com.warmod.client;

import com.warmod.WarMod;
import com.warmod.fancymenu.MenuMirrorPayload;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * El lado del cliente de {@link com.warmod.fancymenu.MenuMirror}: pasa el menú abierto a variables de
 * FancyMenu y pone o quita la pantalla que lo sustituye.
 *
 * <p>Variables, por casilla {@code N} (la de {@code /pantalla clic N}): {@code pantalla_N_objeto} (id),
 * {@code pantalla_N_cantidad}, {@code pantalla_N_nombre} y {@code pantalla_N_descripcion} (las líneas
 * separadas por saltos). Además {@code pantalla_clave}. Las casillas vacías quedan con la cadena vacía.
 *
 * <p>Los saltos de línea de la descripción llegan tal cual: FancyMenu sustituye las variables antes de
 * partir el texto en líneas, así que un elemento de texto la enseña en varias.
 *
 * <p>La pantalla se abre encima del cofre sin cerrarlo, y el cofre se guarda: si el menú pasa a una
 * página sin pantalla, se vuelve a él. Cuando el servidor cierra el menú, Minecraft cierra las dos.
 * ESC cierra el menú entero; si no, FancyMenu volvería al cofre de detrás.
 *
 * <p>Un cuadro de texto ligado a la variable {@code pantalla_buscar} busca mientras se escribe: cuando
 * deja de cambiar un momento, se manda con {@code /pantalla buscar}. Se hace desde aquí porque FancyMenu
 * no tiene acción «al cambiar el texto», y {@code getvariable} da «0» con el cuadro vacío.
 */
public final class MenuMirrorClient {
   private static final Set<Integer> SET_SLOTS = new HashSet<>();
   private static final String SEARCH_VARIABLE = "pantalla_buscar";
   /** Un cuadro ligado a {@code pantalla_texto_<palabra>} manda {@code /pantalla texto <palabra> <texto>} al dejarlo. */
   private static final String COMMIT_PREFIX = "pantalla_texto_";
   private static final String VARIABLE_KEY = "warmod_variable";
   /** El último valor que el servidor dio a cada variable (ver {@code MenuMirror.VARIABLE}). */
   private static final java.util.Map<String, String> SERVER_VALUES = new java.util.HashMap<>();
   private static String focusedBefore;
   /** Cuánto tiene que estar quieto el buscador antes de mandarlo, para no mandar cada letra. */
   private static final long SEARCH_DELAY_MS = 250L;
   private static String searchSent = "";
   private static String searchSeen = "";
   private static long searchSeenAt;
   /** Lo último que se le dio a cada variable, para no repetirlo. */
   private static final java.util.Map<String, String> SENT = new java.util.HashMap<>();
   private static Screen opened;
   private static String openedGui = "";
   private static Screen container;
   /** La «pantalla» que da el servidor a los menús del libro cuando lo pinta warMod (ver {@code MenuMirror}). */
   private static final String NATIVE_BOOK = "warmod:libro";

   private MenuMirrorClient() {
   }

   public static void apply(MenuMirrorPayload payload) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player == null || minecraft.player.containerMenu.containerId != payload.containerId()) {
         return;
      }

      MenuPalette.update(minecraft.player.containerMenu);
      if (applyNative(minecraft, payload)) {
         return;
      }

      syncServerVariables(minecraft);
      Set<Integer> changed = setVariables(payload);
      boolean showingOurs = opened != null && minecraft.screen == opened;
      if (payload.gui().isEmpty()) {
         if (showingOurs && container != null) {
            minecraft.setScreen(container);
         }

         opened = null;
         openedGui = "";
         return;
      }

      if (showingOurs && payload.gui().equals(openedGui)) {
         if (!changed.isEmpty() && net.neoforged.fml.ModList.get().isLoaded("fancymenu")) {
            com.warmod.client.fancymenu.MirrorScreens.scrollToTop(opened, changed);
         }

         return;
      }

      Screen base = showingOurs ? container : minecraft.screen;
      Screen screen = FancyMenuScreens.create(payload.gui(), base);
      if (screen != null) {
         container = base;
         opened = screen;
         openedGui = payload.gui();
         // Pantalla nueva, menú nuevo: en el servidor no hay filtro todavía.
         searchSent = "";
         searchSeen = "";
         focusedBefore = null;
         minecraft.setScreen(screen);
      }
   }

   /**
    * El libro de la compañía pintado por warMod ({@code warmod:libro}): sus páginas van en una
    * {@link com.warmod.client.book.BookScreen} encima del cofre, y el almacén, en el cofre mismo con otra cara.
    *
    * @return si el menú es del libro y ya está puesta su pantalla
    */
   private static boolean applyNative(Minecraft minecraft, MenuMirrorPayload payload) {
      Screen current = minecraft.screen;
      if (!NATIVE_BOOK.equals(payload.gui())) {
         // Una página que ya no es del libro: se vuelve al cofre de detrás y sigue lo de siempre.
         if (current instanceof com.warmod.client.book.BookScreen && container != null) {
            minecraft.setScreen(container);
         }

         return false;
      }

      opened = null;
      openedGui = "";
      boolean protection = payload.key().equals(com.warmod.client.book.Book.PROTECTION_KEY);
      if (payload.key().equals(com.warmod.client.book.Book.OFFER_KEY)) {
         var window = minecraft.getWindow();
         // La oferta también es su cofre con otra cara: las casillas del precio y el inventario son las de verdad.
         boolean same = current instanceof com.warmod.client.book.BookOfferScreen open && open.getMenu() == minecraft.player.containerMenu;
         if (!same && com.warmod.client.book.BookStorageScreen.fits(window.getGuiScaledWidth(), window.getGuiScaledHeight())) {
            minecraft.setScreen(new com.warmod.client.book.BookOfferScreen(minecraft.player.containerMenu, minecraft.player.getInventory(),
               current == null ? net.minecraft.network.chat.Component.empty() : current.getTitle()));
         }
      } else if (payload.key().equals(com.warmod.client.book.Book.STORAGE_KEY) || protection) {
         var window = minecraft.getWindow();
         // Las dos son el cofre de verdad con las casillas recolocadas; si ya está puesta la de este menú, se queda.
         boolean same = current instanceof com.warmod.client.book.BookStorageScreen open && open.getMenu() == minecraft.player.containerMenu;
         if (!same && com.warmod.client.book.BookStorageScreen.fits(window.getGuiScaledWidth(), window.getGuiScaledHeight())) {
            minecraft.setScreen(new com.warmod.client.book.BookStorageScreen(minecraft.player.containerMenu, minecraft.player.getInventory(),
               current == null ? net.minecraft.network.chat.Component.empty() : current.getTitle(), protection));
         }
      } else if (current instanceof com.warmod.client.book.BookScreen book) {
         book.update(payload.key());
      } else {
         container = current;
         com.warmod.client.book.Book.menuTitle = current == null ? "" : current.getTitle().getString();
         minecraft.setScreen(new com.warmod.client.book.BookScreen(payload.key()));
      }

      return true;
   }

   /** Cada tick: si el buscador de la pantalla ha cambiado y lleva un momento quieto, al servidor. */
   public static void tick() {
      Minecraft minecraft = Minecraft.getInstance();
      if (opened == null || minecraft.screen != opened || minecraft.player == null || !net.neoforged.fml.ModList.get().isLoaded("fancymenu")) {
         return;
      }

      // Un cuadro de los que confirman al dejarlos: si ya no tiene el foco, se manda lo escrito.
      String focused = com.warmod.client.fancymenu.MirrorScreens.focusedVariable(opened);
      if (focusedBefore != null && !focusedBefore.equals(focused)) {
         commit(minecraft, focusedBefore);
      }

      focusedBefore = focused != null && focused.startsWith(COMMIT_PREFIX) ? focused : null;

      String value = variable(SEARCH_VARIABLE).trim();
      long now = net.minecraft.Util.getMillis();
      if (!value.equals(searchSeen)) {
         searchSeen = value;
         searchSeenAt = now;
         return;
      }

      if (!value.equals(searchSent) && now - searchSeenAt >= SEARCH_DELAY_MS) {
         searchSent = value;
         minecraft.player.connection.sendCommand(value.isEmpty() ? "pantalla buscar" : "pantalla buscar " + value);
      }
   }

   /**
    * Manda lo escrito en un cuadro {@code pantalla_texto_<palabra>}, si ha cambiado desde lo que dio el
    * servidor. Vaciarlo también cuenta (una descripción que se borra), salvo que el servidor no le
    * hubiera dado nada todavía.
    */
   private static void commit(Minecraft minecraft, String variableName) {
      String value = variable(variableName).trim();
      String server = SERVER_VALUES.get(variableName);
      if (value.equals(server == null ? "" : server) || minecraft.player == null) {
         return;
      }

      SERVER_VALUES.put(variableName, value);
      String word = variableName.substring(COMMIT_PREFIX.length());
      minecraft.player.connection.sendCommand(value.isEmpty() ? "pantalla texto " + word : "pantalla texto " + word + " " + value);
   }

   /**
    * Manda ya una variable {@code pantalla_texto_<palabra>} que no es de un cuadro de texto, como la de
    * una rueda de color al soltarla.
    */
   public static void commitVariable(String variableName) {
      Minecraft minecraft = Minecraft.getInstance();
      if (opened != null && minecraft.screen == opened && variableName != null && variableName.startsWith(COMMIT_PREFIX)) {
         commit(minecraft, variableName);
      }
   }

   /**
    * Antes de que un clic llegue a la pantalla, se manda lo escrito en el cuadro que tiene el foco. Si
    * no, al pulsar «Guardar» con el cuadro aún abierto, el clic llegaría al servidor antes que el texto,
    * que se manda en el tick siguiente al perder el foco.
    */
   public static void onMousePressed(net.neoforged.neoforge.client.event.ScreenEvent.MouseButtonPressed.Pre event) {
      Minecraft minecraft = Minecraft.getInstance();
      if (opened == null || event.getScreen() != opened || minecraft.player == null || !net.neoforged.fml.ModList.get().isLoaded("fancymenu")) {
         return;
      }

      String focused = com.warmod.client.fancymenu.MirrorScreens.focusedVariable(opened);
      if (focused != null && focused.startsWith(COMMIT_PREFIX)) {
         commit(minecraft, focused);
      }
   }

   /**
    * Los objetos del menú que llevan {@code warmod_variable} dan su nombre a esa variable de FancyMenu,
    * cuando cambia en el servidor. No se toca la del cuadro que se está escribiendo.
    */
   private static void syncServerVariables(Minecraft minecraft) {
      if (!net.neoforged.fml.ModList.get().isLoaded("fancymenu")) {
         return;
      }

      String focused = opened != null && minecraft.screen == opened ? com.warmod.client.fancymenu.MirrorScreens.focusedVariable(opened) : null;
      var menu = minecraft.player.containerMenu;
      for (int i = 0; i < menu.slots.size(); i++) {
         var stack = menu.getSlot(i).getItem();
         var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
         if (data == null) {
            continue;
         }

         var tag = data.copyTag();
         if (!tag.contains(VARIABLE_KEY, net.minecraft.nbt.Tag.TAG_STRING)) {
            continue;
         }

         String name = tag.getString(VARIABLE_KEY);
         String value = stack.getHoverName().getString();
         if (value.equals(SERVER_VALUES.get(name)) || name.equals(focused)) {
            continue;
         }

         SERVER_VALUES.put(name, value);
         try {
            Class.forName("de.keksuccino.fancymenu.customization.variables.VariableHandler")
               .getMethod("setVariable", String.class, String.class).invoke(null, name, value);
         } catch (ReflectiveOperationException | LinkageError e) {
            WarMod.LOGGER.error("No se pudo poner la variable {} de FancyMenu", name, e);
         }
      }
   }

   /** El valor de una variable de FancyMenu, o la cadena vacía si no existe. */
   private static String variable(String name) {
      try {
         Object value = Class.forName("de.keksuccino.fancymenu.customization.variables.VariableHandler")
            .getMethod("getVariableValue", String.class)
            .invoke(null, name);
         return value instanceof String text ? text : "";
      } catch (ReflectiveOperationException | LinkageError e) {
         return "";
      }
   }

   /**
    * Teclas sobre la pantalla de FancyMenu. ESC cierra el menú del servidor, no solo la pantalla. Enter
    * en un cuadro de texto pulsa el botón que lo manda con {@code /pantalla texto}.
    */
   public static void onKeyPressed(net.neoforged.neoforge.client.event.ScreenEvent.KeyPressed.Pre event) {
      Minecraft minecraft = Minecraft.getInstance();
      if (opened == null || event.getScreen() != opened || minecraft.player == null) {
         return;
      }

      int key = event.getKeyCode();
      if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
         opened = null;
         openedGui = "";
         container = null;
         minecraft.player.closeContainer();
         event.setCanceled(true);
      } else if ((key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER)
         && net.neoforged.fml.ModList.get().isLoaded("fancymenu")) {
         String focused = com.warmod.client.fancymenu.MirrorScreens.focusedVariable(opened);
         if (focused != null && focused.startsWith(COMMIT_PREFIX)) {
            // Enter en uno de los que confirman al dejarlos: se deja, y el tick lo manda.
            com.warmod.client.fancymenu.MirrorScreens.blur(opened);
            event.setCanceled(true);
         } else if (com.warmod.client.fancymenu.MirrorScreens.submit(opened)) {
            event.setCanceled(true);
         }
      }
   }

   /** @return las casillas cuya descripción ha cambiado, para devolver arriba los textos que la enseñan */
   private static Set<Integer> setVariables(MenuMirrorPayload payload) {
      Set<Integer> changed = new HashSet<>();
      if (!net.neoforged.fml.ModList.get().isLoaded("fancymenu")) {
         return changed;
      }

      try {
         Method set = Class.forName("de.keksuccino.fancymenu.customization.variables.VariableHandler")
            .getMethod("setVariable", String.class, String.class);
         Setter setter = (name, value) -> {
            // Casi todas repiten valor de una vez a otra: solo se toca lo que cambia.
            if (!value.equals(SENT.put(name, value))) {
               set.invoke(null, name, value);
            }
         };
         setter.set("pantalla_clave", payload.key());
         Set<Integer> now = new HashSet<>();
         for (MenuMirrorPayload.SlotView slot : payload.slots()) {
            String prefix = "pantalla_" + slot.slot() + "_";
            if (!slot.lore().equals(SENT.get(prefix + "descripcion"))) {
               changed.add(slot.slot());
            }

            setter.set(prefix + "objeto", slot.item());
            setter.set(prefix + "cantidad", String.valueOf(slot.count()));
            setter.set(prefix + "nombre", slot.name());
            setter.set(prefix + "descripcion", slot.lore());

            now.add(slot.slot());
         }

         // Lo que tenía algo y ya no: vacío, para que la pantalla no enseñe lo de la página anterior.
         for (int old : SET_SLOTS) {
            if (!now.contains(old)) {
               changed.add(old);
               String prefix = "pantalla_" + old + "_";
               for (String field : new String[]{"objeto", "cantidad", "nombre", "descripcion"}) {
                  setter.set(prefix + field, "");
               }
            }
         }

         SET_SLOTS.clear();
         SET_SLOTS.addAll(now);
      } catch (ReflectiveOperationException | LinkageError e) {
         WarMod.LOGGER.error("No se pudo pasar el menú abierto a variables de FancyMenu", e);
      }

      return changed;
   }

   @FunctionalInterface
   private interface Setter {
      void set(String name, String value) throws ReflectiveOperationException;
   }
}
