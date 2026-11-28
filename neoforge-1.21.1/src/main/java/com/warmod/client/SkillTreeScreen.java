package com.warmod.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.warmod.WarMod;
import com.warmod.classes.PlayerClass;
import com.warmod.skills.SkillClientState;
import com.warmod.skills.SkillNode;
import com.warmod.skills.SkillRules;
import com.warmod.skills.SkillStat;
import com.warmod.skills.SkillTree;
import com.warmod.skills.SkillTrees;
import com.warmod.skills.SkillUnlockPayload;
import com.warmod.skills.SkillEditPayload;
import com.warmod.skills.SkillUnlockTreePayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * La ventana de los árboles de habilidades, a pantalla completa sobre un cielo nocturno.
 *
 * <p>Tiene dos vistas. La de <b>árboles</b> enseña una tarjeta por clase: la propia se abre sin más y la
 * de otra clase se compra manteniendo pulsado ({@code skillOtherTreeCost} puntos). La del <b>árbol</b> es
 * el árbol en sí; se vuelve a la de árboles con el botón de arriba a la izquierda o con Retroceso.
 *
 * <p>Las habilidades van en <b>cuadrado</b> con su icono; los puntos de estadística son <b>puntos</b> pequeños
 * sin icono, y lo que dan lo dice su nombre. Lo importante y lo accesorio se distinguen sin leer nada.
 *
 * <p>El estilo sigue al de Skill Tree (RPG Series): casillas con bisel —oscuras si están lejos,
 * claras si se pueden comprar ya, doradas si se tienen—, líneas rectas y gruesas que se vuelven doradas por
 * el camino hecho, una línea roja entre opciones que se excluyen y el recuadro de texto morado de vanilla.
 * Sus texturas son de su autor, así que aquí no se usa ninguna: el cielo y las montañas son código.
 *
 * <p>Nada se compra con un clic: hay que mantener pulsado mientras se llena una barra que empieza deprisa
 * y frena al final. Evita gastar puntos sin querer y hace de confirmación sin ventanas de por medio.
 */
public final class SkillTreeScreen extends Screen {
   /** Distancia entre posiciones de la rejilla del JSON, en píxeles con el zoom a 1. */
   private static final int UNIT = 30;
   /** Cuadrado y grande: las habilidades de Epic Fight y las raíces de clase, que es lo que importa. */
   private static final int NODE_SKILL = 26;
   /**
    * Punto pequeño y sin icono: los puntos de estadística. Lo que dan lo dice su nombre («+1 Fuerza»), que se
    * lee al pasar el ratón, así que un icono dentro solo robaría sitio.
    */
   private static final int NODE_STAT = 8;
   /** Pasos de zoom: enteros y medios, para que los iconos de 16 px no se emborronen demasiado. */
   private static final float[] ZOOMS = {0.5F, 0.75F, 1.0F, 1.25F, 1.5F, 2.0F};
   private static final int DRAG_THRESHOLD = 3;
   private static final int TOOLTIP_WIDTH = 200;
   private static final int PANEL_WIDTH = 150;
   private static final int PANEL_TOP = 27;
   /** Rejilla del editor, en posiciones del árbol: un cuarto de casilla. */
   private static final double GRID = 0.25;
   /** A cuánto se pega a la fila o columna de otra casilla. */
   private static final double SNAP = 0.3;
   /** Las estadísticas que ofrece el panel del editor, en el orden del selector. */
   private static final String[] STAT_KEYS =
      {"fuerza", "destreza", "resistencia", "stamina", "vida", "regeneracion", "mana", "carisma", "poder:fire"};

   /** Lo que hay que mantener pulsado. Las compras que no tienen vuelta atrás piden algo más. */
   private static final long HOLD_MS = 900L;
   private static final long HOLD_WEIGHTY_MS = 1500L;
   /** Lo que tarda la barra en vaciarse al soltar antes de tiempo. */
   private static final long DRAIN_MS = 220L;

   private static final int CARD_WIDTH = 116;
   private static final int CARD_HEIGHT = 148;
   private static final int CARD_GAP = 26;

   // Las tres casillas: cuerpo, luz (arriba e izquierda) y sombra (abajo y derecha).
   private static final int[] LOCKED = {0xFF2F2F2F, 0xFF4A4A4A, 0xFF1B1B1B};
   private static final int[] AVAILABLE = {0xFFD6D6D6, 0xFFFFFFFF, 0xFF979797};
   private static final int[] UNLOCKED = {0xFFC99B2E, 0xFFF0C95A, 0xFF8A6618};

   private static final int LINE_LOCKED = 0xFF232323;
   private static final int LINE_AVAILABLE = 0xFF8C8C8C;
   private static final int LINE_UNLOCKED = 0xFFD8A536;
   private static final int LINE_EXCLUSIVE = 0xFFB8322A;
   private static final int GOLD = 0xFFE8B83A;

   private static final String NODE_KEY = "nodo:";
   private static final String TREE_KEY = "arbol:";

   /** Qué vista está abierta: null para la de árboles, o el id del árbol que se está viendo. */
   private String treeId;

   private float zoom = 1.0F;
   private double panX;
   private double panY;
   private String viewTree;
   private int fittedWidth = -1;
   private int fittedHeight = -1;
   private int boundsVersion = -1;
   private int minX;
   private int minY;
   private int maxX;
   private int maxY;

   private double pressX;
   private double pressY;
   private boolean pressed;
   private boolean dragged;

   /** La compra que se está manteniendo: {@code nodo:árbol/id} o {@code arbol:id}. Null si ninguna. */
   private String holdKey;
   private long holdStart;
   private long holdDuration;
   /** Lo que llevaba la barra al soltar, para vaciarla poco a poco en vez de hacerla desaparecer. */
   private String drainKey;
   private float drainFrom;
   private long drainStart;
   /** Compras ya pedidas al servidor, para no repetirlas mientras llega la respuesta. */
   private final Set<String> awaiting = new HashSet<>();
   private int awaitingVersion = -1;

   // --- editor ---
   /** Modo de edición: se arrastran las casillas, se enlazan y se crean. Solo para administradores. */
   private boolean editing;
   private SkillNode selected;
   private SkillNode dragging;
   private double dragDx;
   private double dragDy;
   /** Dónde caería la casilla que se arrastra, ya con el imán aplicado. */
   private double ghostX;
   private double ghostY;
   /** Con qué otra casilla ha quedado alineada, para pintar la guía. Null si con ninguna. */
   private SkillNode guideX;
   private SkillNode guideY;
   /** Casilla desde la que se está tirando un enlace con mayúsculas. */
   private SkillNode linking;
   /** «stat» o «skill» mientras se espera a que se elija de qué casilla cuelga lo nuevo. */
   private String pendingAdd;
   private int statIndex;
   private int statAmount = 1;
   private final Map<String, String> sent = new HashMap<>();
   private net.minecraft.client.gui.components.EditBox nameBox;
   private net.minecraft.client.gui.components.EditBox descriptionBox;
   private net.minecraft.client.gui.components.EditBox skillBox;
   private net.minecraft.client.gui.components.EditBox groupBox;
   /** Dónde va cada rótulo del panel. Lo llena {@link #buildPanel()} para que no se despegue de su casilla. */
   private final Map<String, Integer> panelRows = new LinkedHashMap<>();
   private int panelBottom;

   private final Map<String, ItemStack> icons = new HashMap<>();
   private final Map<String, Boolean> textures = new HashMap<>();
   private final Map<String, String> skillTextures = new HashMap<>();

   public SkillTreeScreen() {
      super(Component.translatable("warmod.skills.screen"));
      // Se abre directamente en el árbol de la propia clase; sin él, en la vista de árboles.
      this.treeId = SkillClientState.ownTree().map(SkillTree::id).orElse(null);
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   @Override
   protected void init() {
      // Al redimensionar se vuelve a encuadrar: el zoom que cabía antes puede no caber ahora.
      if (this.width != this.fittedWidth || this.height != this.fittedHeight) {
         this.fittedWidth = this.width;
         this.fittedHeight = this.height;
         this.viewTree = null;
      }

      this.buildWidgets();
   }

   private boolean mayEdit() {
      return this.minecraft != null && this.minecraft.player != null && this.minecraft.player.hasPermissions(2);
   }

   /** La barra de arriba y, si hay algo seleccionado, el panel de la derecha. */
   private void buildWidgets() {
      this.clearWidgets();
      this.nameBox = null;
      this.descriptionBox = null;
      this.skillBox = null;
      this.groupBox = null;
      this.panelRows.clear();
      if (!this.mayEdit() || this.currentTree().isEmpty()) {
         return;
      }

      int x = this.width - 8;
      Button mode = Button.builder(
         Component.translatable(this.editing ? "warmod.skills.editor.play" : "warmod.skills.editor.edit"),
         button -> {
            this.editing = !this.editing;
            this.selected = null;
            this.pendingAdd = null;
            this.buildWidgets();
         }
      ).bounds(x - 56, 6, 56, 16).build();
      this.addRenderableWidget(mode);
      if (!this.editing) {
         return;
      }

      x -= 60;
      for (Object[] entry : new Object[][] {
         {"warmod.skills.editor.add_stat", (Runnable)() -> this.pendingAdd = "stat"},
         {"warmod.skills.editor.add_skill", (Runnable)() -> this.pendingAdd = "skill"},
         {"warmod.skills.editor.save", (Runnable)() -> this.send("{\"op\":\"save\"}")},
         {"warmod.skills.editor.discard", (Runnable)() -> this.send("{\"op\":\"discard\"}")}
      }) {
         Runnable action = (Runnable)entry[1];
         Button button = Button.builder(Component.translatable((String)entry[0]), b -> action.run()).bounds(x - 60, 6, 60, 16).build();
         this.addRenderableWidget(button);
         x -= 64;
      }

      if (this.selected == null) {
         return;
      }

      this.buildPanel();
   }

   /**
    * El panel de la casilla elegida: nombre, descripción, coste, estadística, grupo, habilidad y borrar.
    *
    * <p>Las posiciones salen de un cursor que baja fila a fila y se guardan en {@link #panelRows}, que es lo
    * que luego lee el dibujo. Puestas a mano en los dos sitios acababan despegándose en cuanto se tocaba una.
    */
   private void buildPanel() {
      int px = this.width - PANEL_WIDTH - 6;
      int width = PANEL_WIDTH - 12;
      int y = PANEL_TOP + 5;

      this.panelRows.put("id", y);
      y += 10;
      y = this.row("name", y);
      this.nameBox = this.box(px + 6, y, width, 64, "warmod.skills.editor.name", this.selected.title());
      y += 18;

      y = this.row("description", y);
      this.descriptionBox = this.box(
         px + 6, y, width, 200, "warmod.skills.editor.description", this.selected.description()
      );
      y += 18;

      this.panelRows.put("cost", y + 4);
      this.addRenderableWidget(Button.builder(Component.literal("−"), b -> this.number("cost", this.selected.cost() - 1))
         .bounds(px + 6, y, 18, 16).build());
      this.addRenderableWidget(Button.builder(Component.literal("+"), b -> this.number("cost", this.selected.cost() + 1))
         .bounds(px + PANEL_WIDTH - 24, y, 18, 16).build());
      y += 18;

      // Una casilla de habilidad solo da la habilidad, así que ahí los mandos de estadística se apagan.
      boolean stats = SkillRules.givesStats(this.selected);
      y = this.row("stat", y);
      this.button(Component.literal("<"), b -> this.pickStat(-1), px + 6, y, stats);
      this.button(Component.literal(">"), b -> this.pickStat(1), px + PANEL_WIDTH - 24, y, stats);
      this.panelRows.put("statName", y + 4);
      y += 18;

      this.button(Component.literal("−"), b -> this.stat(this.statAmount - 1), px + 6, y, stats);
      this.button(Component.literal("+"), b -> this.stat(this.statAmount + 1), px + PANEL_WIDTH - 24, y, stats);
      this.panelRows.put("amount", y + 4);
      y += 18;

      y = this.row("exclusive", y);
      this.groupBox = this.box(
         px + 6, y, width, 32, "warmod.skills.editor.exclusive",
         this.selected.exclusive() == null ? "" : this.selected.exclusive()
      );
      y += 18;

      y = this.row("skill", y);
      this.skillBox = this.box(
         px + 6, y, width, 80, "warmod.skills.editor.skill",
         this.selected.epicFightSkill() == null ? "" : this.selected.epicFightSkill()
      );
      y += 18;

      this.addRenderableWidget(Button.builder(Component.translatable("warmod.skills.editor.delete"), b -> {
         this.send("{\"op\":\"remove\",\"tree\":" + quote(this.treeId) + ",\"node\":" + quote(this.selected.id()) + "}");
         this.selected = null;
         this.buildWidgets();
      }).bounds(px + 6, y, width, 16).build());
      this.panelBottom = y + 20;
   }

   private void button(Component text, Button.OnPress action, int x, int y, boolean enabled) {
      Button button = Button.builder(text, action).bounds(x, y, 18, 16).build();
      button.active = enabled;
      this.addRenderableWidget(button);
   }

   /** Apunta el rótulo de una fila y devuelve la altura a la que va su casilla, justo debajo. */
   private int row(String key, int y) {
      this.panelRows.put(key, y);
      return y + 9;
   }

   private net.minecraft.client.gui.components.EditBox box(int x, int y, int width, int max, String key, String value) {
      net.minecraft.client.gui.components.EditBox box = new net.minecraft.client.gui.components.EditBox(
         this.font, x, y, width, 16, Component.translatable(key)
      );
      box.setMaxLength(max);
      box.setValue(value == null ? "" : value);
      this.addRenderableWidget(box);
      return box;
   }

   // --- vista del árbol: encuadre ------------------------------------------------------------------

   private Optional<SkillTree> currentTree() {
      if (this.treeId == null) {
         return Optional.empty();
      }

      SkillTree tree = SkillTrees.all().get(this.treeId);
      // Si deja de tener acceso (le han reiniciado el árbol con la ventana abierta), vuelve a la lista.
      if (tree == null || !SkillClientState.hasAccess(tree)) {
         this.treeId = null;
         return Optional.empty();
      }

      return Optional.of(tree);
   }

   private void prepare(SkillTree tree) {
      if (this.boundsVersion != SkillClientState.version() || !tree.id().equals(this.viewTree)) {
         this.boundsVersion = SkillClientState.version();
         this.minX = Integer.MAX_VALUE;
         this.minY = Integer.MAX_VALUE;
         this.maxX = Integer.MIN_VALUE;
         this.maxY = Integer.MIN_VALUE;
         for (SkillNode node : tree.nodes().values()) {
            this.minX = Math.min(this.minX, worldX(node));
            this.minY = Math.min(this.minY, worldY(node));
            this.maxX = Math.max(this.maxX, worldX(node));
            this.maxY = Math.max(this.maxY, worldY(node));
         }
      }

      if (!tree.id().equals(this.viewTree)) {
         this.viewTree = tree.id();
         this.fit();
      }
   }

   /** Encuadra el árbol entero con el mayor zoom que quepa. */
   private void fit() {
      float wanted = Math.min(
         (this.width - 60.0F) / Math.max(1, this.maxX - this.minX + NODE_SKILL),
         (this.height - 90.0F) / Math.max(1, this.maxY - this.minY + NODE_SKILL)
      );
      this.zoom = ZOOMS[0];
      for (float step : ZOOMS) {
         if (step <= wanted && step <= 1.5F) {
            this.zoom = step;
         }
      }

      this.panX = -(this.minX + this.maxX) / 2.0 * this.zoom;
      this.panY = -(this.minY + this.maxY) / 2.0 * this.zoom;
   }

   /** No deja que el árbol se pierda de vista arrastrando. */
   private void clampPan() {
      double margin = 60.0;
      this.panX = Mth.clamp(this.panX, -(this.maxX + margin) * this.zoom, -(this.minX - margin) * this.zoom);
      this.panY = Mth.clamp(this.panY, -(this.maxY + margin) * this.zoom, -(this.minY - margin) * this.zoom);
   }

   private static int worldX(SkillNode node) {
      return Math.round(node.x() * UNIT);
   }

   private static int worldY(SkillNode node) {
      return Math.round(node.y() * UNIT);
   }

   private float screenX(SkillNode node) {
      // Mientras se arrastra, la casilla «está» donde va a caer: así sus líneas y su recuadro la siguen.
      double world = node == this.dragging ? this.ghostX * UNIT : worldX(node);
      return (float)(this.width / 2.0 + this.panX + world * this.zoom);
   }

   private float screenY(SkillNode node) {
      double world = node == this.dragging ? this.ghostY * UNIT : worldY(node);
      return (float)(this.height / 2.0 + 8.0 + this.panY + world * this.zoom);
   }

   /** De píxeles de pantalla a coordenadas del árbol. */
   private double worldFromScreenX(double x) {
      return (x - this.width / 2.0 - this.panX) / this.zoom / UNIT;
   }

   private double worldFromScreenY(double y) {
      return (y - this.height / 2.0 - 8.0 - this.panY) / this.zoom / UNIT;
   }

   /**
    * ¿Va en círculo? Lo son los nodos que solo suben estadísticas; las habilidades —las de Epic Fight y las
    * raíces que da la clase— van en cuadrado y más grandes, para que se vea de un vistazo qué es importante.
    *
    * <p>La forma se deduce de lo que hace el nodo, así que una rama nueva de estadísticas sale redonda sola.
    * El JSON puede forzarla con {@code "shape": "square"} o {@code "circle"}.
    */
   private static boolean isCircle(SkillNode node) {
      return switch (node.shape()) {
         case CIRCLE -> true;
         case SQUARE -> false;
         case AUTO -> !node.root() && node.epicFightSkill() == null && !node.stats().isEmpty();
      };
   }

   private static int size(SkillNode node) {
      return isCircle(node) ? NODE_STAT : NODE_SKILL;
   }

   // --- pintado -------------------------------------------------------------------------------------

   @Override
   public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      if (this.awaitingVersion != SkillClientState.version()) {
         this.awaiting.clear();
      }

      Optional<SkillTree> tree = this.currentTree();
      tree.ifPresent(this::prepare);
      if (tree.isPresent()) {
         this.clampPan();
      }

      this.renderBackground(graphics, mouseX, mouseY, partialTick);
      this.tickHold(mouseX, mouseY);

      if (tree.isPresent()) {
         this.renderTree(graphics, tree.get(), mouseX, mouseY);
         if (this.editing) {
            this.renderEditor(graphics, tree.get(), mouseX, mouseY);
         }
      } else {
         this.renderSelection(graphics, mouseX, mouseY);
      }

      // Los botones y las casillas de texto van los últimos. El árbol se pinta a pantalla completa, así que
      // con el orden de Screen (fondo, widgets) quedaban debajo de él: se veían tapados y parecían rotos.
      this.syncBoxes();
      for (net.minecraft.client.gui.components.Renderable widget : this.renderables) {
         widget.render(graphics, mouseX, mouseY, partialTick);
      }
   }

   /** Lo del modo edición: la casilla elegida, el enlace que se está tirando y el panel. */
   private void renderEditor(GuiGraphics graphics, SkillTree tree, int mouseX, int mouseY) {
      // Lo seleccionado se vuelve a buscar por id: tras cada cambio el árbol se rehace entero.
      if (this.selected != null) {
         SkillNode fresh = tree.nodes().get(this.selected.id());
         if (fresh == null) {
            this.selected = null;
            this.buildWidgets();
         } else if (fresh != this.selected) {
            this.selected = fresh;
            this.statAmount = fresh.stats().getOrDefault(STAT_KEYS[this.statIndex], this.statAmount);
         }
      }

      if (this.selected != null) {
         int half = size(this.selected) / 2 + 3;
         int x = Math.round(this.screenX(this.selected));
         int y = Math.round(this.screenY(this.selected));
         int reach = Math.round(half * this.zoom);
         graphics.fill(x - reach, y - reach, x + reach, y - reach + 1, 0xFFE8B83A);
         graphics.fill(x - reach, y + reach - 1, x + reach, y + reach, 0xFFE8B83A);
         graphics.fill(x - reach, y - reach, x - reach + 1, y + reach, 0xFFE8B83A);
         graphics.fill(x + reach - 1, y - reach, x + reach, y + reach, 0xFFE8B83A);
      }

      if (this.dragging != null) {
         this.renderGuides(graphics, mouseX, mouseY);
      }

      if (this.linking != null) {
         this.line(graphics, this.screenX(this.linking), this.screenY(this.linking), mouseX, mouseY, 2.0F, 0xFFE8B83A);
         graphics.flush();
      }

      centered(graphics, Component.translatable("warmod.skills.editor.hint"), this.width / 2, this.height - 26, 0xFFE8B83A);
      if (this.pendingAdd != null) {
         centered(graphics, Component.translatable("warmod.skills.editor.pick_parent"), this.width / 2, this.height - 38, 0xFFFFFFFF);
      }

      if (this.selected == null) {
         return;
      }

      int px = this.width - PANEL_WIDTH - 6;
      graphics.fill(px - 1, PANEL_TOP, this.width - 5, this.panelBottom + 1, 0xFF000000);
      graphics.fill(px, PANEL_TOP + 1, this.width - 6, this.panelBottom, 0xE0121824);
      this.label(graphics, "id", Component.literal(this.selected.id()), px + 6, 0xFF8793A6);
      this.label(graphics, "name", Component.translatable("warmod.skills.editor.name"), px + 6, 0xFFFFFFFF);
      this.label(graphics, "description", Component.translatable("warmod.skills.editor.description"), px + 6, 0xFFFFFFFF);
      this.label(graphics, "cost", Component.translatable("warmod.skills.editor.cost", this.selected.cost()), px + 28, 0xFFE8B83A);
      boolean stats = SkillRules.givesStats(this.selected);
      this.label(graphics, "stat", Component.translatable("warmod.skills.editor.stat"), px + 6, stats ? 0xFFFFFFFF : 0xFF5A6474);
      this.label(graphics, "statName", Component.literal(STAT_KEYS[this.statIndex]), px + 28, stats ? 0xFF7BE08A : 0xFF5A6474);
      this.label(graphics, "amount", Component.translatable("warmod.skills.editor.amount", this.statAmount), px + 28, stats ? 0xFFE8B83A : 0xFF5A6474);
      this.label(graphics, "exclusive", Component.translatable("warmod.skills.editor.exclusive"), px + 6, 0xFFFFFFFF);
      this.label(graphics, "skill", Component.translatable("warmod.skills.editor.skill"), px + 6, 0xFFFFFFFF);
   }

   private void label(GuiGraphics graphics, String key, Component text, int x, int colour) {
      Integer y = this.panelRows.get(key);
      if (y != null) {
         graphics.drawString(this.font, text, x, y, colour, false);
      }
   }

   /**
    * Lo que se ve mientras se arrastra: la rejilla por debajo, las guías de alineación con las casillas con
    * las que ha quedado a escuadra, la silueta de dónde caerá y sus coordenadas.
    */
   private void renderGuides(GuiGraphics graphics, int mouseX, int mouseY) {
      int x = Math.round(this.screenX(this.dragging));
      int y = Math.round(this.screenY(this.dragging));

      // Rejilla suave alrededor del cursor, para ver a qué se está pegando.
      int step = Math.max(2, (int)Math.round(GRID * UNIT * this.zoom));
      int originX = Math.round((float)(this.width / 2.0 + this.panX));
      int originY = Math.round((float)(this.height / 2.0 + 8.0 + this.panY));
      for (int i = -6; i <= 6; i++) {
         int gx = originX + Math.floorDiv(x - originX, step) * step + i * step;
         int gy = originY + Math.floorDiv(y - originY, step) * step + i * step;
         graphics.fill(gx, y - 6 * step, gx + 1, y + 6 * step, 0x18FFFFFF);
         graphics.fill(x - 6 * step, gy, x + 6 * step, gy + 1, 0x18FFFFFF);
      }

      // Guías: la línea entera de la columna o la fila con la que ha quedado alineada.
      if (this.guideX != null) {
         graphics.fill(x - 1, 0, x, this.height, 0x60E8B83A);
         this.markGuide(graphics, this.guideX);
      }

      if (this.guideY != null) {
         graphics.fill(0, y - 1, this.width, y, 0x60E8B83A);
         this.markGuide(graphics, this.guideY);
      }

      // Silueta de destino, por si la casilla queda tapada por el cursor.
      int half = Math.round(size(this.dragging) / 2.0F * this.zoom) + 2;
      graphics.fill(x - half, y - half, x + half, y - half + 1, 0xFFE8B83A);
      graphics.fill(x - half, y + half - 1, x + half, y + half, 0xFFE8B83A);
      graphics.fill(x - half, y - half, x - half + 1, y + half, 0xFFE8B83A);
      graphics.fill(x + half - 1, y - half, x + half, y + half, 0xFFE8B83A);

      String label = number(this.ghostX) + " , " + number(this.ghostY)
         + (this.guideX != null || this.guideY != null ? "  ⇱" : "");
      graphics.drawString(this.font, label, mouseX + 10, mouseY - 14, 0xFFE8B83A);
   }

   /** Un aro en la casilla con la que se ha alineado, para saber cuál es. */
   private void markGuide(GuiGraphics graphics, SkillNode node) {
      int x = Math.round(this.screenX(node));
      int y = Math.round(this.screenY(node));
      int half = Math.round(size(node) / 2.0F * this.zoom) + 3;
      graphics.fill(x - half, y - half, x + half, y - half + 1, 0xC0E8B83A);
      graphics.fill(x - half, y + half - 1, x + half, y + half, 0xC0E8B83A);
      graphics.fill(x - half, y - half, x - half + 1, y + half, 0xC0E8B83A);
      graphics.fill(x + half - 1, y - half, x + half, y + half, 0xC0E8B83A);
   }

   private void centered(GuiGraphics graphics, Component text, int x, int y, int color) {
      graphics.drawCenteredString(this.font, text, x, y, color);
   }

   @Override
   public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      String custom = this.currentTree().map(SkillTree::background).orElse(null);
      if (this.hasTexture(custom)) {
         graphics.blit(ResourceLocation.parse(custom), 0, 0, 0.0F, 0.0F, this.width, this.height, this.width, this.height);
         graphics.fill(0, 0, this.width, this.height, 0x50000000);
         return;
      }

      this.renderSky(graphics);
   }

   /**
    * Un cielo de noche con estrellas que titilan y tres filas de montañas. Las capas se desplazan menos
    * que el árbol al arrastrar, que es lo que le da profundidad sin pesar nada.
    */
   private void renderSky(GuiGraphics graphics) {
      int w = this.width;
      int h = this.height;
      graphics.fillGradient(0, 0, w, h, 0xFF0B111C, 0xFF24324A);

      // Una franja de niebla clara cruzando el cielo, como una vía láctea tenue.
      int bandTop = (int)(h * 0.18);
      int bandMid = (int)(h * 0.32);
      int bandBottom = (int)(h * 0.46);
      graphics.fillGradient(0, bandTop, w, bandMid, 0x00A8B8E0, 0x169AAEDC);
      graphics.fillGradient(0, bandMid, w, bandBottom, 0x169AAEDC, 0x00A8B8E0);

      double time = System.currentTimeMillis() / 1000.0;
      int span = w + 200;
      int skyHeight = Math.max(1, (int)(h * 0.8));
      for (int i = 0; i < 240; i++) {
         long seed = i * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L;
         double fx = ((seed >>> 11) & 0xFFFF) / 65536.0;
         double fy = ((seed >>> 29) & 0xFFFF) / 65536.0;
         double phase = ((seed >>> 45) & 0xFFF) / 4096.0 * Math.PI * 2.0;
         int x = Math.floorMod((int)(fx * span + this.panX * 0.08), span) - 100;
         int y = Math.floorMod((int)(fy * skyHeight + this.panY * 0.08), skyHeight);
         int alpha = (int)(90 + 165 * Math.abs(Math.sin(time * (0.4 + fx) + phase)));
         int starSize = i % 11 == 0 ? 2 : 1;
         graphics.fill(x, y, x + starSize, y + starSize, alpha << 24 | 0xDCE6FF);
      }

      this.renderMountains(graphics, 0.62, 0.13, 0.15, 1.7, 0xFF1B2536);
      this.renderMountains(graphics, 0.74, 0.10, 0.28, 4.2, 0xFF131A27);
      this.renderMountains(graphics, 0.87, 0.05, 0.45, 8.9, 0xFF0C111A);

      // Viñeta arriba y abajo para que el centro destaque.
      graphics.fillGradient(0, 0, w, h / 5, 0x70000000, 0x00000000);
      graphics.fillGradient(0, h - h / 4, w, h, 0x00000000, 0x80000000);
   }

   private void renderMountains(GuiGraphics graphics, double base, double amplitude, double parallax, double seed, int color) {
      // Columnas de 3 px y alturas redondeadas a 3 px: bordes escalonados, a juego con el pixel art.
      int step = 3;
      for (int x = 0; x < this.width; x += step) {
         double world = x - this.panX * parallax;
         double shape = 0.55 * Math.sin(world * 0.0045 + seed)
            + 0.30 * Math.sin(world * 0.013 + seed * 2.1)
            + 0.15 * Math.sin(world * 0.037 + seed * 3.7);
         int top = (int)(this.height * base - this.height * amplitude * shape + this.panY * parallax * 0.3);
         top = top / step * step;
         graphics.fill(x, Math.max(0, top), x + step, this.height, color);
      }
   }

   // --- vista de árboles ----------------------------------------------------------------------------

   private List<SkillTree> selectableTrees() {
      return new ArrayList<>(SkillTrees.all().values());
   }

   private int cardX(int index, int count) {
      int total = count * CARD_WIDTH + (count - 1) * CARD_GAP;
      return this.width / 2 - total / 2 + index * (CARD_WIDTH + CARD_GAP);
   }

   private int cardY() {
      return this.height / 2 - CARD_HEIGHT / 2 + 12;
   }

   private SkillTree hoveredCard(double mouseX, double mouseY) {
      List<SkillTree> trees = this.selectableTrees();
      for (int i = 0; i < trees.size(); i++) {
         int x = this.cardX(i, trees.size());
         int y = this.cardY();
         if (mouseX >= x && mouseX < x + CARD_WIDTH && mouseY >= y && mouseY < y + CARD_HEIGHT) {
            return trees.get(i);
         }
      }

      return null;
   }

   private SkillRules.TreeCheck treeCheck(SkillTree tree) {
      if (SkillClientState.classId() == null) {
         return SkillRules.TreeCheck.NO_CLASS;
      }

      if (SkillClientState.hasAccess(tree)) {
         return SkillRules.TreeCheck.ALREADY_UNLOCKED;
      }

      return SkillClientState.points() < SkillClientState.treeCost() ? SkillRules.TreeCheck.NOT_ENOUGH_POINTS : SkillRules.TreeCheck.OK;
   }

   private void renderSelection(GuiGraphics graphics, int mouseX, int mouseY) {
      int center = this.width / 2;
      graphics.drawCenteredString(this.font, Component.translatable("warmod.skills.select.title").withStyle(ChatFormatting.BOLD), center, 8, 0xFFFFFFFF);
      SkillTree hovered = this.hoveredCard(mouseX, mouseY);
      boolean overPoints = this.renderPoints(graphics, mouseX, mouseY, hovered == null);

      List<SkillTree> trees = this.selectableTrees();
      if (trees.isEmpty()) {
         graphics.drawCenteredString(this.font, Component.translatable("warmod.skills.no_tree"), center, this.height / 2 - 4, 0xFFFFFFFF);
         return;
      }

      for (int i = 0; i < trees.size(); i++) {
         this.renderCard(graphics, trees.get(i), this.cardX(i, trees.size()), this.cardY(), trees.get(i) == hovered);
      }

      graphics.drawCenteredString(this.font, Component.translatable("warmod.skills.select.hint"), center, this.height - 14, 0xFF8793A6);

      if (hovered == null || overPoints || SkillClientState.hasAccess(hovered) || this.holdKey != null) {
         return;
      }

      // Lo que se lleva al comprarlo: la raíz y lo que da.
      List<FormattedCharSequence> lines = new ArrayList<>();
      for (SkillNode node : hovered.nodes().values()) {
         if (node.root()) {
            lines.add(Component.literal(node.title()).withStyle(ChatFormatting.WHITE).getVisualOrderText());
            lines.addAll(this.font.split(Component.literal(node.description()).withStyle(ChatFormatting.GRAY), TOOLTIP_WIDTH));
         }
      }

      if (!lines.isEmpty()) {
         graphics.renderTooltip(this.font, lines, mouseX, mouseY);
      }
   }

   private void renderCard(GuiGraphics graphics, SkillTree tree, int x, int y, boolean hovered) {
      SkillRules.TreeCheck check = this.treeCheck(tree);
      boolean own = tree.classId().equals(SkillClientState.classId());
      boolean access = SkillClientState.hasAccess(tree);
      int border = own ? UNLOCKED[0] : access ? 0xFFD6D6D6 : check == SkillRules.TreeCheck.OK ? 0xFF8C8C8C : 0xFF3A3A3A;

      if (hovered) {
         graphics.fill(x - 2, y - 1, x + CARD_WIDTH + 2, y + CARD_HEIGHT + 1, 0xFFFFFFFF);
         graphics.fill(x - 1, y - 2, x + CARD_WIDTH + 1, y + CARD_HEIGHT + 2, 0xFFFFFFFF);
      }

      // El mismo bisel que las casillas del árbol, en grande y con el fondo translúcido.
      graphics.fill(x - 1, y, x + CARD_WIDTH + 1, y + CARD_HEIGHT, 0xFF000000);
      graphics.fill(x, y - 1, x + CARD_WIDTH, y + CARD_HEIGHT + 1, 0xFF000000);
      graphics.fill(x, y, x + CARD_WIDTH, y + CARD_HEIGHT, border);
      graphics.fill(x + 2, y + 2, x + CARD_WIDTH - 2, y + CARD_HEIGHT - 2, 0xE0121824);
      graphics.fillGradient(x + 2, y + 2, x + CARD_WIDTH - 2, y + 60, (border & 0x00FFFFFF) | 0x40000000, 0x00000000);

      // Icono grande: el del árbol a triple tamaño.
      graphics.pose().pushPose();
      graphics.pose().translate(x + CARD_WIDTH / 2.0F - 24.0F, y + 18.0F, 0.0F);
      graphics.pose().scale(3.0F, 3.0F, 1.0F);
      graphics.renderFakeItem(this.icon(tree.icon()), 0, 0);
      graphics.pose().popPose();
      if (!access) {
         graphics.pose().pushPose();
         graphics.pose().translate(0.0F, 0.0F, 250.0F);
         graphics.fill(x + CARD_WIDTH / 2 - 26, y + 16, x + CARD_WIDTH / 2 + 26, y + 68, 0x90000000);
         graphics.pose().popPose();
      }

      int center = x + CARD_WIDTH / 2;
      String name = PlayerClass.byId(tree.classId()).map(PlayerClass::plainLabel).orElse(tree.title());
      graphics.drawCenteredString(this.font, Component.literal(name).withStyle(ChatFormatting.BOLD), center, y + 80, 0xFFFFFFFF);

      Component status;
      int statusColor;
      if (own) {
         status = Component.translatable("warmod.skills.select.own");
         statusColor = GOLD;
      } else if (access) {
         status = Component.translatable("warmod.skills.select.bought");
         statusColor = 0xFF7BE08A;
      } else if (check == SkillRules.TreeCheck.NO_CLASS) {
         status = Component.translatable("warmod.skills.select.no_class");
         statusColor = 0xFF9A9A9A;
      } else {
         status = Component.translatable("warmod.skills.select.locked", SkillClientState.treeCost());
         statusColor = check == SkillRules.TreeCheck.OK ? 0xFFFFFFFF : 0xFFE05A4E;
      }

      graphics.drawCenteredString(this.font, status, center, y + 96, statusColor);
      if (access) {
         int count = SkillClientState.unlocked(tree.id()).size();
         graphics.drawCenteredString(this.font, Component.translatable("warmod.skills.select.progress", count), center, y + 110, 0xFF8793A6);
      }

      this.renderHoldFill(graphics, TREE_KEY + tree.id(), x + 2, y + 2, x + CARD_WIDTH - 2, y + CARD_HEIGHT - 2);
   }

   // --- vista del árbol -----------------------------------------------------------------------------

   private void renderTree(GuiGraphics graphics, SkillTree tree, int mouseX, int mouseY) {
      Set<String> unlocked = SkillClientState.unlocked(tree.id());
      int points = SkillClientState.points();
      SkillNode hovered = this.hoveredNode(tree, mouseX, mouseY);

      this.renderLinks(graphics, tree, unlocked);
      for (SkillNode node : tree.nodes().values()) {
         this.renderNode(graphics, tree, unlocked, points, node, node == hovered);
      }

      int center = this.width / 2;
      graphics.drawCenteredString(this.font, Component.literal(tree.title()).withStyle(ChatFormatting.BOLD), center, 8, 0xFFFFFFFF);
      boolean overPoints = this.renderPoints(graphics, mouseX, mouseY, hovered == null);
      this.renderBackButton(graphics, mouseX, mouseY);
      graphics.drawCenteredString(this.font, Component.translatable("warmod.skills.hint"), center, this.height - 14, 0xFF8793A6);

      // Mientras se arrastra o se enlaza, el recuadro de texto solo taparía las guías.
      if (hovered != null && !overPoints && this.dragging == null && this.linking == null) {
         graphics.renderTooltip(this.font, this.tooltip(tree, unlocked, points, hovered), mouseX, mouseY);
      }
   }

   /** Los puntos libres bajo el título; al pasar el ratón, las estadísticas. @return si el ratón está encima. */
   private boolean renderPoints(GuiGraphics graphics, int mouseX, int mouseY, boolean allowTooltip) {
      int center = this.width / 2;
      Component points = Component.translatable("warmod.skills.points", SkillClientState.points());
      int pointsWidth = this.font.width(points);
      int pointsY = 20;
      graphics.drawCenteredString(this.font, points, center, pointsY, SkillClientState.points() > 0 ? GOLD : 0xFF9A9A9A);

      boolean over = mouseX >= center - pointsWidth / 2 && mouseX <= center + pointsWidth / 2 && mouseY >= pointsY - 1 && mouseY <= pointsY + 9;
      if (allowTooltip && over) {
         graphics.renderComponentTooltip(this.font, this.statsSummary(), mouseX, mouseY);
      }

      return over;
   }

   private boolean overBackButton(double mouseX, double mouseY) {
      int width = this.font.width(Component.translatable("warmod.skills.back")) + 12;
      return this.treeId != null && mouseX >= 8 && mouseX < 8 + width && mouseY >= 6 && mouseY < 22;
   }

   private void renderBackButton(GuiGraphics graphics, int mouseX, int mouseY) {
      Component label = Component.translatable("warmod.skills.back");
      int width = this.font.width(label) + 12;
      boolean hovered = this.overBackButton(mouseX, mouseY);
      int[] palette = hovered ? AVAILABLE : LOCKED;
      graphics.fill(7, 6, 9 + width, 22, 0xFF000000);
      graphics.fill(8, 5, 8 + width, 23, 0xFF000000);
      graphics.fill(8, 6, 8 + width, 22, palette[0]);
      graphics.fill(8, 6, 8 + width, 7, palette[1]);
      graphics.fill(8, 21, 8 + width, 22, palette[2]);
      graphics.drawString(this.font, label, 14, 10, hovered ? 0xFF1A1A1A : 0xFFFFFFFF, !hovered);
   }

   private void renderLinks(GuiGraphics graphics, SkillTree tree, Set<String> unlocked) {
      float width = Math.max(2.0F, 3.0F * this.zoom);
      // Por capas, de lo apagado a lo encendido, para que lo dorado nunca quede tapado por lo gris.
      for (int layer = 0; layer < 3; layer++) {
         for (SkillNode child : tree.nodes().values()) {
            for (String parentId : child.requires()) {
               SkillNode parent = tree.nodes().get(parentId);
               if (parent == null) {
                  continue;
               }

               boolean parentOn = SkillRules.isUnlocked(parent, unlocked);
               // De una opción descartada (la esquiva que no se eligió) ya no sale ningún camino: sus líneas
               // solo cruzarían por encima de las de la elegida.
               if (!parentOn && SkillRules.exclusiveTaken(tree, unlocked, parent)) {
                  continue;
               }

               boolean childOn = SkillRules.isUnlocked(child, unlocked);
               int wanted = parentOn && childOn ? 2 : parentOn && !SkillRules.exclusiveTaken(tree, unlocked, child) ? 1 : 0;
               if (wanted != layer) {
                  continue;
               }

               int color = layer == 2 ? LINE_UNLOCKED : layer == 1 ? LINE_AVAILABLE : LINE_LOCKED;
               this.line(graphics, this.screenX(parent), this.screenY(parent), this.screenX(child), this.screenY(child), width, color);
            }
         }
      }

      // Las opciones que se excluyen, unidas en rojo: se ve de un vistazo que hay que elegir.
      List<SkillNode> nodes = new ArrayList<>(tree.nodes().values());
      for (int i = 0; i < nodes.size(); i++) {
         SkillNode a = nodes.get(i);
         if (a.exclusive() == null) {
            continue;
         }

         for (int j = i + 1; j < nodes.size(); j++) {
            SkillNode b = nodes.get(j);
            if (a.exclusive().equals(b.exclusive())) {
               this.line(graphics, this.screenX(a), this.screenY(a), this.screenX(b), this.screenY(b), width, LINE_EXCLUSIVE);
            }
         }
      }

      graphics.flush();
   }

   /** Una línea gruesa en cualquier ángulo. GuiGraphics solo sabe hacerlas horizontales y verticales. */
   private void line(GuiGraphics graphics, float x1, float y1, float x2, float y2, float width, int color) {
      float dx = x2 - x1;
      float dy = y2 - y1;
      float length = Mth.sqrt(dx * dx + dy * dy);
      if (length < 0.5F) {
         return;
      }

      float nx = -dy / length * width / 2.0F;
      float ny = dx / length * width / 2.0F;
      Matrix4f pose = graphics.pose().last().pose();
      VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
      // Las dos caras: así da igual hacia dónde vaya la línea y si el tipo de render descarta una.
      buffer.addVertex(pose, x1 + nx, y1 + ny, 0.0F).setColor(color);
      buffer.addVertex(pose, x1 - nx, y1 - ny, 0.0F).setColor(color);
      buffer.addVertex(pose, x2 - nx, y2 - ny, 0.0F).setColor(color);
      buffer.addVertex(pose, x2 + nx, y2 + ny, 0.0F).setColor(color);
      buffer.addVertex(pose, x2 + nx, y2 + ny, 0.0F).setColor(color);
      buffer.addVertex(pose, x2 - nx, y2 - ny, 0.0F).setColor(color);
      buffer.addVertex(pose, x1 - nx, y1 - ny, 0.0F).setColor(color);
      buffer.addVertex(pose, x1 + nx, y1 + ny, 0.0F).setColor(color);
   }

   private void renderNode(GuiGraphics graphics, SkillTree tree, Set<String> unlocked, int points, SkillNode node, boolean hovered) {
      float sx = this.screenX(node);
      float sy = this.screenY(node);
      float reach = size(node) * this.zoom;
      if (sx + reach < 0 || sy + reach < 0 || sx - reach > this.width || sy - reach > this.height) {
         return;
      }

      boolean isUnlocked = SkillRules.isUnlocked(node, unlocked);
      SkillRules.Check check = SkillRules.check(tree, unlocked, node.id(), points);
      boolean available = check == SkillRules.Check.OK;
      int[] palette = isUnlocked ? UNLOCKED : available ? AVAILABLE : LOCKED;
      int body = palette[0];
      if (available) {
         // Lo que se puede comprar ya respira despacio entre gris claro y blanco.
         float pulse = 0.5F + 0.5F * Mth.sin((System.currentTimeMillis() % 1800L) / 1800.0F * Mth.TWO_PI);
         int shade = Mth.floor(0xC8 + (0xF0 - 0xC8) * pulse);
         body = 0xFF000000 | shade << 16 | shade << 8 | shade;
      }

      boolean circle = isCircle(node);
      int half = size(node) / 2;
      graphics.pose().pushPose();
      graphics.pose().translate(sx, sy, 0.0F);
      graphics.pose().scale(this.zoom, this.zoom, 1.0F);

      if (circle) {
         if (hovered) {
            disc(graphics, half + 1, 0xFFFFFFFF);
         }

         disc(graphics, half, 0xFF000000);
         disc(graphics, half - 1, body);
         discBevel(graphics, half - 1, palette[1], palette[2]);
      } else {
         if (hovered) {
            graphics.fill(-half - 2, -half - 1, half + 2, half + 1, 0xFFFFFFFF);
            graphics.fill(-half - 1, -half - 2, half + 1, half + 2, 0xFFFFFFFF);
         }

         // Contorno negro con las esquinas recortadas, y dentro el bisel de luz y sombra.
         graphics.fill(-half - 1, -half, half + 1, half, 0xFF000000);
         graphics.fill(-half, -half - 1, half, half + 1, 0xFF000000);
         graphics.fill(-half, -half, half, half, body);
         graphics.fill(-half, -half, half, -half + 1, palette[1]);
         graphics.fill(-half, -half, -half + 1, half, palette[1]);
         graphics.fill(-half, half - 1, half, half, palette[2]);
         graphics.fill(half - 1, -half, half, half, palette[2]);
      }

      if (!circle) {
         this.renderIcon(graphics, node, -8, -8);
      }

      if (check == SkillRules.Check.EXCLUSIVE_TAKEN) {
         graphics.pose().translate(0.0F, 0.0F, 250.0F);
         this.shape(graphics, circle, half - 1, 1.0F, 0xB0141414);
      }

      this.renderHoldFill(graphics, nodeKey(tree, node), circle, half - 1);
      graphics.pose().popPose();
   }

   /** Un disco pixelado, una fila de relleno por línea: es como se dibuja un círculo a esta escala. */
   private static void disc(GuiGraphics graphics, int radius, int color) {
      for (int y = -radius; y <= radius; y++) {
         int dx = span(radius, y);
         graphics.fill(-dx, y, dx + 1, y + 1, color);
      }
   }

   /** El mismo bisel que en los cuadrados: luz arriba a la izquierda, sombra abajo a la derecha. */
   private static void discBevel(GuiGraphics graphics, int radius, int light, int shadow) {
      for (int y = -radius; y <= radius; y++) {
         int dx = span(radius, y);
         if (y <= 0) {
            graphics.fill(-dx, y, -dx + 1, y + 1, light);
            if (y == -radius) {
               graphics.fill(-dx, y, dx + 1, y + 1, light);
            }
         }

         if (y >= 0) {
            graphics.fill(dx, y, dx + 1, y + 1, shadow);
            if (y == radius) {
               graphics.fill(-dx, y, dx + 1, y + 1, shadow);
            }
         }
      }
   }

   /**
    * Media anchura de la fila {@code y} de un disco de radio {@code radius}.
    *
    * <p>El radio va con medio píxel de más a propósito: con el radio justo, la fila de arriba y la de abajo
    * salen de un solo píxel y el círculo queda en punta.
    */
   private static int span(int radius, int y) {
      double reach = radius + 0.5;
      return (int)Math.floor(Math.sqrt(Math.max(0.0, reach * reach - y * y)));
   }

   /** Rellena la casilla entera —círculo o cuadrado— hasta la fracción {@code fill} de su ancho. */
   private void shape(GuiGraphics graphics, boolean circle, int radius, float fill, int color) {
      int left = -radius;
      int limit = left + Math.max(1, Math.round((radius * 2 + 1) * fill));
      if (!circle) {
         graphics.fill(left, left, Math.min(limit, radius + 1), radius + 1, color);
         return;
      }

      for (int y = -radius; y <= radius; y++) {
         int dx = span(radius, y);
         int end = Math.min(dx + 1, limit);
         if (end > -dx) {
            graphics.fill(-dx, y, end, y + 1, color);
         }
      }
   }

   /**
    * La textura de la casilla: la que diga el JSON y, si no dice ninguna, la de la propia habilidad de Epic
    * Fight. Así una habilidad puesta desde el editor sale con su icono sin tener que escribir la ruta.
    */
   private String textureOf(SkillNode node) {
      if (node.texture() != null) {
         return node.texture();
      }

      if (node.epicFightSkill() == null || !WarMod.epicFightLoaded) {
         return null;
      }

      return this.skillTextures.computeIfAbsent(node.epicFightSkill(), com.warmod.compat.EpicFightCompat::skillTexture);
   }

   private void renderIcon(GuiGraphics graphics, SkillNode node, int x, int y) {
      String texture = this.textureOf(node);
      if (this.hasTexture(texture)) {
         // Las texturas de habilidad de Epic Fight son de 32×32: se dibujan a 16.
         graphics.blit(ResourceLocation.parse(texture), x, y, 16, 16, 0.0F, 0.0F, 32, 32, 32, 32);
      } else {
         graphics.renderFakeItem(this.icon(node.icon()), x, y);
      }
   }

   /** Lo que se ve al pasar el ratón por los puntos: las estadísticas sumadas de todos sus árboles. */
   private List<Component> statsSummary() {
      List<Component> lines = new ArrayList<>();
      lines.add(Component.translatable("warmod.skills.stats_title").withStyle(ChatFormatting.WHITE));
      Map<String, Integer> totals = new LinkedHashMap<>();
      for (SkillTree tree : SkillTrees.all().values()) {
         if (SkillClientState.hasAccess(tree)) {
            SkillRules.addTotals(totals, tree, SkillClientState.unlocked(tree.id()));
         }
      }

      if (totals.isEmpty()) {
         lines.add(Component.translatable("warmod.skills.stats_none").withStyle(ChatFormatting.GRAY));
      }

      totals.forEach((key, amount) -> lines.add(statLine(key, amount).withStyle(ChatFormatting.GOLD)));
      return lines;
   }

   private List<FormattedCharSequence> tooltip(SkillTree tree, Set<String> unlocked, int points, SkillNode node) {
      List<FormattedCharSequence> lines = new ArrayList<>();

      // Un punto de estadística se explica con su propio nombre («+1 Resistencia») y nada más: el coste, la
      // descripción y los requisitos sobran para algo que solo suma un punto.
      if (isCircle(node)) {
         lines.add(Component.literal(node.title()).withStyle(ChatFormatting.YELLOW).getVisualOrderText());
         return lines;
      }

      MutableComponent title = Component.literal(node.title()).withStyle(ChatFormatting.WHITE);
      if (!node.root()) {
         title.append(Component.literal("  ")).append(Component.translatable("warmod.skills.cost", node.cost()).withStyle(ChatFormatting.GOLD));
      }

      lines.add(title.getVisualOrderText());
      if (!node.description().isEmpty()) {
         lines.addAll(this.font.split(Component.literal(node.description()).withStyle(ChatFormatting.GRAY), TOOLTIP_WIDTH));
      }

      if (SkillRules.givesStats(node)) {
         for (Map.Entry<String, Integer> stat : node.stats().entrySet()) {
            lines.addAll(this.font.split(statLine(stat.getKey(), stat.getValue()).withStyle(ChatFormatting.GOLD), TOOLTIP_WIDTH));
         }
      }

      SkillRules.Check check = SkillRules.check(tree, unlocked, node.id(), points);
      if (check == SkillRules.Check.OK && node.exclusive() != null) {
         // Sin ventana de confirmación, el aviso de que no hay vuelta atrás va aquí.
         List<String> others = new ArrayList<>();
         for (SkillNode other : tree.nodes().values()) {
            if (other != node && node.exclusive().equals(other.exclusive())) {
               others.add(other.title());
            }
         }

         lines.addAll(this.font.split(
            Component.translatable("warmod.skills.status.exclusive_warning", String.join(", ", others)).withStyle(ChatFormatting.RED), TOOLTIP_WIDTH
         ));
      }

      Component status = this.status(tree, node, check);
      if (!status.getString().isEmpty()) {
         lines.addAll(this.font.split(status, TOOLTIP_WIDTH));
      }

      return lines;
   }

   private Component status(SkillTree tree, SkillNode node, SkillRules.Check check) {
      if (node.root()) {
         return Component.translatable("warmod.skills.status.root").withStyle(ChatFormatting.YELLOW);
      }

      return switch (check) {
         case ALREADY_UNLOCKED -> Component.translatable("warmod.skills.status.unlocked").withStyle(ChatFormatting.GREEN);
         case OK -> Component.translatable("warmod.skills.status.available").withStyle(ChatFormatting.YELLOW);
         case NOT_ENOUGH_POINTS -> Component.translatable("warmod.skills.status.points", node.cost()).withStyle(ChatFormatting.RED);
         case EXCLUSIVE_TAKEN -> Component.translatable("warmod.skills.status.exclusive").withStyle(ChatFormatting.RED);
         case MISSING_REQUIREMENT -> {
            List<String> names = new ArrayList<>();
            for (String parentId : node.requires()) {
               tree.node(parentId).ifPresent(parent -> names.add(parent.title()));
            }

            yield Component.translatable("warmod.skills.status.requires", String.join(" / ", names)).withStyle(ChatFormatting.DARK_GRAY);
         }
         case UNKNOWN -> Component.empty();
      };
   }

   /** Una estadística con lo que hace de verdad en este servidor: «+1 Fuerza: +5 % de daño…». */
   static MutableComponent statLine(String key, int amount) {
      Optional<SkillStat> stat = SkillStat.of(key);
      if (stat.isEmpty()) {
         return Component.literal("+" + amount + " " + key);
      }

      double value = amount * SkillClientState.perPoint(stat.get());
      return switch (stat.get()) {
         case STAMINA, MANA, HEALTH -> Component.translatable("warmod.skills.stat." + stat.get().key, amount, number(value));
         case SPELL_POWER -> {
            String school = SkillStat.school(key).orElse("irons_spellbooks:unknown");
            ResourceLocation id = ResourceLocation.tryParse(school);
            Component name = id == null ? Component.literal(school) : Component.translatable("school." + id.getNamespace() + "." + id.getPath());
            yield Component.translatable("warmod.skills.stat.poder", amount, name, number(value * 100.0));
         }
         default -> Component.translatable("warmod.skills.stat." + stat.get().key, amount, number(value * 100.0));
      };
   }

   private static String number(double value) {
      double rounded = Math.round(value * 10.0) / 10.0;
      return rounded == Math.rint(rounded) ? String.valueOf((long)rounded) : String.valueOf(rounded);
   }

   private ItemStack icon(String itemId) {
      return this.icons.computeIfAbsent(itemId == null ? "" : itemId, id -> {
         ResourceLocation location = ResourceLocation.tryParse(id);
         if (location == null || !BuiltInRegistries.ITEM.containsKey(location)) {
            return new ItemStack(Items.BOOK);
         }

         return new ItemStack(BuiltInRegistries.ITEM.get(location));
      });
   }

   /** ¿Existe esa textura? Si el mod que la trae no está, se cae al icono de objeto o al cielo. */
   private boolean hasTexture(String texture) {
      if (texture == null || this.minecraft == null) {
         return false;
      }

      return this.textures.computeIfAbsent(texture, raw -> {
         ResourceLocation location = ResourceLocation.tryParse(raw);
         return location != null && this.minecraft.getResourceManager().getResource(location).isPresent();
      });
   }

   // --- editor: envío de cambios ---------------------------------------------------------------------

   private void send(String operation) {
      PacketDistributor.sendToServer(new SkillEditPayload(operation));
   }

   private static String quote(String value) {
      return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
   }

   private void number(String field, int value) {
      if (this.selected == null) {
         return;
      }

      this.send("{\"op\":" + quote(field.equals("cost") ? "cost" : field) + ",\"tree\":" + quote(this.treeId)
         + ",\"node\":" + quote(this.selected.id()) + ",\"value\":" + Math.max(0, value) + "}");
   }

   /**
    * Gira el selector de estadística. Si la casilla solo daba la de antes, no se queda con las dos: se le
    * quita aquella y se le pone esta con la misma cantidad, que es lo que uno espera al cambiarle el tipo.
    */
   private void pickStat(int step) {
      String before = STAT_KEYS[this.statIndex];
      this.statIndex = Math.floorMod(this.statIndex + step, STAT_KEYS.length);
      String after = STAT_KEYS[this.statIndex];
      SkillNode node = this.selected;
      if (node != null && node.stats().size() == 1 && node.stats().containsKey(before)) {
         this.statAmount = node.stats().get(before);
         this.sendStat(after, this.statAmount, true);
      } else if (node != null) {
         this.statAmount = node.stats().getOrDefault(after, this.statAmount);
      }

      this.buildWidgets();
   }

   /** Al elegir una casilla el selector se pone en lo que esa casilla ya da: así el panel refleja la verdad. */
   private void syncStat(SkillNode node) {
      for (Map.Entry<String, Integer> entry : node.stats().entrySet()) {
         for (int i = 0; i < STAT_KEYS.length; i++) {
            if (STAT_KEYS[i].equals(entry.getKey())) {
               this.statIndex = i;
               this.statAmount = entry.getValue();
               return;
            }
         }
      }

      this.statAmount = node.stats().isEmpty() ? 1 : this.statAmount;
   }

   /** Pone la estadística que hay elegida en el selector, con esa cantidad. 0 la quita. */
   private void stat(int amount) {
      if (this.selected == null) {
         return;
      }

      this.statAmount = Mth.clamp(amount, 0, 20);
      this.sendStat(STAT_KEYS[this.statIndex], this.statAmount);
   }

   private void sendStat(String stat, int amount) {
      this.sendStat(stat, amount, false);
   }

   /** Con {@code only}, la casilla se queda solo con esa estadística: es cambiarle el tipo. */
   private void sendStat(String stat, int amount, boolean only) {
      if (this.selected == null) {
         return;
      }

      this.send("{\"op\":\"stat\",\"tree\":" + quote(this.treeId) + ",\"node\":" + quote(this.selected.id())
         + ",\"stat\":" + quote(stat) + ",\"amount\":" + Mth.clamp(amount, 0, 20) + ",\"only\":" + only + "}");
   }

   private void text(String field, String value) {
      if (this.selected == null) {
         return;
      }

      this.send("{\"op\":\"text\",\"tree\":" + quote(this.treeId) + ",\"node\":" + quote(this.selected.id())
         + ",\"field\":" + quote(field) + ",\"value\":" + quote(value) + "}");
   }

   /** Guarda lo que haya escrito en las casillas de texto del panel. */
   private void commitBoxes() {
      if (this.selected == null) {
         return;
      }

      this.applyBox("title", this.nameBox, this.selected.title());
      this.applyBox("description", this.descriptionBox, this.selected.description());
      this.applyBox("exclusive", this.groupBox, this.selected.exclusive());
      this.applyBox("epicfight_skill", this.skillBox, this.selected.epicFightSkill());
   }

   /**
    * Lo escrito se aplica en cuanto la casilla pierde el foco: tener que acertar con Intro hacía parecer
    * que el panel no hacía nada. Al pulsar en otro sitio el foco cambia y el valor sale hacia el servidor.
    */
   private void syncBoxes() {
      if (this.editing && this.selected != null) {
         if (this.nameBox != null && !this.nameBox.isFocused()) {
            this.applyBox("title", this.nameBox, this.selected.title());
         }

         if (this.descriptionBox != null && !this.descriptionBox.isFocused()) {
            this.applyBox("description", this.descriptionBox, this.selected.description());
         }

         if (this.groupBox != null && !this.groupBox.isFocused()) {
            this.applyBox("exclusive", this.groupBox, this.selected.exclusive());
         }

         if (this.skillBox != null && !this.skillBox.isFocused()) {
            this.applyBox("epicfight_skill", this.skillBox, this.selected.epicFightSkill());
         }
      }
   }

   /** Manda el campo si ha cambiado. Lo que ya se mandó no se repite, aunque el servidor lo rechazara. */
   private void applyBox(String field, net.minecraft.client.gui.components.EditBox box, String current) {
      if (box == null || this.selected == null) {
         return;
      }

      String value = box.getValue().trim();
      if (value.equals(current == null ? "" : current)) {
         return;
      }

      String key = this.selected.id() + "|" + field;
      if (value.equals(this.sent.get(key))) {
         return;
      }

      this.sent.put(key, value);
      this.text(field, value);
   }

   /** Crea lo que estuviera pendiente colgando de la casilla que se acaba de pulsar. */
   private void createUnder(SkillNode parent) {
      String id = (this.pendingAdd.equals("stat") ? "punto_" : "hab_") + Long.toString(System.currentTimeMillis() % 100000L, 36);
      if ("stat".equals(this.pendingAdd)) {
         this.send("{\"op\":\"addStat\",\"tree\":" + quote(this.treeId) + ",\"id\":" + quote(id)
            + ",\"parent\":" + quote(parent.id()) + ",\"stat\":" + quote(STAT_KEYS[this.statIndex])
            + ",\"amount\":" + Math.max(1, this.statAmount) + "}");
      } else {
         String skill = this.skillBox == null || this.skillBox.getValue().isBlank() ? "epicfight:guard" : this.skillBox.getValue();
         this.send("{\"op\":\"addSkill\",\"tree\":" + quote(this.treeId) + ",\"id\":" + quote(id)
            + ",\"parent\":" + quote(parent.id()) + ",\"skill\":" + quote(skill)
            + ",\"title\":" + quote("Habilidad nueva") + "}");
      }

      this.pendingAdd = null;
   }

   /**
    * Calcula dónde caería la casilla que se arrastra.
    *
    * <p>Primero se mira si queda a tiro de la fila o la columna de otra casilla: si es así se pega a ella y
    * se apunta cuál, para pintar la guía. Si no, cae en la rejilla de un cuarto de casilla. Con Alt pulsado
    * no se pega a nada, por si hace falta ponerla en un sitio raro.
    */
   private void updateGhost(double mouseX, double mouseY) {
      double x = this.worldFromScreenX(mouseX - this.dragDx);
      double y = this.worldFromScreenY(mouseY - this.dragDy);
      this.guideX = null;
      this.guideY = null;
      if (hasAltDown()) {
         this.ghostX = Math.round(x * 100.0) / 100.0;
         this.ghostY = Math.round(y * 100.0) / 100.0;
         return;
      }

      Optional<SkillTree> tree = this.currentTree();
      if (tree.isPresent()) {
         double bestX = SNAP;
         double bestY = SNAP;
         for (SkillNode other : tree.get().nodes().values()) {
            if (other == this.dragging) {
               continue;
            }

            if (Math.abs(other.x() - x) < bestX) {
               bestX = Math.abs(other.x() - x);
               this.guideX = other;
            }

            if (Math.abs(other.y() - y) < bestY) {
               bestY = Math.abs(other.y() - y);
               this.guideY = other;
            }
         }
      }

      this.ghostX = this.guideX != null ? this.guideX.x() : Math.round(x / GRID) * GRID;
      this.ghostY = this.guideY != null ? this.guideY.y() : Math.round(y / GRID) * GRID;
   }

   /** Manda la posición final: la del fantasma, que es la que se estaba enseñando. */
   private void dragTo() {
      this.send("{\"op\":\"move\",\"tree\":" + quote(this.treeId) + ",\"node\":" + quote(this.dragging.id())
         + ",\"x\":" + Math.round(this.ghostX * 100.0) / 100.0 + ",\"y\":" + Math.round(this.ghostY * 100.0) / 100.0 + "}");
   }

   // --- mantener pulsado ----------------------------------------------------------------------------

   private static String nodeKey(SkillTree tree, SkillNode node) {
      return NODE_KEY + tree.id() + "/" + node.id();
   }

   /**
    * Cuánto va llena la barra, de 0 a 1. Sigue una curva que sale deprisa y frena al final: la mitad del
    * recorrido se hace en una quinta parte del tiempo, y el último tramo es el que cuesta.
    */
   private float holdProgress(String key) {
      long now = System.currentTimeMillis();
      if (key.equals(this.holdKey)) {
         return easeOut(Mth.clamp((now - this.holdStart) / (float)this.holdDuration, 0.0F, 1.0F));
      }

      if (key.equals(this.drainKey)) {
         float t = Mth.clamp((now - this.drainStart) / (float)DRAIN_MS, 0.0F, 1.0F);
         return this.drainFrom * (1.0F - t);
      }

      return 0.0F;
   }

   static float easeOut(float t) {
      float inverse = 1.0F - t;
      return 1.0F - inverse * inverse * inverse;
   }

   /**
    * El progreso de la compra: lo que se está comprando se va tiñendo de dorado de izquierda a derecha,
    * por encima de su propio icono, hasta quedar lleno.
    *
    * <p>Antes era una barra debajo de la casilla. Encima se lee mejor: la mano y el ratón están ahí, y no
    * hace falta una segunda cosa a la que mirar ni sitio libre bajo el nodo.
    */
   private void renderHoldFill(GuiGraphics graphics, String key, boolean circle, int radius) {
      float progress = this.holdProgress(key);
      if (progress <= 0.0F) {
         return;
      }

      graphics.pose().pushPose();
      graphics.pose().translate(0.0F, 0.0F, 300.0F);
      // Translúcido para que el icono siga viéndose debajo, y recortado a la forma de la casilla.
      this.shape(graphics, circle, radius, progress, 0x8CF0C34A);
      graphics.pose().popPose();
   }

   /** El mismo relleno para las tarjetas, que son rectángulos y no casillas. */
   private void renderHoldFill(GuiGraphics graphics, String key, int x0, int y0, int x1, int y1) {
      float progress = this.holdProgress(key);
      if (progress <= 0.0F) {
         return;
      }

      int filled = Math.max(1, Math.round((x1 - x0) * progress));
      graphics.pose().pushPose();
      graphics.pose().translate(0.0F, 0.0F, 300.0F);
      graphics.fill(x0, y0, x0 + filled, y1, 0x8CF0C34A);
      graphics.fill(x0 + filled - 1, y0, x0 + filled, y1, 0xE0FFF4C8);
      graphics.pose().popPose();
   }

   /** Lo que se puede empezar a mantener bajo el ratón, o null. */
   private String holdTargetAt(double mouseX, double mouseY) {
      Optional<SkillTree> tree = this.currentTree();
      if (tree.isPresent()) {
         SkillNode node = this.hoveredNode(tree.get(), mouseX, mouseY);
         boolean buyable = node != null
            && SkillRules.check(tree.get(), SkillClientState.unlocked(tree.get().id()), node.id(), SkillClientState.points()) == SkillRules.Check.OK;
         return buyable ? nodeKey(tree.get(), node) : null;
      }

      SkillTree card = this.hoveredCard(mouseX, mouseY);
      return card != null && this.treeCheck(card) == SkillRules.TreeCheck.OK ? TREE_KEY + card.id() : null;
   }

   /** Cada fotograma: sigue la pulsación y, al llenarse la barra, hace la compra. */
   private void tickHold(int mouseX, int mouseY) {
      if (this.holdKey == null) {
         return;
      }

      // Si el ratón se va de encima o deja de poder comprarse, se suelta sola.
      if (!this.holdKey.equals(this.holdTargetAt(mouseX, mouseY))) {
         this.releaseHold();
         return;
      }

      if (System.currentTimeMillis() - this.holdStart < this.holdDuration) {
         return;
      }

      String key = this.holdKey;
      this.holdKey = null;
      this.drainKey = null;
      this.awaiting.add(key);
      this.awaitingVersion = SkillClientState.version();
      if (key.startsWith(TREE_KEY)) {
         PacketDistributor.sendToServer(new SkillUnlockTreePayload(key.substring(TREE_KEY.length())));
      } else {
         String qualified = key.substring(NODE_KEY.length());
         int split = qualified.indexOf('/');
         PacketDistributor.sendToServer(new SkillUnlockPayload(qualified.substring(0, split), qualified.substring(split + 1)));
      }

      if (this.minecraft != null) {
         this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F, 0.6F));
      }
   }

   private void startHold(String key) {
      this.holdKey = key;
      this.holdStart = System.currentTimeMillis();
      this.holdDuration = HOLD_MS;
      if (key.startsWith(TREE_KEY)) {
         this.holdDuration = HOLD_WEIGHTY_MS;
      } else {
         String nodeId = key.substring(key.indexOf('/') + 1);
         boolean exclusive = this.currentTree().flatMap(tree -> tree.node(nodeId)).map(node -> node.exclusive() != null).orElse(false);
         if (exclusive) {
            this.holdDuration = HOLD_WEIGHTY_MS;
         }
      }

      if (this.minecraft != null) {
         this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.5F));
      }
   }

   private void releaseHold() {
      if (this.holdKey != null) {
         this.drainFrom = this.holdProgress(this.holdKey);
         this.drainKey = this.holdKey;
         this.drainStart = System.currentTimeMillis();
         this.holdKey = null;
      }
   }

   // --- ratón y teclado -----------------------------------------------------------------------------

   private SkillNode hoveredNode(SkillTree tree, double mouseX, double mouseY) {
      SkillNode best = null;
      for (SkillNode node : tree.nodes().values()) {
         double reach = (size(node) / 2.0 + (isCircle(node) ? 3.0 : 1.0)) * this.zoom;
         double dx = mouseX - this.screenX(node);
         double dy = mouseY - this.screenY(node);
         boolean inside = isCircle(node)
            ? dx * dx + dy * dy <= reach * reach
            : Math.abs(dx) <= reach && Math.abs(dy) <= reach;
         if (inside) {
            best = node;
         }
      }

      return best;
   }

   @Override
   public boolean mouseClicked(double mouseX, double mouseY, int button) {
      if (super.mouseClicked(mouseX, mouseY, button)) {
         return true;
      }

      if (this.editing) {
         return this.editorClick(mouseX, mouseY, button);
      }

      if (button == 0) {
         this.pressX = mouseX;
         this.pressY = mouseY;
         this.pressed = true;
         this.dragged = false;
         String target = this.holdTargetAt(mouseX, mouseY);
         if (target != null && !this.awaiting.contains(target)) {
            this.startHold(target);
            return true;
         }
      }

      return false;
   }

   /** En modo edición el ratón mueve, enlaza, borra o elige padre; nada de comprar. */
   private boolean editorClick(double mouseX, double mouseY, int button) {
      Optional<SkillTree> tree = this.currentTree();
      SkillNode node = tree.map(value -> this.hoveredNode(value, mouseX, mouseY)).orElse(null);
      this.pressX = mouseX;
      this.pressY = mouseY;
      this.pressed = true;
      this.dragged = false;
      if (node == null) {
         return true;
      }

      if (button == 1) {
         this.send("{\"op\":\"remove\",\"tree\":" + quote(this.treeId) + ",\"node\":" + quote(node.id()) + "}");
         if (node == this.selected) {
            this.selected = null;
            this.buildWidgets();
         }

         return true;
      }

      if (this.pendingAdd != null) {
         this.createUnder(node);
         return true;
      }

      this.commitBoxes();
      this.selected = node;
      this.sent.clear();
      this.syncStat(node);
      this.buildWidgets();
      if (hasShiftDown()) {
         this.linking = node;
      } else {
         // El orden importa: screenX de la casilla que se arrastra devuelve la del fantasma, así que hay que
         // medir el agarre del ratón ANTES de marcarla, o salta al sitio donde estuviera el fantasma anterior.
         this.dragDx = mouseX - this.screenX(node);
         this.dragDy = mouseY - this.screenY(node);
         this.ghostX = node.x();
         this.ghostY = node.y();
         this.guideX = null;
         this.guideY = null;
         this.dragging = node;
      }

      return true;
   }

   @Override
   public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
      if (button != 0 || this.currentTree().isEmpty()) {
         return false;
      }

      if (this.editing && (this.dragging != null || this.linking != null)) {
         this.dragged = true;
         if (this.dragging != null) {
            this.updateGhost(mouseX, mouseY);
         }

         return true;
      }

      if (Math.abs(mouseX - this.pressX) > DRAG_THRESHOLD || Math.abs(mouseY - this.pressY) > DRAG_THRESHOLD) {
         this.dragged = true;
      }

      // Mientras se mantiene una compra no se arrastra el árbol: moverlo la soltaría sin querer.
      if (this.holdKey == null) {
         this.panX += dragX;
         this.panY += dragY;
      }

      return true;
   }

   @Override
   public boolean mouseScrolled(double mouseX, double mouseY, double scrollHorizontal, double scrollVertical) {
      if (scrollVertical == 0.0 || this.currentTree().isEmpty()) {
         return false;
      }

      int index = 0;
      for (int i = 0; i < ZOOMS.length; i++) {
         if (Math.abs(ZOOMS[i] - this.zoom) < 0.01F) {
            index = i;
         }
      }

      float newZoom = ZOOMS[Mth.clamp(index + (scrollVertical > 0 ? 1 : -1), 0, ZOOMS.length - 1)];
      if (newZoom == this.zoom) {
         return true;
      }

      // Acercar sobre el cursor: el punto del árbol que hay bajo el ratón se queda bajo el ratón.
      double anchorX = mouseX - this.width / 2.0;
      double anchorY = mouseY - this.height / 2.0 - 8.0;
      double ratio = newZoom / this.zoom;
      this.panX = anchorX - (anchorX - this.panX) * ratio;
      this.panY = anchorY - (anchorY - this.panY) * ratio;
      this.zoom = newZoom;
      return true;
   }

   @Override
   public boolean mouseReleased(double mouseX, double mouseY, int button) {
      if (this.editing && button == 0) {
         SkillNode over = this.currentTree().map(tree -> this.hoveredNode(tree, mouseX, mouseY)).orElse(null);
         // Un clic sin mover no cambia nada: no hace falta mandar la posición.
         if (this.dragging != null && this.dragged) {
            this.dragTo();
         } else if (this.linking != null && over != null && over != this.linking) {
            // Se tira de la que manda a la que depende: la de destino pasa a colgar de la de origen.
            this.send("{\"op\":\"link\",\"tree\":" + quote(this.treeId) + ",\"node\":" + quote(over.id())
               + ",\"parent\":" + quote(this.linking.id()) + "}");
         }

         this.dragging = null;
         this.linking = null;
         this.pressed = false;
         return true;
      }

      if (button != 0 || !this.pressed) {
         return super.mouseReleased(mouseX, mouseY, button);
      }

      this.pressed = false;
      boolean wasHolding = this.holdKey != null;
      this.releaseHold();
      if (this.dragged || wasHolding) {
         return true;
      }

      if (this.overBackButton(mouseX, mouseY)) {
         this.goBack();
         return true;
      }

      Optional<SkillTree> tree = this.currentTree();
      if (tree.isEmpty()) {
         SkillTree card = this.hoveredCard(mouseX, mouseY);
         if (card != null && SkillClientState.hasAccess(card)) {
            this.treeId = card.id();
            this.playClick(1.0F);
         } else if (card != null && this.treeCheck(card) != SkillRules.TreeCheck.OK) {
            this.playDenied();
         }

         return true;
      }

      SkillNode node = this.hoveredNode(tree.get(), mouseX, mouseY);
      if (node != null) {
         SkillRules.Check check = SkillRules.check(tree.get(), SkillClientState.unlocked(tree.get().id()), node.id(), SkillClientState.points());
         if (check != SkillRules.Check.ALREADY_UNLOCKED && check != SkillRules.Check.OK) {
            this.playDenied();
         }
      }

      return true;
   }

   private void goBack() {
      this.treeId = null;
      this.holdKey = null;
      this.drainKey = null;
      this.playClick(0.8F);
   }

   private void playClick(float pitch) {
      if (this.minecraft != null) {
         this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
      }
   }

   private void playDenied() {
      if (this.minecraft != null) {
         this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VILLAGER_NO, 1.0F, 0.6F));
      }
   }

   @Override
   public void onClose() {
      this.commitBoxes();
      super.onClose();
   }

   @Override
   public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
      // Con una caja de texto abierta, las teclas son suyas.
      if (this.getFocused() instanceof net.minecraft.client.gui.components.EditBox box && box.isFocused()) {
         if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            this.commitBoxes();
            this.setFocused(null);
            return true;
         }

         return super.keyPressed(keyCode, scanCode, modifiers);
      }

      if (WarModClient.SKILL_TREE_KEY.matches(keyCode, scanCode)) {
         this.onClose();
         return true;
      }

      if (keyCode == GLFW.GLFW_KEY_BACKSPACE && this.treeId != null) {
         this.goBack();
         return true;
      }

      return super.keyPressed(keyCode, scanCode, modifiers);
   }
}
