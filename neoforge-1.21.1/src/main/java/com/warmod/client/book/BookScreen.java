package com.warmod.client.book;

import static com.warmod.client.book.Book.blank;
import static com.warmod.client.book.Book.click;
import static com.warmod.client.book.Book.desc;
import static com.warmod.client.book.Book.is;
import static com.warmod.client.book.Book.name;
import static com.warmod.client.book.Book.off;
import static com.warmod.client.book.Book.stack;
import static com.warmod.client.book.Book.tip;
import static com.warmod.client.book.Book.tr;

import com.warmod.client.MenuPalette;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.Util;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/**
 * El libro de la compañía, pintado por warMod: va encima del menú de cofre del servidor, que sigue
 * abierto detrás, y cada botón manda {@code /pantalla clic <casilla>}, lo mismo que un clic en el cofre.
 * Qué página se ve lo dice la clave del menú ({@code warmod:compania/libro/...} o
 * {@code warmod:contratos/...}), que llega con cada cambio (ver {@code MenuMirrorClient}).
 */
public final class BookScreen extends Screen {
   private static final String TEXT_PREFIX = "pantalla_texto_";
   private static final String VARIABLE = "warmod_variable";
   private static final String DRAGGABLE = "warmod_arrastrable";
   private static final String[] DYES = {"white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow", "lime", "green", "cyan",
      "light_blue", "blue", "purple", "magenta", "pink"};
   private static final int[] DYE_RGB = {0xF9FFFE, 0x9D9D97, 0x474F52, 0x1D1D21, 0x835432, 0xB02E26, 0xF9801D, 0xFED83D, 0x80C71F, 0x5E7C16,
      0x169C9C, 0x3AB3DA, 0x3C44AA, 0x8932B8, 0xC74EBD, 0xF38BAA};
   private static final String[] PERMISSION_ICONS = {"see_members", "building", "open_containers", "nexus_storage", "manage_members",
      "invitations_permission", "manage_roles", "customization_permission", "mail_permission", "contract_permission", "banner_permission",
      "company_permission"};
   /** El dibujo de cada permiso, por su id. */
   private static final java.util.Map<String, String> PERMISSION_ART = java.util.Map.ofEntries(
      java.util.Map.entry("members_view", "see_members"),
      java.util.Map.entry("build", "building"),
      java.util.Map.entry("containers", "open_containers"),
      java.util.Map.entry("storage", "nexus_storage"),
      java.util.Map.entry("members_manage", "manage_members"),
      java.util.Map.entry("invites", "invitations_permission"),
      java.util.Map.entry("roles", "manage_roles"),
      java.util.Map.entry("customize", "customization_permission"),
      java.util.Map.entry("mail", "mail_permission"),
      java.util.Map.entry("contracts", "contract_permission"),
      java.util.Map.entry("nexus", "banner_permission"),
      java.util.Map.entry("company", "company_permission"),
      java.util.Map.entry("nation", "company_permission")
   );
   private static final int[] PERMISSION_SLOTS = {9, 10, 11, 12, 18, 19, 20, 21, 22, 23, 24, 25};

   /** Un contrato de la lista, guardado para seguir enseñándola mientras se mira uno. */
   private record ContractRow(ItemStack icon, String name, String status, String id) {
   }

   /** Una rueda de color: tono, saturación y brillo de la variable que mueve. */
   private static final class Wheel {
      float hue;
      float saturation = 1.0F;
      float brightness = 1.0F;
      String hex = "";
   }

   final Ui ui = new Ui();
   private String key;
   final Map<String, Field> fields = new HashMap<>();
   /** Las páginas del libro de la nación. */
   private final NationPages nation = new NationPages(this);
   private final Map<String, String> serverValues = new HashMap<>();
   private final Map<String, Wheel> wheels = new HashMap<>();
   String focused;
   /** El ratón en píxeles de interfaz, para la figura del miembro, que lo sigue con la mirada. */
   private int mouseX;
   private int mouseY;
   // La rueda y la lista de roles se arrastran: dónde están en este fotograma y qué se ha cogido.
   private float wheelX;
   private float wheelY;
   private String wheelVar;
   private int wheelDrag;
   private boolean listLive;
   private int pressedRow = -1;
   private boolean dragging;
   private float pressY;
   private float grabOffset;
   // Correo
   private int mailScroll;
   private String mailShown = "";
   private long searchSeenAt;
   private String searchSeen = "";
   private String searchSent = "";
   // Contratos
   private static final List<ContractRow> CONTRACTS = new ArrayList<>();
   private static String offerLabel = "";
   private static String trayLabel = "";
   private int contractPage;

   public BookScreen(String key) {
      super(Component.empty());
      this.key = key;
      this.field("buscar", 40);
      this.field("carta", 200);
      Field hex = this.field("color_elegido", 6);
      hex.hex = true;
      Field roleHex = this.field(TEXT_PREFIX + "rolcolor", 6);
      roleHex.hex = true;
      roleHex.commit = () -> this.commit(TEXT_PREFIX + "rolcolor");
      for (String word : new String[]{"nombre", "rolnombre", "roldesc"}) {
         String id = TEXT_PREFIX + word;
         this.field(id, word.equals("roldesc") ? 50 : word.equals("rolnombre") ? 24 : 32).commit = () -> this.commit(id);
      }

      this.fields.get("carta").commit = this::sendLetter;
      this.field("pregunta", 32);
      this.enter();
   }

   /** Al llegar a un cuadro de texto: lo que ya hubiera escrito, y el cursor puesto para escribir. */
   private void enter() {
      if (this.key.equals(Book.PROMPT_KEY)) {
         this.fields.get("pregunta").text = Ui.plain(Book.name(0)).trim();
         this.focused = "pregunta";
      }
   }

   private Field field(String id, int max) {
      Field field = new Field(max);
      this.fields.put(id, field);
      return field;
   }

   /** Llega el menú otra vez: puede haber cambiado de página. */
   public void update(String key) {
      if (!key.equals(this.key)) {
         this.blur();
         this.key = key;
         this.pressedRow = -1;
         this.dragging = false;
         this.enter();
      }
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   // --- lo que da el servidor a los cuadros de texto ------------------------------------------------

   @Override
   public void tick() {
      AbstractContainerMenu menu = Book.menu();
      if (menu == null) {
         return;
      }

      MenuPalette.update(menu);
      for (int i = 0; i < menu.slots.size() && i < 54; i++) {
         ItemStack stack = menu.getSlot(i).getItem();
         String variable = Book.data(stack, VARIABLE);
         if (variable == null) {
            continue;
         }

         String value = stack.getHoverName().getString();
         if (!value.equals(this.serverValues.put(variable, value)) && !variable.equals(this.focused)) {
            Field field = this.fields.get(variable);
            if (field != null) {
               field.text = value;
               field.known = value;
            }
         }
      }

      // El buscador del correo busca solo, cuando se deja de escribir un momento.
      String search = this.fields.get("buscar").text.trim();
      long now = Util.getMillis();
      if (!search.equals(this.searchSeen)) {
         this.searchSeen = search;
         this.searchSeenAt = now;
      } else if (!search.equals(this.searchSent) && now - this.searchSeenAt >= 250L) {
         this.searchSent = search;
         Ui.send(search.isEmpty() ? "pantalla buscar" : "pantalla buscar " + search);
      }
   }

   /** Manda un cuadro {@code pantalla_texto_<palabra>} si ha cambiado desde lo que tiene el servidor. */
   private void commit(String id) {
      Field field = this.fields.get(id);
      String value = field.text.trim();
      if (value.equals(field.known)) {
         return;
      }

      field.known = value;
      this.serverValues.put(id, value);
      String word = id.substring(TEXT_PREFIX.length());
      Ui.send(value.isEmpty() ? "pantalla texto " + word : "pantalla texto " + word + " " + value);
   }

   private void sendLetter() {
      Field letter = this.fields.get("carta");
      String text = letter.text.trim();
      if (!text.isEmpty()) {
         Ui.send("pantalla texto " + text);
         letter.text = "";
      }
   }

   private void blur() {
      if (this.focused != null) {
         Field field = this.fields.get(this.focused);
         String was = this.focused;
         this.focused = null;
         if (field.commit != null && !was.equals("carta")) {
            field.commit.run();
         }
      }
   }

   /** Un cuadro de texto: lo pinta y deja que un clic le dé el foco. */
   void input(String id, float x, float y, float w, float h, String hint, int color, int hintColor, boolean centered) {
      Field field = this.fields.get(id);
      field.draw(this.ui, x, y + (h - 8) / 2.0F, w, hint, color, hintColor, id.equals(this.focused), centered);
      this.ui.hit(x - 2, y, w + 4, h, () -> this.focused = id, null);
   }

   // --- pintar ----------------------------------------------------------------------------------------

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
      Ui ui = this.ui;
      // En 1.21.1 el fondo (el mundo desenfocado) lo pinta cada pantalla.
      this.renderBackground(graphics, mouseX, mouseY, partial);
      ui.begin(graphics, this.width, this.height, mouseX, mouseY);
      this.wheelVar = null;
      this.listLive = false;
      this.mouseX = mouseX;
      this.mouseY = mouseY;
      // El libro de la nación: sus pantallas, y las que comparte con la compañía cuando se viene de él.
      if (NationPages.handles(this.key)) {
         Book.nation = true;
      } else if (this.key.startsWith(Book.PAGE_PREFIX)) {
         Book.nation = false;
      }

      if (Book.nation) {
         this.nation.render(this.key);
         if (!this.key.equals(Book.PROMPT_KEY)) {
            Book.lastKey = this.key;
         }

         ui.drawTip(this.width / 2.0F / ui.scale - 2, this.height / 2.0F / ui.scale - 2);
         ui.end();
         return;
      }

      // El libro de la nación: sus pantallas, y las que comparte con la compañía cuando se viene de él.
      if (NationPages.handles(this.key)) {
         Book.nation = true;
      } else if (this.key.startsWith(Book.PAGE_PREFIX)) {
         Book.nation = false;
      }

      if (Book.nation) {
         this.nation.render(this.key);
         if (!this.key.equals(Book.PROMPT_KEY)) {
            Book.lastKey = this.key;
         }

         ui.drawTip(this.width / 2.0F / ui.scale - 2, this.height / 2.0F / ui.scale - 2);
         ui.end();
         return;
      }

      // El libro de la nación: sus pantallas, y las que comparte con la compañía cuando se viene de él.
      if (NationPages.handles(this.key)) {
         Book.nation = true;
      } else if (this.key.startsWith(Book.PAGE_PREFIX)) {
         Book.nation = false;
      }

      if (Book.nation) {
         this.nation.render(this.key);
         if (!this.key.equals(Book.PROMPT_KEY)) {
            Book.lastKey = this.key;
         }

         ui.drawTip(this.width / 2.0F / ui.scale - 2, this.height / 2.0F / ui.scale - 2);
         ui.end();
         return;
      }

      boolean contracts = this.key.startsWith(Book.CONTRACTS_PREFIX);
      String page = contracts ? "contratos" : this.key.substring(Math.min(this.key.length(), Book.PAGE_PREFIX.length()));
      if (!contracts) {
         Book.rememberTabs();
      }

      Book.frame(ui, page.equals("roles") ? "miembros" : page, !contracts, page.equals("roles"));
      switch (page) {
         case "campamento" -> this.camp();
         case "correo" -> this.mail();
         case "miembros" -> this.members();
         case "roles" -> this.roles();
         case "personalizacion" -> this.style();
         case "contratos" -> this.contracts();
         default -> {
         }
      }

      ui.drawTip(this.width / 2.0F / ui.scale - 2, this.height / 2.0F / ui.scale - 2);
      ui.end();
   }

   // --- Campamento ----------------------------------------------------------------------------------

   private void camp() {
      Ui ui = this.ui;
      ui.img("campamento/libro_marco_nexo", -128, -104);
      ui.img("campamento/libro_marco_campamento", 13, -104);
      String title = name(4);
      // Solo si es de verdad el título: al cambiar de página, por un momento la casilla ya es de la siguiente.
      if (stack(4).getItem() instanceof net.minecraft.world.item.BannerItem) {
         Book.lastCompany = title;
      }

      int color = Ui.firstColor(title);
      Book.heading(ui, Ui.plain(title), 28, -91, 108, color < 0 ? 0x6F2592 : color);
      if (is(21, Items.RED_DYE)) {
         ui.text(name(21), 28, -64, Ui.INK, 1.25F, 1, 108, false, true);
         ui.img("campamento/libro_vida_fondo", 40, -49);
         ui.imgPart("campamento/libro_vida_barra", 40, -49, percent(desc(21)));
      }

      if (is(22, Items.COMPASS)) {
         ui.center(tr("camp.coords"), 28, -31, 108, Ui.INK_FAINT, 0.75F);
         ui.center(name(22), 28, -21, 108, Ui.INK, 1.0F);
      }

      if (is(23, Items.CLOCK)) {
         ui.center(tr("camp.status"), 28, 0, 108, Ui.INK_FAINT, 0.75F);
         ui.paragraph(name(23), 24, 10, 116, Ui.INK, 1.0F, true, 2);
      }

      boolean asking = is(31, Items.BARRIER) || is(33, Items.BARRIER);
      if (!asking) {
         if (is(29, Items.WHITE_BANNER) || off(29)) {
            ui.button("campamento/libro_boton_morado", 28, 43, tr("camp.place"), 1.0F, off(29) ? null : click(29), tip(29));
         } else if (is(31, Items.BARREL) || off(31)) {
            ui.button("campamento/libro_boton_morado", 28, 43, tr("camp.move"), 1.0F, off(31) ? null : click(31), tip(31));
         }

         if (is(33, Items.BELL) || off(33)) {
            ui.button("campamento/libro_boton_morado", 88, 43, tr("camp.nation"), 1.0F, off(33) ? null : click(33), tip(33));
         }
      }

      Book.nexus(ui, 13, -119, -95, 78, 168);
      if (is(31, Items.BARRIER)) {
         Book.dialog(ui, tr("camp.move.ask"), 0x4A1A5E, desc(31), tr("camp.move"), "campamento/libro_boton_morado_ancho", click(31), click(0));
      } else if (is(33, Items.BARRIER)) {
         Book.dialog(ui, tr("camp.nation.ask"), 0x4A1A5E, desc(33), tr("camp.nation.ok"), "campamento/libro_boton_morado_ancho", click(33), click(0));
      }
   }

   /** La vida del nexo, de 0 a 1, de un texto que es un porcentaje. */
   private static float percent(String text) {
      try {
         float value = Float.parseFloat(Ui.plain(text).trim().replace("%", "").replace(',', '.'));
         return Math.max(0.0F, Math.min(1.0F, value > 1.0F ? value / 100.0F : value));
      } catch (NumberFormatException e) {
         return 1.0F;
      }
   }

   // --- Correo --------------------------------------------------------------------------------------

   private static final int[] LETTERS = {10, 11, 12, 19, 20, 21, 28, 29, 30};
   private static final int[] RECIPIENTS = {13, 14, 15, 16, 22, 23, 24, 25};

   void mail() {
      Ui ui = this.ui;
      for (int n = 0; n < LETTERS.length; n++) {
         int slot = LETTERS[n];
         if (blank(slot)) {
            continue;
         }

         float x = -149 + (n % 3) * 49.5F;
         float y = -103 + (n / 3) * 46;
         boolean unread = is(slot, Items.WRITABLE_BOOK);
         boolean open = is(slot, Items.WRITTEN_BOOK);
         boolean over = ui.hit(x, y, 39, 33, click(slot), tip(slot));
         ui.img("correo/" + (open ? "mail_icon_selected" : over ? "mail_icon_hover" : unread ? "mail_icon_unread" : "mail_icon"), x, y);
         ui.text(Ui.plain(name(slot)), x - 5, y + 35, unread || open ? 0x5A2E0E : Ui.INK_SOFT, 0.7F, 1, 49, false, true);
      }

      this.arrow(45, -131, 41, true);
      this.arrow(43, -41, 41, false);
      for (int n = 0; n < 7; n++) {
         int slot = 46 + n;
         float x = -110 + n * 9;
         if (is(slot, Items.BOOK)) {
            ui.img("correo/libro_punto_actual", x, 50);
         } else if (is(slot, Items.PAPER)) {
            boolean over = ui.hit(x - 1.5F, 46, 9, 11, click(slot), null);
            ui.img(over ? "correo/libro_punto_hover" : "correo/libro_punto", x, 50);
         }
      }

      boolean composing = is(37, Items.BARRIER);
      if (!blank(37)) {
         ui.button("correo/libro_boton", -103, 77, composing ? tr("cancel") : tr("mail.write"), 1.0F, off(37) ? null : click(37), tip(37));
      }

      if (is(18, Items.COMPASS)) {
         this.mailDirectory();
         return;
      }

      ui.nine("correo/conversation_frame", -2, -118, 168, 190, 14);
      if (!blank(24)) {
         ui.text(Ui.plain(name(24)), 20, -100, 0x5A2E0E, 1.0F, 1, 124, false, true);
         Book.separator(ui, 20, -88, 124);
         String body = desc(24);
         // Una carta nueva a una compañía o a una nación: su estandarte, y debajo lo que hay que hacer.
         String flag = Book.data(stack(24), "warmod_nexo_estandarte");
         float top = flag == null ? -76 : 4;
         if (flag != null) {
            Book.nexus(ui, flag, 55, -80, 54, 80);
         }

         if (!body.equals(this.mailShown)) {
            this.mailShown = body;
            this.mailScroll = 0;
         }

         List<String> lines = ui.wrap(body, 114, 0.9F);
         int room = flag == null ? 14 : 5;
         this.mailScroll = Math.max(0, Math.min(this.mailScroll, lines.size() - room));
         for (int i = 0; i < room && i + this.mailScroll < lines.size(); i++) {
            ui.text(lines.get(i + this.mailScroll), 26, top + i * 9, 0x4A3424, 0.9F, 0, 0, false, true);
         }

         if (lines.size() > room) {
            // Una barrita a la derecha dice por dónde se va.
            float track = room * 9;
            float size = Math.max(10, track * room / lines.size());
            ui.rect(143, top, 1.5F, track, 0x30000000);
            ui.rect(143, top + (track - size) * this.mailScroll / (lines.size() - room), 1.5F, size, 0xA05A3A1E);
         }
      }

      if (is(32, Items.FEATHER)) {
         ui.img("correo/libro_escribir", 10, 77);
         this.input("carta", 16, 77, 114, 18, tr("mail.reply"), 0xFFF8E8, 0xEEE2C6, false);
         if (!this.fields.get("carta").text.isBlank()) {
            boolean over = ui.hit(136, 79, 16.5F, 15, this::sendLetter, List.of(tr("mail.send")));
            ui.img(over ? "correo/libro_enviar_hover" : "correo/libro_enviar", 136, 79);
         }
      }
   }

   private void mailDirectory() {
      Ui ui = this.ui;
      ui.img("correo/mailbox_frame", 8, -112);
      int[] kinds = {4, 5, 6};
      for (int n = 0; n < kinds.length; n++) {
         int slot = kinds[n];
         if (blank(slot)) {
            continue;
         }

         boolean chosen = is(slot, Items.MAP);
         float x = 22 + n * 40;
         boolean over = !chosen && ui.hit(x, -98, 39, 18, click(slot), null);
         ui.nine(chosen ? "correo/libro_boton" : over ? "correo/libro_pestana_hover" : "correo/libro_pestana", x, -98, 39, 18, 4);
         ui.text(Ui.plain(name(slot)), x, -98 + 6, chosen ? 0xFFFFFF : Ui.INK, 0.7F, 1, 39, chosen, false);
      }

      for (int n = 0; n < RECIPIENTS.length; n++) {
         int slot = RECIPIENTS[n];
         if (blank(slot)) {
            continue;
         }

         float y = -77 + n * 14;
         boolean real = !is(slot, Items.BARRIER);
         if (real && ui.hit(19, y, 123, 14, click(slot), null)) {
            ui.img("general/libro_fila_hover", 19, y, 123, 14);
         }

         if (real) {
            ui.item(stack(slot), 21, y + 1, 12);
         }

         ui.text(name(slot), real ? 36 : 22, y + 3, real ? Ui.INK : Ui.INK_FAINT, 1.0F, 0, real ? 104 : 118, false, true);
      }

      this.arrow(40, 40, 36, true);
      this.arrow(42, 110, 36, false);
      ui.img("correo/libro_buscador", 9, 72);
      this.input("buscar", 29, 72, 118, 21, tr("mail.search"), Ui.INK, 0xA08A66, false);
   }

   /** Una flecha de pasar página, si el menú la trae en esa casilla. */
   private void arrow(int slot, float x, float y, boolean left) {
      if (!is(slot, Items.ARROW)) {
         return;
      }

      String tex = left ? "general/libro_flecha_izq" : "general/libro_flecha_der";
      boolean over = this.ui.hit(x - 3, y - 2, 18, 24, click(slot), null);
      this.ui.img(over ? tex + "_hover" : tex, x, y);
   }

   // --- Miembros ------------------------------------------------------------------------------------

   void members() {
      Ui ui = this.ui;
      boolean asking = is(33, Items.BARRIER);
      ui.img("correo/mailbox_frame", -152, -104);
      if (!is(1, Items.PLAYER_HEAD)) {
         ui.center(tr("members.pick.1"), -136, -24, 113, 0x5A2E0E, 1.0F);
         ui.center(tr("members.pick.2"), -136, -12, 113, 0x7A5A3A, 0.8F);
      } else {
         ui.text(Ui.plain(name(10)), -136, -87, Ui.INK, 1.25F, 1, 113, false, true);
         ui.center(name(11), -136, -72, 113, Ui.INK_SOFT, 0.85F);
         ui.center(name(12), -136, 46, 113, Ui.INK, 0.85F);
      }

      if (!asking) {
         if (is(31, Items.ARROW)) {
            ui.button("miembros/libro_boton_azul", -146, 73, tr("back"), 0.85F, click(31), tip(31));
         } else if (!blank(31)) {
            ui.button("miembros/libro_boton_azul", -146, 73, tr("members.role"), 0.85F, off(31) ? null : click(31), tip(31));
         }

         if (!blank(33)) {
            ui.button("miembros/libro_boton_azul", -74, 73, tr("members.kick"), 0.85F, off(33) ? null : click(33), tip(33));
         }
      }

      ui.img("roles/libro_marco_lista", 8, -112);
      int chosen = is(0, Items.GLOWSTONE_DUST) ? stack(0).getCount() : 0;
      for (int n = 0; n < RECIPIENTS.length; n++) {
         int slot = RECIPIENTS[n];
         if (blank(slot)) {
            continue;
         }

         float y = -101 + n * 18;
         if (n + 1 == chosen) {
            ui.img("general/libro_fila_elegida", 16, y, 132, 18);
            ui.img("miembros/libro_marcador_azul", 10, y + 4.5F);
         }

         if (ui.hit(16, y, 132, 18, click(slot), null) && n + 1 != chosen) {
            ui.img("general/libro_fila_hover", 16, y, 132, 18);
         }

         ui.item(stack(slot), 19, y + 2, 14);
         ui.text(name(slot), 38, y + 2, Ui.INK, 1.0F, 0, 106, false, true);
         ui.text(desc(slot).split("\n")[0], 38, y + 11, Ui.INK_SOFT, 0.7F, 0, 106, false, true);
      }

      if (!asking) {
         this.arrow(40, 22, 72, true);
         this.arrow(42, 133, 72, false);
         if (!blank(29)) {
            ui.button("miembros/libro_boton_azul_ancho", 47, 67, tr("members.roles"), 0.8F, off(29) ? null : click(29), tip(29));
         }
      }

      if (is(1, Items.PLAYER_HEAD)) {
         Book.member(ui, 1, -136, -58, 113, 98, this.mouseX, this.mouseY);
      }

      if (asking) {
         Book.dialog(ui, tr(Book.nation ? "members.kick.ask.nation" : "members.kick.ask"), 0x23405C, desc(33), tr("members.kick"), "miembros/libro_boton_azul_panel", click(33), click(36));
      }
   }

   // --- Roles ---------------------------------------------------------------------------------------

   private static final int[] ROLE_ROWS = {36, 37, 38, 39, 40, 41, 42, 43};

   private int roleCount() {
      int count = 0;
      while (count < ROLE_ROWS.length && !blank(ROLE_ROWS[count])) {
         count++;
      }

      return count;
   }

   void roles() {
      Ui ui = this.ui;
      boolean asking = is(32, Items.BARRIER);
      ui.img("roles/libro_marco_lista", 8, -112);
      int chosen = is(0, Items.GLOWSTONE_DUST) ? stack(0).getCount() : 0;
      int count = this.roleCount();
      this.listLive = !asking && ui.live;
      int hovered = this.listLive && !this.dragging && ui.over(16, -101, 132, 144) ? (int)((ui.my + 101) / 18) : -1;
      for (int n = 0; n < count; n++) {
         int slot = ROLE_ROWS[n];
         float y = -101 + n * 18;
         if (n + 1 == chosen) {
            ui.img("general/libro_fila_elegida", 16, y, 132, 18);
            ui.img("miembros/libro_marcador_azul", 10, y + 4.5F);
         } else if (n == hovered) {
            ui.img("general/libro_fila_hover", 16, y, 132, 18);
         }

         this.roleRow(slot, y, 1.0F);
         if (n < count - 1) {
            ui.rect(18, y + 17.5F, 128, 0.5F, 0x508C5A50);
         }
      }

      if (!asking) {
         this.arrow(45, 22, 72, true);
         this.arrow(47, 133, 72, false);
         if (!blank(46)) {
            ui.button("miembros/libro_boton_azul_ancho", 47, 67, tr("roles.create"), 1.0F, off(46) ? null : click(46), tip(46));
         }
      }

      if (blank(4)) {
         ui.center(tr("roles.empty.1"), -152, -43, 144, 0x5A2E0E, 1.0F);
         ui.center(tr("roles.empty.2"), -152, -31, 144, 0x7A5A3A, 0.8F);
         Book.separator(ui, -152, -16, 144);
         ui.center(tr("roles.empty.3"), -152, -5, 144, 0x8C6A4A, 0.75F);
         ui.center(tr("roles.empty.4"), -152, 4, 144, 0x8C6A4A, 0.75F);
      } else {
         this.roleEditor(asking);
      }

      if (this.dragging && this.pressedRow >= 0 && this.pressedRow < count) {
         this.roleDrag(count);
      }

      if (asking) {
         Book.dialog(ui, tr("roles.delete.ask"), 0x8E2B2B, desc(32), tr("roles.delete"), "roles/libro_boton_rojo_panel", click(32), click(48));
      }
   }

   private void roleRow(int slot, float y, float alpha) {
      Ui ui = this.ui;
      String label = name(slot);
      int color = Ui.firstColor(label);
      ui.item(stack(slot), 18, y + 1, 16);
      ui.text(Ui.plain(label), 38, y + 5, color < 0 ? Ui.INK : color, 1.0F, 0, 92, false, true);
      boolean draggable = Book.flag(stack(slot), DRAGGABLE);
      ui.img(draggable ? "roles/libro_agarre" : "roles/libro_candado", draggable ? 138 : 136, y + 5);
   }

   /** La fila que se arrastra, la raya del hueco donde caerá y su hueco de antes, más claro. */
   private void roleDrag(int count) {
      Ui ui = this.ui;
      ui.lift(200.0F);
      int gap = this.roleGap(count);
      ui.rect(16, -101 + this.pressedRow * 18, 132, 18, 0x90FBF6E8);
      float lineY = -101 + gap * 18;
      ui.rect(19, lineY - 1, 126, 2, 0xFF8C5A50);
      ui.rect(16, lineY - 3, 2, 6, 0xFF8C5A50);
      ui.rect(146, lineY - 3, 2, 6, 0xFF8C5A50);
      float top = Math.max(-110, Math.min(43 - 9, ui.my - this.grabOffset));
      ui.shadow(16, top, 132, 18, 2, 70);
      ui.img("roles/libro_fila_arrastre", 16, top, 132, 18);
      this.roleRow(ROLE_ROWS[this.pressedRow], top, 1.0F);
   }

   /** El hueco donde caería la fila: el más cercano al ratón entre los que se dejan mover. */
   private int roleGap(int count) {
      int first = -1;
      int last = -1;
      for (int i = 0; i < count; i++) {
         if (Book.flag(stack(ROLE_ROWS[i]), DRAGGABLE)) {
            if (first < 0) {
               first = i;
            }

            last = i;
         }
      }

      if (first < 0) {
         return this.pressedRow;
      }

      return Math.max(first, Math.min(last + 1, Math.round((this.ui.my + 101) / 18.0F)));
   }

   private void roleEditor(boolean asking) {
      Ui ui = this.ui;
      boolean locked = is(6, Items.IRON_BARS);
      boolean editable = !locked && !asking;
      ui.img("roles/libro_barra_rol", -152, -112);
      if (locked) {
         ui.text(Ui.plain(name(1)), -146, -104, Ui.INK, 1.0F, 0, 105, false, true);
      } else {
         this.input(TEXT_PREFIX + "rolnombre", -146, -112, 105, 23, tr("roles.name"), Ui.INK, 0xA08A66, false);
      }

      int swatch = Ui.firstColor(name(2));
      if (swatch >= 0) {
         ui.rect(-27, -108, 15, 15, 0xFF000000 | swatch);
      }

      boolean overSwatch = editable && ui.hit(-31, -112, 23, 23, click(2), tip(2));
      ui.img(overSwatch ? "roles/libro_marco_muestra_hover" : "roles/libro_marco_muestra", -31, -112);
      if (locked) {
         ui.img("roles/libro_candado", -149, -85);
         ui.text(name(6), -136, -86, 0x8E2B2B, 0.75F, 0, 128, false, true);
      } else {
         ui.center(name(3), -152, -88, 144, 0x8A6A4A, 0.75F);
      }

      if (is(5, Items.BRUSH)) {
         if (!asking) {
            String var = TEXT_PREFIX + "rolcolor";
            this.colorBox(-134, -71, var, hex -> {
               this.fields.get(var).text = hex;
               this.commit(var);
            });
            ui.img("personalizacion/libro_barra_hex", -145, 41);
            this.input(var, -139, 41, 57, 18, "Hex", Ui.INK, 0xA08A66, true);
            ui.button("personalizacion/libro_marron", -70, 40, tr("done"), 1.0F, click(2), null);
         }
      } else {
         this.permissionTitle(tr("roles.player"), -73, 54);
         this.permissionTitle(tr("roles.admin"), -31, 39);
         for (int n = 0; n < PERMISSION_SLOTS.length; n++) {
            int slot = PERMISSION_SLOTS[n];
            if (blank(slot)) {
               continue;
            }

            float x = -148 + (n % 4) * 36;
            float y = n < 4 ? -59 : n < 8 ? -20 : 9;
            boolean on = stack(slot).getCount() >= 2;
            boolean over = editable ? ui.hit(x, y, 28, 24, click(slot), tip(slot)) : ui.over(x, y, 28, 24);
            if (over && !editable) {
               ui.setTip(tip(slot));
            }

            if (on) {
               // Elegido: un resplandor dorado alrededor y el marco dorado, que envuelve al de siempre.
               ui.rect(x - 4, y - 4, 36, 32, 0x38FFC83C);
               ui.rect(x - 3, y - 3, 34, 30, 0x50FFC83C);
               ui.img("roles/libro_marco_permiso_elegido", x - 2, y - 2, 32, 28);
            } else {
               ui.img(over && editable ? "roles/libro_marco_permiso_hover" : "roles/libro_marco_permiso", x, y, 28, 24);
            }

            // Los iconos grandes van a un téxel por unidad; los pequeños, como el resto del arte.
            // El servidor dice qué permiso es; los que no tienen dibujo propio van con su objeto.
            String id = Book.data(stack(slot), "warmod_permiso");
            String icon = "roles/iconos/" + (id == null ? PERMISSION_ICONS[n] : PERMISSION_ART.getOrDefault(id, "")) + "_icon";
            if (!Ui.exists(icon)) {
               ui.item(stack(slot), x + 6, y + 4, 16);
               if (!on) {
                  ui.rect(x + 1.5F, y + 1.5F, 25, 21, 0x70E8D8B8);
               }

               if (on) {
                  float bx = x + 22;
                  float by = y - 4;
                  ui.rect(bx, by, 9, 9, 0xFF1F4A18);
                  ui.rect(bx + 1, by + 1, 7, 7, 0xFF4CAF36);
                  ui.rect(bx + 2, by + 4, 1, 2, 0xFFFFFFFF);
                  ui.rect(bx + 3, by + 5, 1, 2, 0xFFFFFFFF);
                  ui.rect(bx + 4, by + 4, 1, 2, 0xFFFFFFFF);
                  ui.rect(bx + 5, by + 3, 1, 2, 0xFFFFFFFF);
                  ui.rect(bx + 6, by + 2, 1, 2, 0xFFFFFFFF);
               }

               continue;
            }

            float texel = Ui.w(icon) / Ui.T > 20.0F ? 1.0F : Ui.T;
            float w = Ui.w(icon) / Ui.T * texel;
            float h = Ui.h(icon) / Ui.T * texel;
            ui.g.pose().pushPose();
            ui.g.pose().translate(x + (28 - w) / 2.0F, y + (24 - h) / 2.0F, 0.0F);
            ui.g.pose().scale(texel / Ui.T, texel / Ui.T, 1.0F);
            ui.img(icon, 0, 0, on ? -1 : 0x59FFFFFF);
            ui.g.pose().popPose();
            if (on) {
               // Y una marca verde en la esquina, para que se vea de un vistazo.
               float bx = x + 22;
               float by = y - 4;
               ui.rect(bx, by, 9, 9, 0xFF1F4A18);
               ui.rect(bx + 1, by + 1, 7, 7, 0xFF4CAF36);
               ui.rect(bx + 2, by + 4, 1, 2, 0xFFFFFFFF);
               ui.rect(bx + 3, by + 5, 1, 2, 0xFFFFFFFF);
               ui.rect(bx + 4, by + 4, 1, 2, 0xFFFFFFFF);
               ui.rect(bx + 5, by + 3, 1, 2, 0xFFFFFFFF);
               ui.rect(bx + 6, by + 2, 1, 2, 0xFFFFFFFF);
            } else if (!(over && editable)) {
               ui.rect(x + 1.5F, y + 1.5F, 25, 21, 0x30201008);
            }
         }

         if (!asking) {
            // Una nación tiene más permisos de los que caben: se pasan de hoja.
            this.arrow(33, -153, -79, true);
            this.arrow(34, -13, -79, false);
         }

         ui.img("roles/libro_barra_desc", -152, 38);
         if (locked) {
            ui.text(Ui.plain(name(27)), -146, 45, Ui.INK, 1.0F, 0, 132, false, true);
         } else {
            this.input(TEXT_PREFIX + "roldesc", -146, 38, 132, 21, tr("roles.desc"), Ui.INK, 0xA08A66, false);
         }
      }

      if (asking) {
         return;
      }

      if (!blank(30)) {
         ui.button("roles/libro_boton_verde", -74, 65, tr("save"), 1.0F, is(30, Items.LIME_DYE) ? click(30) : null, tip(30));
      }

      if (!blank(32)) {
         ui.button("roles/libro_boton_rojo", -149, 65, is(4, Items.BOOK) ? tr("roles.discard") : tr("roles.delete"), 1.0F,
            is(32, Items.RED_DYE) ? click(32) : null, tip(32));
      }
   }

   private void permissionTitle(String title, float y, float line) {
      this.ui.center(title, -152, y, 144, 0x7A4E3A, 0.75F);
      this.ui.rect(-152, y + 3, line, 1, 0xFF8C5A50);
      this.ui.rect(-8 - line, y + 3, line, 1, 0xFF8C5A50);
   }

   // --- La caja de color: 16 muestras y la rueda ----------------------------------------------------

   private void colorBox(float x, float y, String variable, java.util.function.Consumer<String> onSwatch) {
      Ui ui = this.ui;
      ui.img("personalizacion/libro_marco_color", x, y);
      for (int n = 0; n < DYES.length; n++) {
         float sx = x + 13 + (n % 8) * 10.5F;
         float sy = y + 12 + (n / 8) * 11;
         String hex = String.format("%06X", DYE_RGB[n]);
         ui.hit(sx - 1.5F, sy - 1.5F, 10.5F, 10.5F, () -> onSwatch.accept(hex), null);
         ui.img("personalizacion/muestras/libro_muestra_" + DYES[n], sx, sy);
      }

      Wheel wheel = this.wheels.computeIfAbsent(variable, v -> new Wheel());
      this.follow(wheel, this.fields.get(variable).text);
      int px = Math.round(x + 13);
      int py = Math.round(y + 35);
      this.wheelX = px;
      this.wheelY = py;
      this.wheelVar = ui.live ? variable : null;
      GuiGraphics g = ui.g;
      // Cuadrado: de blanco al tono puro hacia la derecha, y hacia abajo al negro.
      g.fill(px - 1, py - 1, px + 68, py + 50, 0xFF3A2A1A);
      for (int i = 0; i < 67; i++) {
         g.fillGradient(px + i, py, px + i + 1, py + 49, 0xFF000000 | hsv(wheel.hue, i / 66.0F, 1.0F), 0xFF000000);
      }

      // Barra de tono.
      g.fill(px + 70, py - 1, px + 82, py + 50, 0xFF3A2A1A);
      for (int j = 0; j < 49; j++) {
         g.fill(px + 71, py + j, px + 81, py + j + 1, 0xFF000000 | hsv(j / 48.0F, 1.0F, 1.0F));
      }

      int mx = px + Math.round(wheel.saturation * 66);
      int my = py + Math.round((1.0F - wheel.brightness) * 48);
      g.fill(mx - 2, my - 2, mx + 3, my + 3, 0xFF000000);
      g.fill(mx - 1, my - 1, mx + 2, my + 2, 0xFFFFFFFF);
      int hy = py + Math.round(wheel.hue * 48);
      g.fill(px + 69, hy - 1, px + 83, hy + 2, 0xFF000000);
      g.fill(px + 70, hy, px + 82, hy + 1, 0xFFFFFFFF);
      // Franja con el color elegido.
      g.fill(px - 1, py + 52, px + 82, py + 61, 0xFF3A2A1A);
      g.fill(px, py + 53, px + 81, py + 60, 0xFF000000 | hsv(wheel.hue, wheel.saturation, wheel.brightness));
   }

   /** Si el cuadro del color ha cambiado por otro lado y es un color, la rueda se pone en él. */
   private void follow(Wheel wheel, String value) {
      String hex = value.trim().replace("#", "").toUpperCase(java.util.Locale.ROOT);
      if (hex.equals(wheel.hex) || !hex.matches("[0-9A-F]{6}")) {
         return;
      }

      wheel.hex = hex;
      int rgb = Integer.parseInt(hex, 16);
      float[] hsb = java.awt.Color.RGBtoHSB(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, null);
      if (hsb[1] > 0.0F) {
         wheel.hue = hsb[0];
      }

      wheel.saturation = hsb[1];
      wheel.brightness = hsb[2];
   }

   private static int hsv(float h, float s, float v) {
      return java.awt.Color.HSBtoRGB(h, s, v) & 0xFFFFFF;
   }

   private void pick(float mx, float my) {
      Wheel wheel = this.wheels.get(this.wheelVar);
      float vy = Math.max(0.0F, Math.min(1.0F, (my - this.wheelY) / 48.0F));
      if (this.wheelDrag == 2) {
         wheel.hue = vy;
      } else {
         wheel.saturation = Math.max(0.0F, Math.min(1.0F, (mx - this.wheelX) / 66.0F));
         wheel.brightness = 1.0F - vy;
      }

      wheel.hex = String.format("%06X", hsv(wheel.hue, wheel.saturation, wheel.brightness));
      this.fields.get(this.wheelVar).text = wheel.hex;
   }

   // --- Personalización -----------------------------------------------------------------------------

   private static final int[] DYE_SLOTS = {0, 1, 2, 3, 4, 5, 6, 7, 36, 37, 38, 39, 40, 41, 42, 43};
   private static final int[] PATTERN_SLOTS = {18, 19, 20, 21, 22, 23, 24, 25, 27, 28, 29, 30};

   /** La personalización: la misma página en el libro de la compañía y en el de la nación. */
   void style() {
      Ui ui = this.ui;
      ui.img("personalizacion/libro_marco_estandarte", -130, -101);
      if (is(9, Items.LOOM)) {
         this.bannerEditor();
      } else {
         if (is(31, Items.LOOM)) {
            ui.button("personalizacion/libro_marron_ancho", -113, 73, tr("style.banner"), 1.0F, click(31), tip(31));
         }

         ui.img("personalizacion/libro_barra_nombre", 28, -101);
         this.input(TEXT_PREFIX + "nombre", 34, -101, 96, 23, tr("style.name"), Ui.INK, 0xA08A66, true);
         this.colorPicker(-71);
      }

      Book.nexus(ui, 13, -118, -91, 75, 146);
   }

   /** El cuadro del hexadecimal, las muestras con el cuadrado de color y los botones de relleno y borde. */
   private void colorPicker(float hexY) {
      Ui ui = this.ui;
      ui.img("personalizacion/libro_barra_hex", 47, hexY);
      this.input("color_elegido", 53, hexY, 57, 18, "Hex", Ui.INK, 0xA08A66, true);
      this.colorBox(28, -49, "color_elegido", hex -> this.fields.get("color_elegido").text = hex);
      String hex = this.fields.get("color_elegido").text;
      boolean valid = hex.matches("[0-9A-Fa-f]{6}");
      ui.button("personalizacion/libro_marron", 25, 65, tr("style.fill"), 1.0F, valid ? () -> Ui.send("pantalla texto relleno " + hex) : null, null);
      ui.button("personalizacion/libro_marron", 88, 65, tr("style.border"), 1.0F, valid ? () -> Ui.send("pantalla texto borde " + hex) : null, null);
   }

   private void bannerEditor() {
      Ui ui = this.ui;
      ui.button("personalizacion/libro_marron", -137, 73, tr("save"), 1.0F, click(51), tip(51));
      ui.button("personalizacion/libro_marron", -74, 73, tr("cancel"), 1.0F, click(52), tip(52));
      ItemStack current = stack(10);
      for (int n = 0; n < DYE_SLOTS.length; n++) {
         int slot = DYE_SLOTS[n];
         float x = 17 + (n % 8) * 16.5F;
         float y = -103 + (n / 8) * 17;
         if (!current.isEmpty() && current.getItem() == stack(slot).getItem()) {
            ui.img("personalizacion/tintes/libro_tinte_marca", x - 1.5F, y - 1.5F);
         }

         ui.img("personalizacion/tintes/libro_tinte_" + DYES[n], x, y);
         ui.hit(x - 1.5F, y - 1.5F, 16.5F, 16.5F, click(slot), null);
      }

      if (!blank(34)) {
         ui.button("personalizacion/libro_marron_fondo", 37, -68, tr("style.base"), 0.85F, click(34), tip(34));
      }

      for (int n = 0; n < PATTERN_SLOTS.length; n++) {
         int slot = PATTERN_SLOTS[n];
         float x = 25 + (n % 4) * 30;
         float y = -44 + (n / 4) * 27;
         if (blank(slot)) {
            continue;
         }

         boolean over = ui.hit(x, y, 24, 24, click(slot), tip(slot));
         ui.img(over ? "almacen/libro_casilla_hover" : "almacen/libro_casilla", x, y, 24, 24);
         ui.item(stack(slot), x + 2, y + 2, 20);
      }

      this.arrow(31, 40, 38, true);
      this.arrow(32, 115, 38, false);
      ui.text(tr("style.layers"), 20, 52, Ui.INK_FAINT, 0.6F, 0, 0, false, true);
      for (int n = 0; n < 6; n++) {
         int slot = 45 + n;
         float x = 20 + n * 21;
         boolean has = !blank(slot);
         boolean over = has && ui.hit(x, 58, 18, 18, click(slot), tip(slot));
         ui.img(over ? "almacen/libro_casilla_hover" : "almacen/libro_casilla", x, 58, 18, 18);
         if (has) {
            ui.item(stack(slot), x + 1, 59, 16);
         }
      }
   }

   // --- Contratos -----------------------------------------------------------------------------------

   void contracts() {
      Ui ui = this.ui;
      String mode = this.key.substring(Book.CONTRACTS_PREFIX.length());
      boolean list = mode.equals("list");
      boolean tray = mode.equals("tray");
      if (list) {
         this.rememberContracts();
      }

      String openId = mode.equals("detail") && !Book.lore(4).isEmpty() ? Ui.plain(Book.lore(4).get(0)) : "";
      // Izquierda: la lista. Fuera de ella se pinta la última que se vio.
      ui.img("roles/libro_marco_lista", -155, -112);
      int pages = Math.max(1, (CONTRACTS.size() + 6) / 7);
      this.contractPage = Math.max(0, Math.min(this.contractPage, pages - 1));
      for (int n = 0; n < 7; n++) {
         int index = this.contractPage * 7 + n;
         if (index >= CONTRACTS.size()) {
            break;
         }

         ContractRow row = CONTRACTS.get(index);
         float y = -101 + n * 18;
         boolean open = !openId.isEmpty() && openId.equals(row.id);
         if (open) {
            ui.img("general/libro_fila_elegida", -147, y, 132, 18);
            ui.img("contratos/libro_marcador_granate", -153, y + 4.5F);
         }

         Runnable action = list ? click(index) : () -> {
            Ui.send("pantalla clic 45");
            Ui.send("pantalla clic " + index);
         };
         if (!open && !tray && ui.hit(-147, y, 132, 18, action, null)) {
            ui.img("general/libro_fila_hover", -147, y, 132, 18);
         }

         boolean closed = row.icon.is(Items.PAPER);
         ui.img("contratos/contrato_" + contractState(row.icon), -144, y + 2, 11.5F, 14);
         ui.text(row.name, -127, y + 2, closed ? Ui.INK_FAINT : Ui.INK, 1.0F, 0, 108, false, true);
         ui.text(row.status, -127, y + 11, Ui.INK_SOFT, 0.7F, 0, 108, false, true);
         ui.rect(-145, y + 17.5F, 128, 0.5F, 0x408C5A50);
      }

      if (CONTRACTS.isEmpty()) {
         ui.center(tr("contracts.none"), -147, -40, 132, Ui.INK_FAINT, 0.85F);
      }

      if (pages > 1) {
         if (this.contractPage > 0 && ui.hit(-126, 19, 18, 24, () -> this.contractPage--, null) | this.contractPage > 0) {
            ui.img(ui.over(-126, 19, 18, 24) ? "general/libro_flecha_izq_hover" : "general/libro_flecha_izq", -123, 21);
         }

         ui.center((this.contractPage + 1) + " / " + pages, -147, 27, 132, Ui.INK_FAINT, 0.75F);
         if (this.contractPage < pages - 1 && ui.hit(-51, 19, 18, 24, () -> this.contractPage++, null) | this.contractPage < pages - 1) {
            ui.img(ui.over(-51, 19, 18, 24) ? "general/libro_flecha_der_hover" : "general/libro_flecha_der", -48, 21);
         }
      }

      if (!tray) {
         ui.button("contratos/libro_boton_granate_ancho", -152, 67, offerLabel.isEmpty() ? tr("contracts.offer") : offerLabel, 0.85F,
            list ? click(47) : () -> {
               Ui.send("pantalla clic 45");
               Ui.send("pantalla clic 47");
            }, list ? tip(47) : null);
         ui.button("general/libro_boton_marron_ancho", -79, 67, trayLabel.isEmpty() ? tr("contracts.tray") : trayLabel, 0.85F,
            list ? click(49) : () -> {
               Ui.send("pantalla clic 45");
               Ui.send("pantalla clic 49");
            }, list ? tip(49) : null);
      }

      // Derecha: el contrato abierto.
      ui.nine("correo/mailbox_frame", 9, -112, 145, 171, 10);
      if (mode.equals("detail")) {
         this.contractDetail();
      } else {
         ui.center(tr("contracts.pick.1"), 28, -40, 107, 0x5A2E0E, 1.0F);
         ui.center(tr("contracts.pick.2"), 28, -28, 107, 0x7A5A3A, 0.8F);
      }

      if (tray) {
         this.contractTray();
      }

      if (mode.equals("texto")) {
         this.prompt();
      }
   }

   /** Un cuadro para escribir (en el cofre, un yunque): aquí, un aviso con su campo encima de la página. */
   void prompt() {
      Ui ui = this.ui;
      boolean ready = !this.fields.get("pregunta").text.isBlank();
      Book.veil(ui);
      ui.live = true;
      ui.hits.clear();
      ui.shadow(-101, -85, 204, 150, 4, 110);
      ui.img("general/libro_marco_panel", -101, -85);
      ui.center(Ui.plain(Book.menuTitle), -89, -70, 180, 0x5A2E0E, 1.0F);
      Book.separator(ui, -41, -55, 84);
      List<String> hint = new ArrayList<>();
      for (String line : Book.lore(0)) {
         hint.add(Ui.plain(line));
      }

      ui.paragraph(String.join(" ", hint), -84, -43, 168, Ui.INK_SOFT, 0.85F, true, 3);
      ui.img("personalizacion/libro_barra_nombre", -54, -14);
      this.input("pregunta", -48, -14, 96, 23, "", Ui.INK, 0xA08A66, true);
      ui.button("contratos/libro_boton_granate_ancho", -74, 32, tr("accept"), 1.0F, ready ? this::answer : null, null);
      ui.button("general/libro_boton_marron_ancho", 7, 32, tr("cancel"), 1.0F, () -> Ui.send("pantalla cancelar"), null);
   }

   /** Manda lo escrito y pulsa el «aceptar» del cuadro, que es su casilla de resultado. */
   private void answer() {
      String text = this.fields.get("pregunta").text.trim();
      if (!text.isEmpty()) {
         Ui.send("pantalla texto " + text);
         Ui.send("pantalla clic 2");
      }
   }

   private static String contractState(ItemStack icon) {
      return icon.is(Items.WRITABLE_BOOK) ? "turno" : icon.is(Items.BOOK) ? "espera" : icon.is(Items.SHIELD) ? "permanente"
         : icon.is(Items.IRON_SWORD) ? "activo" : "cerrado";
   }

   private void rememberContracts() {
      // Al abrir un contrato, sus casillas pueden llegar antes que el aviso de que la página ya es otra:
      // si no está el botón del pie de la lista, lo que hay no es la lista y se deja la que se vio.
      if (Book.blank(47)) {
         return;
      }

      CONTRACTS.clear();
      for (int i = 0; i < 45; i++) {
         ItemStack icon = stack(i);
         if (icon.isEmpty()) {
            break;
         }

         List<String> lore = Book.lore(i);
         CONTRACTS.add(new ContractRow(icon, name(i), lore.size() > 1 ? lore.get(1) : "", lore.isEmpty() ? "" : Ui.plain(lore.get(0))));
      }

      offerLabel = Ui.plain(name(47));
      String tray = Ui.plain(name(49));
      List<String> lore = Book.lore(49);
      String count = lore.isEmpty() ? "" : Ui.plain(lore.get(0)).replaceAll("[^0-9]", "");
      trayLabel = is(49, Items.CHEST) && !count.isEmpty() ? tray + " §e" + count : tray;
   }

   private void contractDetail() {
      Ui ui = this.ui;
      List<String> lore = Book.lore(4);
      Book.heading(ui, Ui.plain(name(4)), 22, -97, 119, 0x8F2347);
      if (lore.size() > 1) {
         ui.center(lore.get(1), 22, -77, 119, Ui.INK_SOFT, 0.75F);
      }

      float y = -63;
      ui.text(tr("contracts.terms"), 24, y, Ui.INK_FAINT, 0.75F, 0, 0, false, true);
      y += 9;
      for (int i = 3; i < lore.size(); i++) {
         if (Ui.plain(lore.get(i)).isBlank()) {
            continue;
         }

         y += ui.paragraph(lore.get(i), 24, y, 116, Ui.INK, 0.85F, false, 4) + 2;
      }

      List<String> history = Book.lore(13);
      if (!history.isEmpty() && y < 4) {
         y += 3;
         ui.text(tr("contracts.history"), 24, y, Ui.INK_FAINT, 0.75F, 0, 0, false, true);
         y += 9;
         for (int i = 0; i < history.size() && y < 34; i++) {
            ui.text(history.get(i), 24, y, i == history.size() - 1 ? Ui.INK : Ui.INK_SOFT, 0.7F, 0, 116, false, true);
            y += 8;
         }
      }

      if (!blank(22)) {
         String label = Ui.plain(name(22));
         float w = ui.width(label, 0.75F);
         boolean over = ui.hit(81.5F - w / 2 - 3, 35, w + 6, 12, click(22), tip(22));
         ui.center(label, 22, 38, 119, over ? 0xB8305E : 0x8F2347, 0.75F);
         ui.rect(81.5F - w / 2, 45.5F, w, 0.5F, 0xA08F2347);
      }

      // Los botones del contrato: los que traiga el menú, de izquierda a derecha.
      int[] slots = {29, 30, 31, 33, 40};
      List<Integer> present = new ArrayList<>();
      for (int slot : slots) {
         if (!blank(slot)) {
            present.add(slot);
         }
      }

      float width = present.size() <= 2 ? 63 : 42;
      float total = present.size() * width + (present.size() - 1) * 2;
      float x = 81.5F - total / 2;
      for (int slot : present) {
         ItemStack icon = stack(slot);
         boolean green = icon.is(Items.LIME_CONCRETE) || icon.is(Items.EMERALD_BLOCK);
         boolean red = icon.is(Items.RED_CONCRETE) || icon.is(Items.REDSTONE_BLOCK) || icon.is(Items.BARRIER);
         String tex = green ? "roles/libro_boton_verde" : red ? "roles/libro_boton_rojo" : "contratos/libro_boton_granate";
         this.wideButton(tex, x, green || red ? 67 : 68.5F, width, Ui.plain(name(slot)), click(slot), tip(slot));
         x += width + 2;
      }
   }

   /** Un botón estirado a ese ancho sin deformar las esquinas. */
   void wideButton(String tex, float x, float y, float w, String label, Runnable action, List<String> tip) {
      Ui ui = this.ui;
      float h = Ui.h(tex);
      boolean over = ui.hit(x, y, w, h, action, tip);
      ui.nine(over ? tex + "_hover" : tex, x, y, w, h, 4);
      float scale = Math.min(0.85F, (w - 6) / Math.max(1, ui.font.width(label)));
      ui.text(label, x, y + (h - 8 * scale) / 2, 0xFFFFFF, scale, 1, w, true, false);
   }

   private void contractTray() {
      Ui ui = this.ui;
      Book.veil(ui);
      ui.live = true;
      ui.hits.clear();
      ui.shadow(-101, -85, 204, 150, 4, 110);
      ui.img("general/libro_marco_panel", -101, -85);
      ui.center(Ui.plain(trayLabel.replaceAll(" §e[0-9]+$", "")), -89, -72, 180, 0x8F2347, 1.0F);
      Book.separator(ui, -41, -59, 84);
      boolean shift = Screen.hasShiftDown();
      for (int i = 0; i < 45; i++) {
         float x = -67 + (i % 9) * 15;
         float y = -50 + (i / 9) * 15;
         ItemStack stack = stack(i);
         int slot = i;
         boolean over = !stack.isEmpty() && ui.hit(x, y, 15, 15, () -> Ui.send("pantalla clic " + slot + (Screen.hasShiftDown() ? " shift" : "")), tip(i));
         ui.img(over ? "almacen/libro_casilla_hover" : "almacen/libro_casilla", x, y);
         if (!stack.isEmpty()) {
            ui.item(stack, x + 1, y + 1, 13);
            if (stack.getCount() > 1) {
               String count = String.valueOf(stack.getCount());
               ui.g.pose().pushPose();
               ui.lift(200.0F);
               ui.text(count, x, y + 9.5F, 0xFFFFFF, 0.6F, 2, 14.5F, true, false);
               ui.g.pose().popPose();
            }
         }
      }

      ui.button("general/libro_boton_marron_ancho", -34, 36, tr("back"), 1.0F, click(45), null);
   }

   // --- ratón y teclado -----------------------------------------------------------------------------

   private float unitX(double x) {
      return (float)((x - this.ui.cx) / this.ui.scale);
   }

   private float unitY(double y) {
      return (float)((y - this.ui.cy) / this.ui.scale);
   }

   @Override
   public boolean mouseClicked(double mouseX, double mouseY, int button) {
      if (button == 1 && Book.nation) {
         return this.nation.rightClick();
      }

      if (button == 1 && Book.nation) {
         return this.nation.rightClick();
      }

      if (button == 1 && Book.nation) {
         return this.nation.rightClick();
      }

      if (button != 0) {
         return false;
      }

      float mx = this.unitX(mouseX);
      float my = this.unitY(mouseY);
      // La rueda de color.
      if (this.wheelVar != null && mx >= this.wheelX - 2 && mx < this.wheelX + 84 && my >= this.wheelY - 2 && my < this.wheelY + 51) {
         this.blur();
         this.wheelDrag = mx >= this.wheelX + 68 ? 2 : 1;
         this.pick(mx, my);
         return true;
      }

      // La lista de roles: un clic elige y arrastrar ordena.
      if (this.listLive && mx >= 16 && mx < 148 && my >= -101 && my < 43) {
         int row = (int)((my + 101) / 18);
         if (row < this.roleCount()) {
            this.blur();
            this.pressedRow = row;
            this.dragging = false;
            this.pressY = my;
            this.grabOffset = my - (-101 + row * 18);
            return true;
         }
      }

      Ui.Hit hit = this.ui.hitAt(mx, my);
      String before = this.focused;
      if (hit != null) {
         // Lo escrito sale antes que el clic: si no, «Guardar» llegaría al servidor antes que el texto.
         this.blur();
         hit.action().run();
         if (this.focused == null || !this.focused.equals(before)) {
            Ui.clickSound();
         }
      } else {
         this.blur();
      }

      return true;
   }

   @Override
   public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
      float mx = this.unitX(mouseX);
      float my = this.unitY(mouseY);
      if (this.wheelDrag != 0 && this.wheelVar != null) {
         this.pick(mx, my);
         return true;
      }

      if (this.pressedRow >= 0 && !this.dragging && Math.abs(my - this.pressY) > 3
         && Book.flag(stack(ROLE_ROWS[this.pressedRow]), DRAGGABLE)) {
         this.dragging = true;
      }

      return this.pressedRow >= 0;
   }

   @Override
   public boolean mouseReleased(double mouseX, double mouseY, int button) {
      if (this.wheelDrag != 0) {
         this.wheelDrag = 0;
         if (this.wheelVar != null && this.wheelVar.startsWith(TEXT_PREFIX)) {
            this.commit(this.wheelVar);
         }

         return true;
      }

      int row = this.pressedRow;
      if (row >= 0) {
         boolean dragged = this.dragging;
         this.pressedRow = -1;
         this.dragging = false;
         if (dragged) {
            this.ui.my = this.unitY(mouseY);
            this.pressedRow = row;
            int gap = this.roleGap(this.roleCount());
            this.pressedRow = -1;
            if (gap != row && gap != row + 1) {
               Ui.send("pantalla texto mover " + row + " " + gap);
            }
         } else {
            Ui.clickSound();
            Ui.send("pantalla clic " + ROLE_ROWS[row]);
         }

         return true;
      }

      return false;
   }

   @Override
   public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
      if (this.key.endsWith("/correo")) {
         this.mailScroll = Math.max(0, this.mailScroll - (int)Math.signum(scrollY) * 2);
         return true;
      }

      return false;
   }

   @Override
   public boolean charTyped(char typed, int modifiers) {
      if (this.focused == null) {
         return false;
      }

      this.fields.get(this.focused).type(String.valueOf(typed));
      return true;
   }

   @Override
   public boolean keyPressed(int key, int scanCode, int modifiers) {
      if (key == GLFW.GLFW_KEY_ESCAPE && this.nation.closeDialog()) {
         return true;
      }

      if (key == GLFW.GLFW_KEY_ESCAPE && this.nation.closeDialog()) {
         return true;
      }

      if (key == GLFW.GLFW_KEY_ESCAPE && this.nation.closeDialog()) {
         return true;
      }

      if (key == GLFW.GLFW_KEY_ESCAPE && this.key.equals(Book.PROMPT_KEY)) {
         // Escape en un cuadro de texto lo cancela y vuelve a la página, sin cerrar el libro.
         Ui.send("pantalla cancelar");
         return true;
      }

      if (key == GLFW.GLFW_KEY_ESCAPE) {
         Minecraft minecraft = Minecraft.getInstance();
         if (minecraft.player != null) {
            minecraft.player.closeContainer();
         }

         return true;
      }

      if (this.focused == null) {
         return false;
      }

      Field field = this.fields.get(this.focused);
      boolean control = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
      if (key == GLFW.GLFW_KEY_BACKSPACE) {
         field.backspace(control);
      } else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
         if (this.focused.equals("carta")) {
            this.sendLetter();
         } else if (this.focused.equals("pregunta") && this.nation.asking()) {
            this.nation.answerAsk();
         } else if (this.focused.equals("pregunta") && this.nation.asking()) {
            this.nation.answerAsk();
         } else if (this.focused.equals("pregunta") && this.nation.asking()) {
            this.nation.answerAsk();
         } else if (this.focused.equals("pregunta")) {
            this.answer();
         } else {
            this.blur();
         }
      } else if (control && key == GLFW.GLFW_KEY_V) {
         field.type(Minecraft.getInstance().keyboardHandler.getClipboard().replace('\n', ' '));
      }

      return true;
   }
}
