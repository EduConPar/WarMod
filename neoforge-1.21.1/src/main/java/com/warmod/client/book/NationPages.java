package com.warmod.client.book;

import static com.warmod.client.book.Book.blank;
import static com.warmod.client.book.Book.click;
import static com.warmod.client.book.Book.is;
import static com.warmod.client.book.Book.lore;
import static com.warmod.client.book.Book.name;
import static com.warmod.client.book.Book.stack;
import static com.warmod.client.book.Book.tip;
import static com.warmod.client.book.Book.tr;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Las páginas del libro de la nación. No tienen pantallas propias en el servidor: pintan las de
 * siempre (la portada, las listas de territorio, la crónica de guerras) leyendo sus casillas, y lo que
 * aún no tiene página propia sale en una genérica, con sus botones en una rejilla.
 */
final class NationPages {
   static final String MERCENARIES = "warmod:MercenariesMenu";
   static final String MAIL = "warmod:MailMenu";
   private static final String BANNER = "warmod_nexo_estandarte";
   private static final int TEAL = 0x0F6E64;
   private static final int GOLD = 0x8A5A00;
   private static final int RED = 0x8A1E14;
   private static final float TOP = -112;
   private static final float FULL = 202;
   private static final float SHORT = 165;
   /** Las dos filas de botones del marco de la derecha, por dentro de su borde. */
   private static final float ROW_1 = 28;
   private static final float ROW_2 = 53;
   private static final String LIST_FRAME = "roles/libro_marco_lista";
   private static final String PANEL_FRAME = "campamento/libro_marco_campamento";
   private static final String TEAL_BUTTON = "territorio/libro_boton_turquesa_ancho";
   private static final String GOLD_BUTTON = "nacion/libro_boton_dorado_ancho";
   private static final String RED_BUTTON = "guerras/libro_boton_rojo_oscuro_ancho";
   static final String BROWN_BUTTON = "general/libro_boton_marron_ancho";
   private static final String GREEN_BUTTON = "correo/libro_boton_verde_ancho";
   private static final String WINE_BUTTON = "contratos/libro_boton_granate_ancho";
   private static final int GREEN = 0x3D5E00;
   private static final int WINE = 0x8F2347;

   /** Una fila de una lista que se sigue enseñando cuando el menú ya es otro. */
   private record Row(ItemStack icon, String name, String info, int slot, int color) {
   }

   private static final List<Row> WARS = new ArrayList<>();
   /** La colonia que se está administrando, o null si el libro es el de la nación propia. Se ve en su portada. */
   private final BookScreen screen;
   private final Ui ui;
   // Lo que hay elegido en la lista de la izquierda, y por qué página van las listas.
   private String listKind = "";
   private int pick = -1;
   private int scroll;
   private int subScroll;
   private String lastKey = "";
   /** La casilla que tiene el ratón encima en la página genérica, para el clic derecho. */
   private int hoverSlot = -1;
   // Un aviso de confirmación, o una pregunta con su campo, que no pasan por el servidor.
   private String dialogTitle;
   private String dialogBody;
   private String dialogOk;
   private Runnable dialogAction;
   private String askTitle;
   private String askHint;
   private Consumer<String> askAction;

   NationPages(BookScreen screen) {
      this.screen = screen;
      this.ui = screen.ui;
   }

   static boolean handles(String key) {
      return key.startsWith(Book.NATION_PREFIX) || key.startsWith(Book.WAR_PREFIX) || key.equals(MERCENARIES) || key.equals(MAIL);
   }

   /** La pestaña a la que pertenece una pantalla. */
   static String tabOf(String key) {
      if (key.startsWith(Book.WAR_PREFIX)) {
         return "guerras";
      }

      if (key.startsWith(Book.CONTRACTS_PREFIX) || key.equals(MERCENARIES)) {
         return "contratos";
      }

      if (key.equals(MAIL)) {
         return "correo";
      }

      String screen = key.substring(Math.min(key.length(), Book.NATION_PREFIX.length()));
      return switch (screen) {
         case "ListScreen", "RegionMapScreen" -> "territorio";
         case "libro/miembros", "libro/roles" -> "miembros";
         case "libro/personalizacion" -> "personalizacion";
         case "libro/correo" -> "correo";
         case "ProtectionScreen" -> "proteccion";
         default -> "nacion";
      };
   }

   void render(String key) {
      if (!key.equals(this.lastKey)) {
         this.lastKey = key;
         this.subScroll = 0;
         this.closeDialog();
      }

      this.hoverSlot = -1;
      boolean prompt = key.equals(Book.PROMPT_KEY);
      Book.frameNation(this.ui, tabOf(prompt ? Book.lastKey : key), key.equals(Book.NATION_PREFIX + "libro/roles"));
      colonyBar(this.ui);
      // Los miembros, los roles, la personalización y el correo son las mismas páginas que en el libro de la compañía.
      if (key.equals(Book.NATION_PREFIX + "libro/miembros")) {
         this.screen.members();
      } else if (key.equals(Book.NATION_PREFIX + "libro/roles")) {
         this.screen.roles();
      } else if (key.equals(Book.NATION_PREFIX + "libro/personalizacion")) {
         this.screen.style();
      } else if (key.equals(Book.NATION_PREFIX + "libro/correo")) {
         this.screen.mail();
      } else if (key.equals(Book.NATION_PREFIX + "MainScreen")) {
         this.home();
      } else if (key.equals(Book.NATION_PREFIX + "ListScreen")) {
         this.territory();
      } else if (key.equals(Book.NATION_PREFIX + "RegionMapScreen")) {
         this.map();
      } else if (key.equals(MAIL)) {
         this.mail();
      } else if (key.equals(MERCENARIES)) {
         this.mercenaries();
      } else if (key.startsWith(Book.WAR_PREFIX)) {
         this.wars(key.substring(Book.WAR_PREFIX.length()));
      } else if (prompt && !Book.lastKey.startsWith(Book.CONTRACTS_PREFIX)) {
         this.screen.prompt();
      } else if (key.startsWith(Book.CONTRACTS_PREFIX)) {
         this.screen.contracts();
      } else {
         this.generic();
      }

      if (this.dialogAction != null) {
         Runnable action = this.dialogAction;
         Book.dialog(this.ui, this.dialogTitle, RED, this.dialogBody, this.dialogOk, RED_BUTTON, () -> {
            this.closeDialog();
            action.run();
         }, this::closeDialog);
      } else if (this.askAction != null) {
         this.drawAsk();
      }
   }

   /** Sobre el libro, mientras se administra una colonia: cuál es, y el botón de volver al libro propio. */
   static void colonyBar(Ui ui) {
      if (Book.colony == null) {
         return;
      }

      ui.shadow(-123, -157, 156, 28, 3, 90);
      ui.nine("campamento/libro_marco_campamento", -125, -160, 160, 31, 8);
      ui.center(tr("colony.managing"), -119, -154, 148, Ui.INK_FAINT, 0.7F);
      ui.text(Book.colony, -119, -146, GOLD, 1.0F, 1, 148, false, true);
      wide(ui, BROWN_BUTTON, 41, -156.5F, 84, tr("colony.back"), () -> {
         Book.colony = null;
         Ui.send("pantalla libro nacion_volver");
      }, null);
   }

   /** Un botón estirado al ancho que haga falta, con el texto encogido si no cabe. */
   static void wide(Ui ui, String tex, float x, float y, float w, String label, Runnable action, List<String> tip) {
      float h = Ui.h(tex);
      boolean over = ui.hit(x, y, w, h, action, tip);
      ui.nine(over ? tex + "_hover" : tex, x, y, w, h, 4);
      float scale = Math.min(0.85F, (w - 6) / Math.max(1, ui.font.width(label)));
      ui.text(label, x, y + (h - 8 * scale) / 2, 0xFFFFFF, scale, 1, w, true, false);
   }

   // --- avisos locales --------------------------------------------------------------------------------

   private void confirm(String title, String body, String ok, Runnable action) {
      this.dialogTitle = title;
      this.dialogBody = body;
      this.dialogOk = ok;
      this.dialogAction = action;
   }

   private void ask(String title, String hint, Consumer<String> action) {
      this.askTitle = title;
      this.askHint = hint;
      this.askAction = action;
      this.screen.fields.get("pregunta").text = "";
      this.screen.focused = "pregunta";
   }

   /** Cierra el aviso o la pregunta que haya. */
   boolean closeDialog() {
      boolean open = this.dialogAction != null || this.askAction != null;
      this.dialogAction = null;
      this.askAction = null;
      return open;
   }

   boolean asking() {
      return this.askAction != null;
   }

   void answerAsk() {
      String text = this.screen.fields.get("pregunta").text.trim();
      Consumer<String> action = this.askAction;
      if (!text.isEmpty() && action != null) {
         this.closeDialog();
         action.accept(text);
      }
   }

   private void drawAsk() {
      Ui ui = this.ui;
      boolean ready = !this.screen.fields.get("pregunta").text.isBlank();
      Book.veil(ui);
      ui.live = true;
      ui.hits.clear();
      ui.shadow(-101, -85, 204, 150, 4, 110);
      ui.img("general/libro_marco_panel", -101, -85);
      ui.center(this.askTitle, -89, -70, 180, TEAL, 1.0F);
      Book.separator(ui, -41, -55, 84);
      ui.paragraph(this.askHint, -84, -43, 168, Ui.INK_SOFT, 0.85F, true, 3);
      ui.img("personalizacion/libro_barra_nombre", -54, -14);
      this.screen.input("pregunta", -48, -14, 96, 23, "", Ui.INK, 0xA08A66, true);
      ui.button(TEAL_BUTTON, -74, 32, tr("accept"), 1.0F, ready ? this::answerAsk : null, null);
      ui.button(BROWN_BUTTON, 7, 32, tr("cancel"), 1.0F, this::closeDialog, null);
   }

   /** El clic derecho de la página genérica, que en el cofre es otra acción del mismo botón. */
   boolean rightClick() {
      if (this.hoverSlot < 0 || this.dialogAction != null || this.askAction != null) {
         return false;
      }

      Ui.send("pantalla clic " + this.hoverSlot + " derecho");
      Ui.clickSound();
      return true;
   }

   // --- piezas ----------------------------------------------------------------------------------------

   private void frames(boolean tallList) {
      this.ui.nine(LIST_FRAME, -155, TOP, 147, tallList ? FULL : SHORT, 8);
      this.ui.nine(PANEL_FRAME, 9, TOP, 145, FULL, 8);
   }

   /** Dos botones dentro del marco de la derecha. */
   private void two(float y, String texLeft, String left, Runnable onLeft, List<String> tipLeft, String texRight, String right, Runnable onRight,
                    List<String> tipRight) {
      wide(this.ui, texLeft, 21.5F, y, 57, left, onLeft, tipLeft);
      wide(this.ui, texRight, 86.5F, y, 57, right, onRight, tipRight);
   }

   private void one(float y, String tex, String label, Runnable action, List<String> tip) {
      wide(this.ui, tex, 9 + (145 - 69) / 2.0F, y, 69, label, action, tip);
   }

   private void pair(String label, String value, float x, float y, float w) {
      this.ui.center(label, x, y, w, Ui.INK_FAINT, 0.75F);
      this.ui.text(value, x, y + 9, Ui.INK, 1.0F, 1, w, false, true);
   }

   private static int inkOf(String raw, int fallback) {
      int color = Ui.firstColor(raw);
      return color < 0 ? fallback : Ui.ink(color);
   }

   /** Las casillas ocupadas de un tramo, sin los botones de pasar página ni los avisos de «no hay nada». */
   private static List<Integer> filled(int from, int to, int... skip) {
      List<Integer> out = new ArrayList<>();
      next:
      for (int slot = from; slot < to; slot++) {
         for (int other : skip) {
            if (slot == other) {
               continue next;
            }
         }

         if (!blank(slot) && !is(slot, Items.BARRIER)) {
            out.add(slot);
         }
      }

      return out;
   }

   /** El segundo párrafo de una descripción: la explicación, sin las cifras de arriba ni la ayuda de abajo. */
   private static String explanation(List<String> lines) {
      StringBuilder out = new StringBuilder();
      int block = 0;
      for (String line : lines) {
         String text = Ui.plain(line).trim();
         if (text.isEmpty()) {
            block++;
            continue;
         }

         if (block == 1) {
            out.append(out.length() > 0 ? " " : "").append(text);
         }
      }

      return out.toString();
   }

   /**
    * Una lista de filas con su icono, su nombre y una línea debajo.
    *
    * @param chosen la fila elegida, o -1
    * @return la página por la que va, ya acotada
    */
   private int rows(List<Row> rows, float x, float y0, float w, int per, int page, int chosen, String marker, java.util.function.IntConsumer onClick,
                    boolean tips) {
      Ui ui = this.ui;
      int pages = Math.max(1, (rows.size() + per - 1) / per);
      page = Math.max(0, Math.min(page, pages - 1));
      for (int n = 0; n < per; n++) {
         int index = page * per + n;
         if (index >= rows.size()) {
            break;
         }

         Row row = rows.get(index);
         float y = y0 + n * 18;
         if (index == chosen) {
            ui.img("general/libro_fila_elegida", x, y, w, 18);
            if (marker != null) {
               ui.img(marker, x - 6, y + 4.5F);
            }
         } else if (ui.hit(x, y, w, 18, () -> onClick.accept(index), tips ? tip(row.slot) : null) && onClick != NO_CLICK) {
            ui.img("general/libro_fila_hover", x, y, w, 18);
         }

         boolean capital = row.name.startsWith("★");
         ui.item(row.icon, x + 3, y + 2.5F, 13);
         ui.text(capital ? row.name.substring(1).trim() : row.name, x + 20, y + 2, row.color, 1.0F, 0, w - (capital ? 52 : 23), false, true);
         ui.text(row.info, x + 20, y + 11, Ui.INK_SOFT, 0.7F, 0, w - 23, false, true);
         if (capital) {
            ui.text(tr("territory.capital.mark"), x, y + 3, 0xB8860B, 0.7F, 2, w - 4, false, false);
         }

         ui.rect(x + 2, y + 17.5F, w - 4, 0.5F, 0x408C5A50);
      }

      return page;
   }

   private static final java.util.function.IntConsumer NO_CLICK = index -> {
   };

   /** Las flechas de pasar página de una lista, con el «1 / 3» en medio. */
   private void pager(float x, float y, float w, String label, Runnable onPrev, Runnable onNext) {
      Ui ui = this.ui;
      if (onPrev != null) {
         boolean over = ui.hit(x + 18, y - 2, 18, 24, onPrev, null);
         ui.img(over ? "general/libro_flecha_izq_hover" : "general/libro_flecha_izq", x + 21, y);
      }

      ui.center(label, x, y + 6, w, Ui.INK_FAINT, 0.75F);
      if (onNext != null) {
         boolean over = ui.hit(x + w - 36, y - 2, 18, 24, onNext, null);
         ui.img(over ? "general/libro_flecha_der_hover" : "general/libro_flecha_der", x + w - 33, y);
      }
   }

   private static List<Row> rowsOf(List<Integer> slots) {
      List<Row> out = new ArrayList<>();
      for (int slot : slots) {
         List<String> lines = lore(slot);
         String plain = Ui.plain(name(slot)).trim();
         // El nombre con su color (el de un rol, el de un hilo sin leer); la capital, en tinta normal.
         out.add(new Row(stack(slot).copy(), plain.startsWith("⚔") ? plain.substring(1).trim() : plain, lines.isEmpty() ? "" : Ui.plain(lines.get(0)), slot,
            plain.startsWith("★") ? Ui.INK : inkOf(name(slot), Ui.INK)));
      }

      return out;
   }

   // --- Nación ----------------------------------------------------------------------------------------

   private void home() {
      Ui ui = this.ui;
      ui.nine("campamento/libro_marco_nexo", -131, TOP, 99, FULL, 8);
      // El estandarte, de pie en su asta y balanceándose, como el nexo de una compañía; llena el marco.
      String banner = Book.data(stack(4), BANNER);
      if (banner != null) {
         Book.nexus(ui, banner, -123, TOP + 10, 83, FULL - 20);
      } else {
         ui.item(stack(4), -131 + (99 - 170) / 2.0F, TOP + (FULL - 170) / 2.0F, 170);
      }
      ui.nine("campamento/libro_marco_campamento", 12, TOP, 139, FULL, 8);
      Book.heading(ui, Ui.plain(name(4)), 27, -98, 109, GOLD);
      float y = -76;
      List<String> lines = lore(4);
      // La primera línea es el id de la nación, que aquí no dice nada.
      for (int i = 1; i < lines.size() && y < 46; i++) {
         String raw = lines.get(i);
         String text = Ui.plain(raw).trim();
         if (text.isEmpty()) {
            continue;
         }

         // Una línea puede traer varios datos separados por dos espacios: van uno al lado de otro.
         String[] parts = text.split("\\s{2,}");
         boolean pairs = true;
         for (String part : parts) {
            pairs &= part.indexOf(": ") > 0;
         }

         if (pairs) {
            float w = 109.0F / parts.length;
            for (int n = 0; n < parts.length; n++) {
               int colon = parts[n].indexOf(": ");
               this.pair(parts[n].substring(0, colon), parts[n].substring(colon + 2), 27 + n * w, y, w);
            }

            y += 22;
         } else {
            y += ui.paragraph(text, 27, y + 2, 109, inkOf(raw, Ui.INK_SOFT), 0.8F, true, 3) + 6;
         }
      }
   }

   // --- Territorio ------------------------------------------------------------------------------------

   private void chips(String chosen) {
      Ui ui = this.ui;
      float x = -146;
      for (String kind : new String[]{"regiones", "colonias", "garantias"}) {
         String label = tr("territory." + kind);
         float w = ui.width(label, 0.8F);
         boolean is = kind.equals(chosen);
         boolean over = !is && ui.hit(x - 2, -106, w + 4, 12, () -> Ui.send("pantalla libro nacion_" + kind), null);
         ui.text(label, x, -103, is || over ? TEAL : Ui.INK_FAINT, 0.8F, 0, 0, false, false);
         if (is) {
            ui.rect(x, -95, w, 1, 0xFF000000 | TEAL);
         }

         x += w + 9;
      }
   }

   private void territory() {
      Ui ui = this.ui;
      String kind = is(4, Items.FILLED_MAP) ? "regiones" : is(4, Items.SHIELD) ? "garantias" : "colonias";
      if (!kind.equals(this.listKind)) {
         this.listKind = kind;
         this.pick = -1;
         this.scroll = 0;
      }

      boolean regions = kind.equals("regiones");
      boolean footer = regions && !blank(8);
      this.frames(!footer);
      this.chips(kind);
      List<Integer> slots = filled(9, 36);
      List<Row> rows = rowsOf(slots);
      int per = footer ? 7 : 9;
      int pages = Math.max(1, (rows.size() + per - 1) / per);
      if (pages > 1) {
         per--;
         pages = Math.max(1, (rows.size() + per - 1) / per);
      }

      this.scroll = this.rows(rows, -147, -88, 132, per, this.scroll, this.pick, "territorio/libro_marcador_turquesa", index -> this.pick = index, false);
      if (pages > 1) {
         this.pager(-147, -88 + per * 18 - 1, 132, (this.scroll + 1) + " / " + pages, this.scroll > 0 ? () -> this.scroll-- : null,
            this.scroll < pages - 1 ? () -> this.scroll++ : null);
      }

      List<String> head = lore(4);
      if (footer) {
         wide(ui, TEAL_BUTTON, -152, 67, 69, tr("territory.new"), click(8), tip(8));
         ui.paragraph(head.isEmpty() ? "" : Ui.plain(head.get(0)), -79, 70, 66, Ui.INK_SOFT, 0.7F, false, 2);
      }

      if (rows.isEmpty()) {
         ui.center(tr("territory.none." + kind), -147, -40, 132, Ui.INK_FAINT, 0.85F);
      }

      if (this.pick < 0 || this.pick >= rows.size()) {
         ui.center(tr("territory.pick.1"), 22, -60, 119, 0x5A2E0E, 1.0F);
         float used = ui.paragraph(tr("territory.pick.2"), 22, -48, 119, 0x7A5A3A, 0.8F, true, 3);
         ui.paragraph(explanation(head), 28, -40 + used, 107, Ui.INK_FAINT, 0.7F, true, 9);
         return;
      }

      Row row = rows.get(this.pick);
      int slot = row.slot;
      boolean capital = row.name.startsWith("★");
      String title = capital ? row.name.substring(1).trim() : row.name;
      Book.heading(ui, title, 22, -97, 119, TEAL);
      float y = -74;
      for (String line : lore(slot)) {
         String text = Ui.plain(line).trim();
         if (text.isEmpty()) {
            break;
         }

         ui.text(text, 22, y, inkOf(line, Ui.INK), 0.9F, 1, 119, false, true);
         y += 11;
      }

      ui.paragraph(explanation(head), 28, y + 6, 107, Ui.INK_FAINT, 0.7F, true, 7);
      switch (kind) {
         case "regiones" -> {
            if (capital) {
               this.one(ROW_2, TEAL_BUTTON, tr("territory.map"), click(slot), null);
            } else {
               this.two(ROW_2, TEAL_BUTTON, tr("territory.map"), click(slot), null,
                  GOLD_BUTTON, tr("territory.capital"), () -> Ui.send("pantalla clic " + slot + " derecho"), null);
            }
         }
         case "colonias" -> {
            String id = Book.data(stack(slot), "warmod_id");
            this.two(ROW_1, TEAL_BUTTON, tr("territory.manage"), click(slot), null,
               TEAL_BUTTON, tr("territory.leader"), id == null ? null : () -> this.ask(tr("territory.leader.title", title), tr("territory.leader.hint"), who -> {
                  Ui.send("nation leader " + who + " " + id);
                  Ui.send("pantalla libro nacion_colonias");
               }), null);
            this.one(ROW_2, RED_BUTTON, tr("territory.release"), () -> this.confirm(tr("territory.release.title", title), tr("territory.release.body"),
               tr("territory.release"), () -> {
                  Ui.send("pantalla clic " + slot + " derecho");
                  this.pick = -1;
               }), null);
         }
         default -> this.one(ROW_2, RED_BUTTON, tr("territory.withdraw"), () -> this.confirm(tr("territory.withdraw.title", title), tr("territory.withdraw.body"),
            tr("territory.withdraw"), () -> {
               Ui.send("pantalla clic " + slot);
               this.pick = -1;
            }), null);
      }
   }

   private static final int[][] MAP_COLORS = {{0xFF2FA89A, 0xFF0F6E64}, {0xFFE0B040, 0xFF8A5A00}, {0xFFC9B48A, 0xFF8C7A56}, {0xFF8E8272, 0xFF6A6052}};

   private static int[] mapColor(char kind) {
      return MAP_COLORS[kind == 'r' ? 0 : kind == 'o' ? 1 : kind == 'n' ? 2 : 3];
   }

   /** El mapa de chunks de una región: los nueve por nueve de alrededor; un clic mete o saca cada uno. */
   private void map() {
      Ui ui = this.ui;
      this.frames(true);
      String region = Ui.plain(name(4)).trim();
      Book.heading(ui, region, -147, -101, 131, TEAL);
      String data = Book.data(stack(4), "warmod_mapa");
      String center = Book.data(stack(4), "warmod_mapa_centro");
      int cx = 0;
      int cz = 0;
      if (center != null && center.contains(",")) {
         try {
            cx = Integer.parseInt(center.substring(0, center.indexOf(',')));
            cz = Integer.parseInt(center.substring(center.indexOf(',') + 1));
         } catch (NumberFormatException e) {
            // Sin centro, las coordenadas de la nota salen relativas.
         }
      }

      float size = 13;
      float gx = -147 + (131 - 9 * size) / 2.0F;
      float gy = -76;
      if (data != null && data.length() >= 81) {
         for (int r = 0; r < 9; r++) {
            for (int q = 0; q < 9; q++) {
               char kind = data.charAt(r * 9 + q);
               int[] color = mapColor(kind);
               float x = gx + q * size;
               float y = gy + r * size;
               int dx = q - 4;
               int dz = r - 4;
               boolean here = dx == 0 && dz == 0;
               boolean over = false;
               if (kind != '.') {
                  String what = tr(kind == 'r' ? "map.remove" : kind == 'o' ? "map.other" : "map.add", region);
                  over = ui.hit(x, y, size - 1, size - 1, () -> Ui.send("pantalla texto " + dx + " " + dz), List.of(tr("map.chunk", cx + dx, cz + dz), what));
               }

               if (here || over) {
                  ui.rect(x - 1, y - 1, size + 1, size + 1, over ? 0xFFF4B41B : 0xFFFFFFFF);
               }

               ui.rect(x, y, size - 1, size - 1, color[1]);
               ui.rect(x + 1, y + 1, size - 3, size - 3, color[0]);
            }
         }
      }

      ui.center("N", -147, -84, 131, Ui.INK_FAINT, 0.6F);
      ui.center(tr("map.here", cx, cz), -147, 47, 131, Ui.INK_SOFT, 0.75F);
      List<String> info = lore(4);
      if (!info.isEmpty()) {
         ui.center(Ui.plain(info.get(0)), -147, 58, 131, Ui.INK_FAINT, 0.7F);
      }

      Book.heading(ui, tr("map.title"), 22, -97, 119, TEAL);
      String[] legend = {"map.legend.region", "map.legend.other", "map.legend.nation", "map.legend.outside"};
      for (int n = 0; n < legend.length; n++) {
         int[] color = MAP_COLORS[n];
         ui.rect(26, -72 + n * 14, 9, 9, color[1]);
         ui.rect(27, -71 + n * 14, 7, 7, color[0]);
         ui.text(tr(legend[n]), 40, -71 + n * 14, Ui.INK, 0.8F, 0, 98, false, true);
      }

      ui.rect(25, -17, 11, 11, 0xFFFFFFFF);
      ui.rect(27, -15, 7, 7, MAP_COLORS[0][0]);
      ui.text(tr("map.legend.here"), 40, -15, Ui.INK, 0.8F, 0, 98, false, true);
      ui.paragraph(tr("map.hint"), 28, 6, 107, Ui.INK_FAINT, 0.7F, true, 5);
      this.one(ROW_2, BROWN_BUTTON, tr("back"), click(45), null);
   }

   // --- Guerras ---------------------------------------------------------------------------------------

   private void wars(String sub) {
      Ui ui = this.ui;
      boolean list = sub.equals("WarListScreen");
      boolean detail = sub.equals("WarDetailScreen");
      if (list) {
         WARS.clear();
         WARS.addAll(rowsOf(filled(9, 45)));
      }

      int per = 8;
      int pages = Math.max(1, (WARS.size() + per - 1) / per);
      boolean arrows = pages > 1 || list && (!blank(45) || !blank(53));
      // Sin flechas debajo, el marco de la lista llega hasta el pie de la hoja.
      this.frames(!arrows);
      String open = list ? "" : Ui.plain(name(4)).trim();
      int chosen = -1;
      for (int i = 0; i < WARS.size(); i++) {
         if (WARS.get(i).name.equals(open)) {
            chosen = i;
         }
      }

      this.scroll = this.rows(WARS, -147, -103, 132, per, this.scroll, chosen, "guerras/libro_marcador_rojo", index -> {
         int slot = WARS.get(index).slot;
         // Desde una guerra abierta hay que volver antes a la lista, que es donde está su casilla.
         if (!list && !detail) {
            Ui.send("pantalla clic 49");
         }

         if (!list) {
            Ui.send("pantalla clic 45");
         }

         Ui.send("pantalla clic " + slot);
      }, false);
      if (WARS.isEmpty()) {
         ui.center(tr("war.none"), -147, -40, 132, Ui.INK_FAINT, 0.85F);
      }

      // Las flechas pasan primero las filas que no caben y luego las páginas del servidor.
      Runnable prev = this.scroll > 0 ? () -> this.scroll-- : list && !blank(45) ? click(45) : null;
      Runnable next = this.scroll < pages - 1 ? () -> this.scroll++ : list && !blank(53) ? click(53) : null;
      if (prev != null || next != null) {
         this.pager(-147, 62, 132, list && !blank(49) ? Ui.plain(name(49)) : (this.scroll + 1) + " / " + pages, prev, next);
      }

      if (list) {
         ui.center(tr("war.pick.1"), 22, -40, 119, 0x5A2E0E, 1.0F);
         ui.paragraph(tr("war.pick.2"), 22, -28, 119, 0x7A5A3A, 0.8F, true, 3);
         return;
      }

      Book.heading(ui, open, 22, -97, 119, RED);
      if (detail) {
         float y = -77;
         for (String line : lore(4)) {
            String text = Ui.plain(line).trim();
            if (!text.isEmpty() && !text.equals("—")) {
               ui.text(text, 22, y, inkOf(line, Ui.INK_SOFT), 0.75F, 1, 119, false, true);
               y += 8.5F;
            }
         }

         this.pair(tr("war.attacker"), Ui.plain(name(11)), 22, y + 3, 119);
         this.pair(tr("war.defender"), Ui.plain(name(15)), 22, y + 24, 119);
         this.two(ROW_1, RED_BUTTON, tr("war.battles"), click(30), tip(30), RED_BUTTON, tr("war.events"), click(32), tip(32));
         this.one(ROW_2, BROWN_BUTTON, tr("war.chronicle"), click(40), tip(40));
         return;
      }

      // Batallas o sucesos: una lista en la página de la derecha.
      List<Row> rows = rowsOf(filled(9, 45));
      int subPer = 6;
      int subPages = Math.max(1, (rows.size() + subPer - 1) / subPer);
      this.subScroll = this.rows(rows, 17, -76, 129, subPer, this.subScroll, -1, null, NO_CLICK, true);
      if (rows.isEmpty()) {
         ui.center(tr("war.nothing"), 22, -40, 119, Ui.INK_FAINT, 0.85F);
      }

      Runnable subPrev = this.subScroll > 0 ? () -> this.subScroll-- : !blank(45) ? click(45) : null;
      Runnable subNext = this.subScroll < subPages - 1 ? () -> this.subScroll++ : !blank(53) ? click(53) : null;
      if (subPrev != null || subNext != null) {
         this.pager(17, 33, 129, (this.subScroll + 1) + " / " + subPages, subPrev, subNext);
      }

      this.one(ROW_2, BROWN_BUTTON, tr("back"), click(49), null);
   }

   // --- piezas de las páginas nuevas -----------------------------------------------------------------------

   /** Cambia de lista: se olvida lo elegido y se vuelve arriba. */
   private void list(String kind) {
      if (!kind.equals(this.listKind)) {
         this.listKind = kind;
         this.pick = -1;
         this.scroll = 0;
      }
   }

   /** Las líneas de una descripción hasta el primer hueco: los datos. */
   private float facts(int slot, float y) {
      for (String line : lore(slot)) {
         String text = Ui.plain(line).trim();
         if (text.isEmpty()) {
            break;
         }

         this.ui.text(text, 22, y, inkOf(line, Ui.INK), 0.9F, 1, 119, false, true);
         y += 11;
      }

      return y;
   }

   /** Las líneas que vienen después del primer hueco: la ayuda del botón, que dice qué se puede hacer con él. */
   private static List<String> help(int slot) {
      List<String> out = new ArrayList<>();
      boolean after = false;
      for (String line : lore(slot)) {
         String text = Ui.plain(line).trim();
         if (text.isEmpty()) {
            after = true;
         } else if (after) {
            out.add(text);
         }
      }

      return out;
   }

   private void nothing(String first, String second) {
      this.ui.center(first, 22, -40, 119, 0x5A2E0E, 1.0F);
      this.ui.paragraph(second, 28, -28, 107, 0x7A5A3A, 0.8F, true, 4);
   }

   private Row picked(List<Row> rows) {
      return this.pick < 0 || this.pick >= rows.size() ? null : rows.get(this.pick);
   }

   /** La lista de la izquierda con sus flechas si no cabe. */
   private void pickList(List<Row> rows, float y0, int per, String marker) {
      int pages = Math.max(1, (rows.size() + per - 1) / per);
      if (pages > 1) {
         per--;
         pages = Math.max(1, (rows.size() + per - 1) / per);
      }

      this.scroll = this.rows(rows, -147, y0, 132, per, this.scroll, this.pick, marker, index -> this.pick = index, false);
      if (pages > 1) {
         this.pager(-147, y0 + per * 18 - 1, 132, (this.scroll + 1) + " / " + pages, this.scroll > 0 ? () -> this.scroll-- : null,
            this.scroll < pages - 1 ? () -> this.scroll++ : null);
      }
   }

   // --- Correo: el buzón propio de {@code /mail}, que no es el de la nación --------------------------------------------------------------------------------------------

   /** Las flechas de las páginas del servidor, en el hueco que deja el botón del pie. */
   private void serverPager(int prev, int next) {
      Ui ui = this.ui;
      if (!blank(prev)) {
         boolean over = ui.hit(-78, 65, 18, 24, click(prev), tip(prev));
         ui.img(over ? "general/libro_flecha_izq_hover" : "general/libro_flecha_izq", -75, 67);
      }

      if (!blank(next)) {
         boolean over = ui.hit(-34, 65, 18, 24, click(next), tip(next));
         ui.img(over ? "general/libro_flecha_der_hover" : "general/libro_flecha_der", -31, 67);
      }
   }

   private void mail() {
      Ui ui = this.ui;
      this.list("correo");
      this.frames(false);
      List<Row> rows = rowsOf(filled(0, 45));
      this.pickList(rows, -103, 8, "territorio/libro_marcador_turquesa");
      if (rows.isEmpty()) {
         ui.center(tr("mail.none"), -147, -40, 132, Ui.INK_FAINT, 0.85F);
      }

      wide(ui, GREEN_BUTTON, -152, 67, 69, tr("mail.write"), click(49), tip(49));
      this.serverPager(48, 50);
      Row row = this.picked(rows);
      if (row == null) {
         this.nothing(tr("mail.pick.1"), tr("mail.pick.2"));
         return;
      }

      Book.heading(ui, row.name, 22, -97, 119, GREEN);
      float y = -76;
      int blanks = 0;
      for (String line : lore(row.slot)) {
         String text = Ui.plain(line).trim();
         if (text.isEmpty()) {
            blanks++;
            y += 3;
            continue;
         }

         // Tras el segundo hueco viene la ayuda del cofre, que aquí son los dos botones.
         if (blanks >= 2 || y > 22) {
            break;
         }

         y += ui.paragraph(text, 22, y, 119, inkOf(line, Ui.INK_SOFT), 0.75F, false, 3) + 2;
      }

      ui.center(tr("mail.chat"), 22, 34, 119, Ui.INK_FAINT, 0.7F);
      int slot = row.slot;
      this.two(ROW_2 - 6, GREEN_BUTTON, tr("mail.read"), click(slot), null, BROWN_BUTTON, tr("mail.reply"), () -> Ui.send("pantalla clic " + slot + " derecho"), null);
   }

   // --- Mercenarios ---------------------------------------------------------------------------------------

   private void mercenaries() {
      Ui ui = this.ui;
      boolean people = !is(49, Items.IRON_SWORD);
      this.list(people ? "mercenarios:gente" : "mercenarios");
      this.frames(false);
      List<Row> rows = rowsOf(filled(0, 45));
      if (people) {
         // Su gente, de ocho en ocho: la cabeza, el nombre y el rol que lleva.
         int pages = Math.max(1, (rows.size() + 7) / 8);
         this.scroll = this.rows(rows, -147, -103, 132, 8, this.scroll, -1, null, NO_CLICK, false);
         if (pages > 1) {
            this.pager(-96, 67, 98, (this.scroll + 1) + " / " + pages, this.scroll > 0 ? () -> this.scroll-- : null,
               this.scroll < pages - 1 ? () -> this.scroll++ : null);
         }
      } else {
         this.pickList(rows, -103, 8, "contratos/libro_marcador_granate");
      }

      if (rows.isEmpty()) {
         ui.center(tr("mercenaries.none"), -147, -40, 132, Ui.INK_FAINT, 0.85F);
      }

      if (!blank(45)) {
         wide(ui, BROWN_BUTTON, -152, 67, 69, tr("back"), click(45), null);
      }

      this.serverPager(48, 50);
      // Con una compañía abierta, su ficha es la casilla del pie; en la lista, la fila elegida.
      Row row = people ? null : this.picked(rows);
      int slot = people ? 49 : row == null ? -1 : row.slot;
      if (slot < 0) {
         this.nothing(tr("mercenaries.pick.1"), tr("mercenaries.pick.2"));
         return;
      }

      String title = Ui.plain(name(slot)).trim();
      Book.heading(ui, title.startsWith("⚔") ? title.substring(1).trim() : title, 22, -97, 119, WINE);
      // El estandarte es lo primero que se ve: de pie en su marco, y más grande al mirar a su gente.
      float bw = people ? 85 : 67;
      float bh = people ? 128 : 100;
      float bx = 9 + (145 - bw) / 2.0F;
      ui.nine("campamento/libro_marco_nexo", bx, -78, bw, bh, 8);
      String banner = Book.data(stack(slot), BANNER);
      if (banner != null) {
         Book.nexus(ui, banner, bx + 8, -72, bw - 16, bh - 12);
      } else {
         ui.item(stack(slot), bx + (bw - 40) / 2.0F, -78 + (bh - 40) / 2.0F, 40);
      }

      // Cuántos son, en grande; debajo, con quién están y lo que haya abierto con la nación.
      float y = -78 + bh + 4;
      boolean first = true;
      for (String line : lore(slot)) {
         String text = Ui.plain(line).trim();
         if (text.isEmpty()) {
            break;
         }

         ui.text(text, 22, y, first ? Ui.INK : inkOf(line, Ui.INK_SOFT), first ? 1.0F : 0.7F, 1, 119, false, true);
         y += first ? 11 : 8;
         first = false;
      }

      if (people) {
         return;
      }

      // Escribirles es una carta desde el correo de la nación: sin su permiso, el botón está apagado.
      if ("0".equals(Book.data(stack(49), "warmod_mercenarios_correo"))) {
         float h = Ui.h(BROWN_BUTTON);
         String label = tr("mercenaries.write");
         float scale = Math.min(0.85F, (43 - 6) / (float)Math.max(1, ui.font.width(label)));
         ui.nine(Ui.exists(BROWN_BUTTON + "_off") ? BROWN_BUTTON + "_off" : BROWN_BUTTON, 15, 57, 43, h, 4);
         ui.rect(15, 57, 43, h, 0x70D8C8A8);
         ui.text(label, 15, 57 + (h - 8 * scale) / 2, 0xB8B4AC, scale, 1, 43, false, false);
         if (ui.over(15, 57, 43, h)) {
            ui.setTip(List.of(tr("mercenaries.write"), tr("mercenaries.write.off")));
         }
      } else {
         wide(ui, BROWN_BUTTON, 15, 57, 43, tr("mercenaries.write"), () -> Ui.send("pantalla clic " + slot + " derecho"), null);
      }

      wide(ui, BROWN_BUTTON, 60, 57, 43, tr("mercenaries.members"), click(slot), null);
      // La tercera línea de ayuda solo está si se les puede ofrecer un contrato.
      if (help(slot).size() >= 3) {
         wide(ui, WINE_BUTTON, 105, 57, 43, tr("mercenaries.offer"), () -> Ui.send("pantalla clic " + slot + " shift"), null);
      }
   }

   // --- lo que aún no tiene página propia ---------------------------------------------------------------

   /** Las casillas del menú en una rejilla y, a la derecha, lo que dice la que tiene el ratón encima. */
   private void generic() {
      Ui ui = this.ui;
      this.frames(true);
      ui.center(Ui.plain(Book.menuTitle), -147, -101, 131, Ui.INK_SOFT, 0.85F);
      Book.separator(ui, -147, -89, 131);
      float cell = 14.5F;
      float gx = -147 + (131 - 9 * cell) / 2.0F;
      float gy = -76;
      boolean busy = this.dialogAction != null || this.askAction != null;
      for (int slot = 0; slot < 54; slot++) {
         float x = gx + slot % 9 * cell;
         float y = gy + slot / 9 * cell;
         boolean filled = !blank(slot);
         int at = slot;
         boolean over = filled && !busy && ui.hit(x, y, cell, cell,
            () -> Ui.send("pantalla clic " + at + (net.minecraft.client.gui.screens.Screen.hasShiftDown() ? " shift" : "")), null);
         ui.img(over ? "almacen/libro_casilla_hover" : "almacen/libro_casilla", x, y, cell, cell);
         if (filled) {
            ui.item(stack(slot), x + 0.75F, y + 0.75F, 13);
            if (over) {
               this.hoverSlot = slot;
            }
         }
      }

      if (this.hoverSlot < 0) {
         ui.center(tr("generic.hint.1"), 22, -40, 119, 0x5A2E0E, 1.0F);
         ui.paragraph(tr("generic.hint.2"), 22, -26, 119, 0x7A5A3A, 0.8F, true, 4);
         return;
      }

      String title = name(this.hoverSlot);
      Book.heading(ui, Ui.plain(title).trim(), 22, -97, 119, inkOf(title, Ui.INK));
      float y = -74;
      for (String line : lore(this.hoverSlot)) {
         String text = Ui.plain(line).trim();
         if (text.isEmpty()) {
            y += 5;
            continue;
         }

         if (y > 70) {
            break;
         }

         y += ui.paragraph(text, 22, y, 119, inkOf(line, Ui.INK_SOFT), 0.8F, true, 4) + 1;
      }
   }
}
