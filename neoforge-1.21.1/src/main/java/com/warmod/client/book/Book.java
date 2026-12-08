package com.warmod.client.book;

import com.warmod.client.MemberMannequin;
import com.warmod.company.CompanyEntities;
import com.warmod.company.NexusEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;

/**
 * Lo que comparten la pantalla del libro y la del almacén: leer las casillas del menú abierto, el libro
 * con sus pestañas y las figuras que pinta el motor (el nexo y el miembro).
 */
public final class Book {
   public static final String PAGE_PREFIX = "warmod:compania/libro/";
   public static final String CONTRACTS_PREFIX = "warmod:contratos/";
   public static final String PROMPT_KEY = CONTRACTS_PREFIX + "texto";
   /** El título del menú de detrás, que es la pregunta de un cuadro de texto. */
   public static String menuTitle = "";
   public static final String NATION_PREFIX = "warmod:nacion/";
   public static final String WAR_PREFIX = "warmod:guerra/";
   /** ¿Es de una nación el libro que se está viendo? Lo deciden sus pantallas; los contratos y los cuadros de texto lo heredan. */
   public static boolean nation;
   /** La última pantalla del libro de la nación que se pintó, para saber qué había detrás de un cuadro de texto. */
   public static String lastKey = "";
   /** La protección de la nación: como el almacén, es un cofre con casillas de verdad. */
   public static final String PROTECTION_KEY = NATION_PREFIX + "ProtectionScreen";
   public static final String STORAGE_KEY = "warmod:NexusStorageMenu";
   /** Redactar una oferta de contrato: otro cofre con casillas de verdad, las del precio. */
   public static final String OFFER_KEY = "warmod:OfferMenu";
   private static final String SCREEN_TEXT = "warmod_pantalla_texto";
   private static final String BANNER = "warmod_nexo_estandarte";

   /** Una pestaña: su nombre en las claves y en las texturas, su casilla en el libro y el color de su etiqueta. */
   public record Tab(String name, int slot, int color) {
   }

   public static final Tab[] TABS = {
      new Tab("campamento", 8, 0x6F2592),
      new Tab("contratos", 17, 0x8F2347),
      new Tab("correo", 26, 0x3D5E00),
      new Tab("miembros", 35, 0x235D85),
      new Tab("personalizacion", 44, 0x723F13),
      new Tab("almacen", 53, 0xA0500F),
   };
   /** Las del libro de la nación, que no son casillas: las que comparte con la compañía, en su mismo orden. */
   public static final Tab[] NATION_TABS = {
      new Tab("nacion", -1, 0x8A5A00),
      new Tab("territorio", -1, 0x0F6E64),
      new Tab("contratos", -1, 0x8F2347),
      new Tab("correo", -1, 0x3D5E00),
      new Tab("miembros", -1, 0x235D85),
      new Tab("personalizacion", -1, 0x723F13),
      new Tab("guerras", -1, 0x8A1E14),
      new Tab("proteccion", -1, 0x4A5A70),
   };
   /** 0 no está, 1 se puede abrir, 2 apagada. Lo que se vio en la portada de la nación. */
   private static final int[] NATION_STATE = {1, 1, 1, 1, 1, 1, 1, 0};
   // Las pestañas de los dos libros: todas del mismo tamaño, pegadas al mismo canto y a la misma distancia.
   private static final float TAB_X = 169;
   private static final float TAB_TOP = -100;
   private static final float TAB_STEP = 23;
   private static final float TAB_W = 22 * Ui.T;
   private static final float TAB_H = 13 * Ui.T;
   /** Lo que asoman de más la elegida y la que tiene el ratón encima. */
   private static final float TAB_OUT = 3;

   /** El nombre de la colonia que se administra en el libro de la nación; null en la nación propia. */
   public static String colony;

   /**
    * Lee lo que el servidor apunta en la primera casilla de las pantallas de la nación: qué pestañas hay
    * y si es una colonia. Las pantallas que no lo traen (guerras, correo, contratos) dejan lo último visto.
    */
   public static void readNationState() {
      String state = data(stack(0), "warmod_libro_nacion");
      int cut = state == null ? -1 : state.indexOf('|');
      if (cut < 0) {
         return;
      }

      for (int i = 0; i < NATION_STATE.length && i < cut; i++) {
         NATION_STATE[i] = state.charAt(i) - '0';
      }

      String name = state.substring(cut + 1);
      colony = name.isEmpty() ? null : name;
   }

   /** El libro de la nación: el mismo, con sus pestañas, que se abren por nombre y no por casilla. */
   public static void frameNation(Ui ui, String page) {
      frameNation(ui, page, false);
   }

   /** @param inside si se está en un apartado de dentro de esa pestaña (los roles): entonces la pestaña vuelve a su página */
   public static void frameNation(Ui ui, String page, boolean inside) {
      readNationState();
      cover(ui);
      for (int i = 0; i < NATION_TABS.length; i++) {
         String name = NATION_TABS[i].name;
         tab(ui, "nacion/pestanas/", NATION_TABS[i], i, NATION_STATE[i], name.equals(page), inside, () -> Ui.send("pantalla libro nacion_" + name), null);
      }
   }

   /** El mundo de detrás, más oscuro para que el libro destaque, la sombra y el libro abierto. */
   private static void cover(Ui ui) {
      ui.rect(-4000, -4000, 8000, 8000, 0x66100C0A);
      ui.shadow(-176, -118, 352, 240, 6, 150);
      ui.img("general/libro_fondo", -184, -127);
   }

   /**
    * Una pestaña en su hueco de la columna, con su etiqueta si tiene el ratón encima.
    *
    * @param state 0 no está, 1 se puede abrir, 2 apagada
    * @param inside si lo que se ve es un apartado de dentro de la pestaña elegida: se puede pulsar para volver a ella
    * @param tip    la nota de por qué está apagada, o null
    */
   private static void tab(Ui ui, String folder, Tab tab, int index, int state, boolean selected, boolean inside, Runnable open, List<String> tip) {
      if (state == 0) {
         return;
      }

      float y = TAB_TOP + index * TAB_STEP;
      String base = folder + tab.name + "_page";
      boolean over = ui.over(TAB_X, y, TAB_W + TAB_OUT, TAB_H);
      String tex = state == 2 ? base + "_off" : selected ? base + "_select" : over ? base + "_hover" : base;
      if (!Ui.exists(tex)) {
         tex = base;
      }

      // Todas acaban en el mismo canto; la elegida y la del ratón asoman un poco más, y la elegida además
      // crece hacia dentro del libro.
      float x = TAB_X + TAB_W - Ui.w(tex) + (state == 1 && (selected || over) ? TAB_OUT : 0);
      ui.img(tex, x, y);
      if (state == 1 && (!selected || inside)) {
         ui.hit(TAB_X, y, TAB_W + TAB_OUT, TAB_H, open, null);
      }

      if (!over) {
         return;
      }

      // En la nación, «miembros» son miembros; en la compañía, mercenarios.
      String own = "warmod.book.tab.nacion." + tab.name;
      String label = folder.startsWith("nacion/") && I18n.exists(own) ? I18n.get(own) : tr("tab." + tab.name);
      String tag = "pestanas/etiquetas/libro_etiqueta_" + tab.name;
      if (!Ui.exists(tag)) {
         // Las que no tienen etiqueta propia llevan la más corta en la que quepa su nombre.
         tag = "pestanas/etiquetas/libro_etiqueta_" + (ui.width(label, 1.0F) > 60 ? "personalizacion" : "contratos");
      }

      // Si la etiqueta no cabe en la ventana, se mete hacia dentro.
      float tx = Math.min(x + Ui.w(tex) + 2, ui.cx / ui.scale - Ui.w(tag) - 2);
      float ty = y + (TAB_H - Ui.h(tag)) / 2.0F;
      ui.shadow(tx + 5, ty + 2, Ui.w(tag) - 7, 15, 2, 70);
      ui.img(tag, tx, ty);
      ui.center(label, tx + 8, ty + 6, Ui.w(tag) - 12, state == 2 ? 0x8A8478 : tab.color, 1.0F);
      if (state == 2 && tip != null) {
         ui.setTip(tip);
      }
   }

   /** 0 no está, 1 se puede abrir, 2 apagada. Lo último que se vio en una página del libro. */
   private static final int[] TAB_STATE = {1, 1, 1, 1, 1, 1};
   private static final List<List<String>> TAB_TIPS = new ArrayList<>(java.util.Collections.nCopies(TABS.length, null));

   private Book() {
   }

   public static String tr(String key, Object... args) {
      return I18n.get("warmod.book." + key, args);
   }

   // --- casillas --------------------------------------------------------------------------------------

   public static AbstractContainerMenu menu() {
      Minecraft minecraft = Minecraft.getInstance();
      return minecraft.player == null ? null : minecraft.player.containerMenu;
   }

   public static ItemStack stack(int slot) {
      AbstractContainerMenu menu = menu();
      return menu != null && slot >= 0 && slot < menu.slots.size() ? menu.getSlot(slot).getItem() : ItemStack.EMPTY;
   }

   public static boolean is(int slot, Item item) {
      return stack(slot).is(item);
   }

   /** Vacía o con el cristal gris de relleno. */
   public static boolean blank(int slot) {
      ItemStack stack = stack(slot);
      return stack.isEmpty() || stack.is(Items.GRAY_STAINED_GLASS_PANE);
   }

   /** Un botón apagado: el tinte gris claro que pone {@code Icons.disabled}. */
   public static boolean off(int slot) {
      return is(slot, Items.LIGHT_GRAY_DYE);
   }

   public static String name(int slot) {
      ItemStack stack = stack(slot);
      return stack.isEmpty() ? "" : Ui.flat(stack.getHoverName());
   }

   public static List<String> lore(ItemStack stack) {
      List<String> out = new ArrayList<>();
      ItemLore lore = stack.get(DataComponents.LORE);
      if (lore != null) {
         for (Component line : lore.lines()) {
            out.add(Ui.flat(line));
         }
      }

      return out;
   }

   public static List<String> lore(int slot) {
      return lore(stack(slot));
   }

   /** El texto que el objeto trae para la pantalla, o su descripción en líneas. */
   public static String desc(int slot) {
      ItemStack stack = stack(slot);
      String own = data(stack, SCREEN_TEXT);
      return own != null ? own : String.join("\n", lore(stack));
   }

   public static String data(ItemStack stack, String key) {
      CustomData data = stack.get(DataComponents.CUSTOM_DATA);
      if (data == null) {
         return null;
      }

      CompoundTag tag = data.copyTag();
      return tag.contains(key, net.minecraft.nbt.Tag.TAG_STRING) ? tag.getString(key) : null;
   }

   public static boolean flag(ItemStack stack, String key) {
      CustomData data = stack.get(DataComponents.CUSTOM_DATA);
      return data != null && data.copyTag().getBoolean(key);
   }

   /** Nombre y descripción, para la nota del ratón. */
   public static List<String> tip(int slot) {
      ItemStack stack = stack(slot);
      if (stack.isEmpty()) {
         return null;
      }

      List<String> out = new ArrayList<>();
      out.add(Ui.flat(stack.getHoverName()));
      out.addAll(lore(stack));
      return out;
   }

   public static Runnable click(int slot) {
      return () -> Ui.send("pantalla clic " + slot);
   }

   // --- el libro y sus pestañas ---------------------------------------------------------------------

   /** En una página del libro, apunta qué pestañas hay para cuando se esté en los contratos o el almacén. */
   public static void rememberTabs() {
      for (int i = 0; i < TABS.length; i++) {
         int slot = TABS[i].slot;
         TAB_STATE[i] = blank(slot) ? 0 : off(slot) ? 2 : 1;
         TAB_TIPS.set(i, TAB_STATE[i] == 2 ? tip(slot) : null);
      }
   }

   /**
    * El libro abierto, con la sombra debajo y las pestañas asomando por la derecha.
    *
    * @param page   la pestaña de la página que se ve
    * @param inBook si el menú de detrás es una página del libro (las pestañas son casillas suyas) o un
    *               menú aparte (se vuelve al libro con {@code /pantalla libro})
    */
   public static void frame(Ui ui, String page, boolean inBook) {
      frame(ui, page, inBook, false);
   }

   /** @param inside si se está en un apartado de dentro de esa pestaña (los roles): entonces la pestaña vuelve a su página */
   public static void frame(Ui ui, String page, boolean inBook, boolean inside) {
      cover(ui);
      for (int i = 0; i < TABS.length; i++) {
         Tab tab = TABS[i];
         tab(ui, "pestanas/", tab, i, TAB_STATE[i], tab.name.equals(page), inside, inBook ? click(tab.slot) : () -> Ui.send("pantalla libro " + tab.name),
            TAB_TIPS.get(i));
      }
   }

   /** Oscurece el libro para poner un aviso encima; lo de debajo deja de responder al ratón. */
   public static void veil(Ui ui) {
      // El velo y el aviso que venga detrás van por encima de los objetos y las figuras de la página.
      ui.lift(300.0F);
      ui.img("general/libro_fondo", -184, -127, 0x78261810);
      ui.live = false;
   }

   public static void separator(Ui ui, float x, float y, float width) {
      ui.img("general/libro_separador", x + (width - 84) / 2.0F, y);
   }

   public static void heading(Ui ui, String text, float x, float y, float width, int color) {
      ui.center(text, x, y, width, color, 1.0F);
      separator(ui, x, y + 12, width);
   }

   /**
    * Un aviso de confirmación encima de la página.
    *
    * @return para que quien llama siga pintando: el aviso ya está entero
    */
   public static void dialog(Ui ui, String title, int titleColor, String body, String ok, String okTex, Runnable onOk, Runnable onCancel) {
      veil(ui);
      ui.live = true;
      ui.hits.clear();
      ui.shadow(-101, -85, 204, 150, 4, 110);
      ui.img("general/libro_marco_panel", -101, -85);
      ui.center(title, -89, -70, 180, titleColor, 1.0F);
      separator(ui, -41, -55, 84);
      ui.paragraph(body, -84, -42, 168, Ui.INK, 1.0F, true, 7);
      ui.button(okTex, -74, 32, ok, 1.0F, onOk, null);
      ui.button("general/libro_boton_marron_ancho", 7, 32, tr("cancel"), 1.0F, onCancel, null);
   }

   // --- figuras -------------------------------------------------------------------------------------

   private static NexusEntity nexus;
   private static ClientLevel nexusLevel;
   private static MemberMannequin member;
   private static ClientLevel memberLevel;
   private static java.util.UUID memberFor;
   private static final EquipmentSlot[] EQUIPMENT = {
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
   };

   /** El nexo de la casilla, de pie en esa caja (en unidades) y balanceándose. */
   public static void nexus(Ui ui, int slot, float x, float y, float w, float h) {
      String banner = data(stack(slot), BANNER);
      if (banner != null) {
         lastBanner = banner;
      }

      nexus(ui, banner, x, y, w, h);
   }

   /** El último estandarte y nombre de compañía que se vieron en el libro, para el almacén. */
   public static String lastBanner;
   public static String lastCompany = "";

   public static void nexus(Ui ui, String banner, float x, float y, float w, float h) {
      Minecraft minecraft = Minecraft.getInstance();
      if (banner == null || minecraft.level == null) {
         return;
      }

      if (nexus == null || nexusLevel != minecraft.level) {
         nexus = CompanyEntities.NEXUS.get().create(minecraft.level);
         nexusLevel = minecraft.level;
      }

      if (nexus == null) {
         return;
      }

      nexus.setCompany("", banner);
      // En el libro es un dibujo: sin el cartel de nombre que lleva en el mundo.
      nexus.setCustomNameVisible(false);
      float sway = 25.0F * (float)Math.sin(net.minecraft.Util.getMillis() / 6000.0F * Math.PI * 2.0);
      nexus.setYRot(sway);
      nexus.yRotO = sway;
      nexus.yBodyRot = sway;
      nexus.yBodyRotO = sway;
      int x0 = Math.round(ui.cx + x * ui.scale);
      int y0 = Math.round(ui.cy + y * ui.scale);
      int x1 = Math.round(ui.cx + (x + w) * ui.scale);
      int y1 = Math.round(ui.cy + (y + h) * ui.scale);
      // El nexo de 1.21.1 es el modelo del estandarte sin encoger: 2,75 bloques de alto y 1,25 de ancho.
      float scale = Math.min((y1 - y0) / 2.95F, (x1 - x0) / 1.4F);
      // Las figuras van en píxeles de interfaz, fuera de la escala del libro. Se pinta a mano y no con
      // la figura «que mira al ratón»: esa le cambia el giro, y el nexo se vería de espaldas.
      ui.g.pose().pushPose();
      ui.g.pose().setIdentity();
      InventoryScreen.renderEntityInInventory(ui.g, (x0 + x1) / 2.0F, (y0 + y1) / 2.0F, scale, new org.joml.Vector3f(0.0F, 2.75F / 2.0F, 0.0F),
         new org.joml.Quaternionf().rotateZ((float)Math.PI), null, nexus);
      ui.g.pose().popPose();
   }

   /** El miembro de la casilla (su cabeza, y en las seis siguientes lo que lleva puesto), mirando al ratón. */
   public static void member(Ui ui, int slot, float x, float y, float w, float h, int mouseX, int mouseY) {
      Minecraft minecraft = Minecraft.getInstance();
      AbstractContainerMenu menu = menu();
      if (minecraft.level == null || menu == null || slot + EQUIPMENT.length >= menu.slots.size()) {
         return;
      }

      ResolvableProfile profile = stack(slot).get(DataComponents.PROFILE);
      if (profile == null) {
         return;
      }

      java.util.UUID who = profile.id().orElse(minecraft.player.getUUID());
      if (member == null || memberLevel != minecraft.level || !who.equals(memberFor)) {
         com.mojang.authlib.GameProfile dummy = new com.mojang.authlib.GameProfile(
            java.util.UUID.nameUUIDFromBytes(("warmod-miembro:" + who).getBytes(java.nio.charset.StandardCharsets.UTF_8)), "");
         member = new MemberMannequin(minecraft.level, dummy);
         memberLevel = minecraft.level;
         memberFor = who;
      }

      member.setProfile(profile);
      for (int i = 0; i < EQUIPMENT.length; i++) {
         member.setItemSlot(EQUIPMENT[i], stack(slot + 1 + i).copy());
      }

      int x0 = Math.round(ui.cx + x * ui.scale);
      int y0 = Math.round(ui.cy + y * ui.scale);
      int x1 = Math.round(ui.cx + (x + w) * ui.scale);
      int y1 = Math.round(ui.cy + (y + h) * ui.scale);
      float scale = (y1 - y0) / 2.05F;
      member.tickCount = (int)(net.minecraft.Util.getMillis() / 50L);
      member.yBodyRot = 200.0F;
      member.yBodyRotO = member.yBodyRot;
      member.setYRot(member.yBodyRot);
      member.yRotO = member.getYRot();
      member.yHeadRot = member.getYRot();
      member.yHeadRotO = member.yHeadRot;
      ui.g.pose().pushPose();
      ui.g.pose().setIdentity();
      ui.g.enableScissor(x0, y0, x1, y1);
      try {
         InventoryScreen.renderEntityInInventoryFollowsMouse(ui.g, x0, y0, x1, y1, Math.max(1, Math.round(scale)), 0.0625F, mouseX, mouseY, member);
      } finally {
         ui.g.disableScissor();
         ui.g.pose().popPose();
      }
   }
}
