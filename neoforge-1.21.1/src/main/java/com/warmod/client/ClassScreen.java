package com.warmod.client;

import com.warmod.WarMod;
import com.warmod.classes.PlayerClass;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * La pantalla de elegir clase, pintada por warMod: la misma que se hacía con FancyMenu, sin FancyMenu.
 *
 * <p>Se abre encima del cofre de {@code ClassMenu}, que sigue abierto en el servidor; al confirmar se
 * manda {@code /clase elegir …}, el servidor cierra su menú y con él se cierra esta pantalla.
 *
 * <p>Las medidas son las del diseño original, en píxeles de interfaz desde el centro de la pantalla.
 */
public class ClassScreen extends Screen {
   private static final PlayerClass[] ORDER = {PlayerClass.WARRIOR, PlayerClass.MAGE, PlayerClass.ENGINEER};
   private static final int[] TITLE_COLOR = {0xFF5555, 0x508EFF, 0xFFAA00};
   private static final int HEADER_COLOR = 0xF7CB77;
   private static final int WARNING_COLOR = 0xFF5555;
   /** Lo que lleva puesto la figura de cada clase: mano izquierda, derecha, cabeza, pecho, piernas y pies. */
   private static final String[][] OUTFIT = {
      {"magistuarmory:iron_roundshield", "minecraft:iron_sword", "magistuarmory:norman_helmet", "magistuarmory:lamellar_chestplate",
         "magistuarmory:pantyhose", "magistuarmory:gambeson_boots"},
      {"", "irons_spellbooks:iron_spell_book", "irons_spellbooks:wandering_magician_helmet", "irons_spellbooks:wandering_magician_chestplate",
         "irons_spellbooks:wandering_magician_leggings", "irons_spellbooks:wandering_magician_boots"},
      {"create:brown_toolbox", "create:wrench", "create:goggles", "", "", ""},
   };
   private static final EquipmentSlot[] OUTFIT_SLOTS = {
      EquipmentSlot.OFFHAND, EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
   };
   /** Las casillas de la derecha: dos columnas y tres filas. */
   private static final int[] CELL_X = {70, 102};
   private static final int[] CELL_Y = {-38, -10, 18};
   private static final int CELLS = 6;

   /** Una zona que se puede pulsar; se rehacen en cada fotograma. */
   private record Hit(int x, int y, int w, int h, Runnable action) {
   }

   private final List<ItemStack> weapons = new ArrayList<>();
   private final List<String> weaponIds = new ArrayList<>();
   private final List<ResourceLocation> spells = new ArrayList<>();
   private final int picks;
   private final List<Hit> hits = new ArrayList<>();
   private int index;
   /** El arma elegida, o null. */
   private String weapon;
   /** Las casillas de los hechizos elegidos, de la más antigua a la más reciente. */
   private final List<Integer> picked = new ArrayList<>();
   /** Se pulsó «confirmar» sin haber elegido lo que pide la clase. */
   private boolean warning;
   private RemotePlayer figure;
   /** Si la figura dio un error al pintarse, no se vuelve a intentar. */
   private boolean figureBroken;
   private List<Component> tip;

   private ClassScreen(List<String> weapons, List<String> spells, int picks) {
      super(Component.translatable("warmod.class_screen.title"));
      for (String id : weapons) {
         ResourceLocation key = ResourceLocation.tryParse(id);
         Item item = key == null ? Items.AIR : BuiltInRegistries.ITEM.get(key);
         if (item != Items.AIR && this.weapons.size() < CELLS) {
            this.weapons.add(new ItemStack(item));
            this.weaponIds.add(id);
         }
      }

      for (String id : spells) {
         ResourceLocation key = ResourceLocation.tryParse(id);
         if (key != null && this.spells.size() < CELLS) {
            this.spells.add(key);
         }
      }

      this.picks = Math.max(0, Math.min(picks, this.spells.size()));
   }

   /** La abre encima de lo que haya: el cofre de elegir clase sigue abierto por debajo. */
   public static void open(List<String> weapons, List<String> spells, int picks) {
      Minecraft.getInstance().setScreen(new ClassScreen(weapons, spells, picks));
   }

   private static ResourceLocation tex(String name) {
      return ResourceLocation.fromNamespaceAndPath("warmod", "textures/gui/clase/" + name + ".png");
   }

   private static String tr(String key, Object... args) {
      return I18n.get("warmod.class_screen." + key, args);
   }

   @Override
   public boolean isPauseScreen() {
      return false;
   }

   /** Cerrarla es cerrar el cofre que tiene debajo: se le dice al servidor. */
   @Override
   public void onClose() {
      if (this.minecraft != null && this.minecraft.player != null) {
         this.minecraft.player.closeContainer();
      } else {
         super.onClose();
      }
   }

   @Override
   public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
      super.render(g, mouseX, mouseY, partial);
      this.hits.clear();
      this.tip = null;
      int cx = this.width / 2;
      int cy = this.height / 2;
      PlayerClass playerClass = ORDER[this.index];
      g.blit(tex(playerClass.id + "_fondo"), cx - 165, cy - 112, 327, 219, 0, 0, 124, 90, 124, 90);
      this.title(g, I18n.get("warmod.ui.class." + playerClass.id), cx - 1, cy - 106, TITLE_COLOR[this.index]);
      this.figure(g, cx + 1, cy + 3);
      // Las flechas: a la izquierda la clase de antes, a la derecha la siguiente.
      this.button(g, mouseX, mouseY, "flecha_izq", "flecha_izq", cx - 81, cy + 65, 33, 28, 14, 12, () -> this.turn(-1), null);
      this.button(g, mouseX, mouseY, "flecha_der", "flecha_der", cx + 49, cy + 67, 33, 26, 14, 12, () -> this.turn(1), null);
      this.button(g, mouseX, mouseY, "boton_habilidades", "boton_habilidades_hover", cx - 146, cy + 47, 28, 22, 42, 33, null, this.note("skills", playerClass));
      this.button(g, mouseX, mouseY, "boton_info", "boton_info_hover", cx - 114, cy + 47, 28, 22, 42, 33, null, this.note("info", playerClass));
      if (playerClass == PlayerClass.WARRIOR && !this.weapons.isEmpty()) {
         this.weapons(g, mouseX, mouseY, cx, cy);
      } else if (playerClass == PlayerClass.MAGE && this.picks > 0) {
         this.spells(g, mouseX, mouseY, cx, cy);
      }

      this.button(g, mouseX, mouseY, "boton_confirmar", "boton_confirmar", cx - 33, cy + 67, 66, 30, 33, 15, this::confirm, null);
      boolean over = inside(mouseX, mouseY, cx - 33, cy + 67, 66, 30);
      g.drawCenteredString(this.font, tr("confirm"), cx, cy + 67 + (30 - 8) / 2, over ? 0xFFFFA0 : 0xFFFFFF);
      if (this.tip != null) {
         g.renderComponentTooltip(this.font, this.tip, mouseX, mouseY);
      }
   }

   /** El nombre de la clase, al doble de tamaño. */
   private void title(GuiGraphics g, String text, int x, int y, int color) {
      g.pose().pushPose();
      g.pose().translate(x, y, 0.0F);
      g.pose().scale(2.0F, 2.0F, 1.0F);
      g.drawCenteredString(this.font, text, 0, 0, color);
      g.pose().popPose();
   }

   private static boolean inside(int mx, int my, int x, int y, int w, int h) {
      return mx >= x && mx < x + w && my >= y && my < y + h;
   }

   /** Un botón de imagen, estirado a su tamaño en pantalla; con nota si la tiene. */
   private boolean button(GuiGraphics g, int mx, int my, String normal, String hover, int x, int y, int w, int h, int tw, int th, Runnable action,
                          List<Component> note) {
      boolean over = inside(mx, my, x, y, w, h);
      g.blit(tex(over ? hover : normal), x, y, w, h, 0, 0, tw, th, tw, th);
      if (action != null) {
         this.hits.add(new Hit(x, y, w, h, action));
      }

      if (over && note != null) {
         this.tip = note;
      }

      return over;
   }

   /** Una nota larga de la traducción: una línea por cada salto. */
   private List<Component> note(String kind, PlayerClass playerClass) {
      List<Component> out = new ArrayList<>();
      for (String line : tr(playerClass.id + "." + kind).split("\n", -1)) {
         out.add(Component.literal(line));
      }

      if (kind.equals("skills")) {
         for (String line : tr("stats", number(playerClass.maxHealth / 2.0), number(playerClass.maxMana), number(playerClass.maxStamina)).split("\n", -1)) {
            out.add(Component.literal(line));
         }
      }

      return out;
   }

   private static String number(double value) {
      return value == Math.floor(value) ? String.valueOf((int)value) : String.valueOf(value);
   }

   private void turn(int step) {
      this.index = (this.index + step + ORDER.length) % ORDER.length;
      this.warning = false;
   }

   // --- lo que se elige ---------------------------------------------------------------------------------

   private void header(GuiGraphics g, String text, int cx, int cy) {
      g.drawCenteredString(this.font, text, cx + 103, cy - 51, HEADER_COLOR);
   }

   /** Pinta el marco de una casilla y dice si tiene el ratón encima. */
   private boolean cell(GuiGraphics g, int mx, int my, int x, int y, boolean chosen, Runnable action) {
      boolean over = this.button(g, mx, my, "casilla", "casilla_hover", x, y, 28, 24, 14, 12, action, null);
      if (chosen) {
         g.blit(tex("casilla_elegida"), x - 2, y - 2, 32, 28, 0, 0, 16, 14, 16, 14);
      }

      return over;
   }

   private void weapons(GuiGraphics g, int mx, int my, int cx, int cy) {
      this.header(g, tr("weapons"), cx, cy);
      for (int i = 0; i < this.weapons.size(); i++) {
         int x = cx + CELL_X[i % 2];
         int y = cy + CELL_Y[i / 2];
         String id = this.weaponIds.get(i);
         boolean over = this.cell(g, mx, my, x, y, id.equals(this.weapon), () -> {
            this.weapon = id;
            this.warning = false;
         });
         ItemStack stack = this.weapons.get(i);
         g.renderItem(stack, x + 6, y + 4);
         if (over) {
            this.tip = List.of(stack.getHoverName());
         }
      }

      if (this.warning && this.weapon == null) {
         g.drawCenteredString(this.font, tr("warning.weapon"), cx + 101, cy + 47, WARNING_COLOR);
      }
   }

   private void spells(GuiGraphics g, int mx, int my, int cx, int cy) {
      this.header(g, tr("spells"), cx, cy);
      for (int i = 0; i < CELLS; i++) {
         int x = cx + CELL_X[i % 2];
         int y = cy + CELL_Y[i / 2];
         if (i >= this.spells.size()) {
            g.blit(tex("casilla"), x, y, 28, 24, 0, 0, 14, 12, 14, 12);
            continue;
         }

         int slot = i;
         boolean over = this.cell(g, mx, my, x, y, this.picked.contains(slot), () -> this.pick(slot));
         ResourceLocation spell = this.spells.get(i);
         ResourceLocation icon = ResourceLocation.fromNamespaceAndPath(spell.getNamespace(), "textures/gui/spell_icons/" + spell.getPath() + ".png");
         g.blit(icon, x + 6, y + 4, 0, 0, 16, 16, 16, 16);
         if (over) {
            this.tip = List.of(Component.translatable("spell." + spell.getNamespace() + "." + spell.getPath()));
         }
      }

      if (this.warning && this.picked.size() < this.picks) {
         g.drawCenteredString(this.font, tr("warning.spells", this.picks), cx + 101, cy + 47, WARNING_COLOR);
      }
   }

   /** Elige o suelta un hechizo; con el cupo lleno, el nuevo echa al más antiguo. */
   private void pick(int slot) {
      if (!this.picked.remove(Integer.valueOf(slot))) {
         if (this.picked.size() >= this.picks) {
            this.picked.remove(0);
         }

         this.picked.add(slot);
      }

      this.warning = false;
   }

   private void confirm() {
      PlayerClass playerClass = ORDER[this.index];
      String command = "clase elegir " + playerClass.id;
      if (playerClass == PlayerClass.WARRIOR && !this.weapons.isEmpty()) {
         if (this.weapon == null) {
            this.warning = true;
            return;
         }

         command += " " + this.weapon;
      } else if (playerClass == PlayerClass.MAGE && this.picks > 0) {
         if (this.picked.size() < this.picks) {
            this.warning = true;
            return;
         }

         // Las casillas empiezan en 1, como en el comando.
         for (int slot : this.picked) {
            command += " " + (slot + 1);
         }
      }

      if (this.minecraft != null && this.minecraft.player != null) {
         this.minecraft.player.connection.sendCommand(command);
      }
   }

   // --- la figura ---------------------------------------------------------------------------------------

   private static ItemStack stackOf(String id) {
      ResourceLocation key = id.isEmpty() ? null : ResourceLocation.tryParse(id);
      Item item = key == null ? Items.AIR : BuiltInRegistries.ITEM.get(key);
      return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
   }

   /** El jugador, con su piel y vestido de la clase que se está mirando. Lo que no esté instalado, no se pone. */
   private void figure(GuiGraphics g, int x, int y) {
      if (this.figureBroken || this.minecraft == null || this.minecraft.level == null || this.minecraft.player == null) {
         return;
      }

      try {
         if (this.figure == null) {
            this.figure = new RemotePlayer(this.minecraft.level, this.minecraft.player.getGameProfile()) {
               {
                  // Todas las capas de la piel: sombrero, chaqueta, mangas y perneras.
                  this.getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, (byte)0x7F);
               }

               /** Así no se le pinta el nombre encima. */
               @Override
               public boolean isInvisibleTo(Player player) {
                  return true;
               }

               @Override
               public boolean isSpectator() {
                  return false;
               }
            };
         }

         String[] outfit = OUTFIT[this.index];
         for (int i = 0; i < OUTFIT_SLOTS.length; i++) {
            String id = outfit[i];
            // El guerrero empuña el arma que se haya elegido.
            if (OUTFIT_SLOTS[i] == EquipmentSlot.MAINHAND && ORDER[this.index] == PlayerClass.WARRIOR && this.weapon != null) {
               id = this.weapon;
            }

            this.figure.setItemSlot(OUTFIT_SLOTS[i], stackOf(id));
         }

         RemotePlayer figure = this.figure;
         figure.yBodyRot = 180.0F + 32.0F;
         figure.yBodyRotO = figure.yBodyRot;
         figure.setYRot(180.0F + 32.0F);
         figure.yRotO = figure.getYRot();
         figure.setXRot(0.0F);
         figure.xRotO = 0.0F;
         figure.yHeadRot = figure.getYRot();
         figure.yHeadRotO = figure.getYRot();
         Quaternionf pose = new Quaternionf().rotateZ((float)Math.PI);
         Quaternionf camera = new Quaternionf().rotateX((float)Math.toRadians(3.5));
         pose.mul(camera);
         InventoryScreen.renderEntityInInventory(g, x, y, 44.0F, new Vector3f(0.0F, figure.getBbHeight() / 2.0F + 0.0625F, 0.0F), pose, camera, figure);
      } catch (RuntimeException | LinkageError e) {
         this.figureBroken = true;
         WarMod.LOGGER.error("Clases: no se pudo pintar la figura del jugador en la pantalla de clase", e);
      }
   }

   // --- ratón -------------------------------------------------------------------------------------------

   @Override
   public boolean mouseClicked(double mouseX, double mouseY, int button) {
      if (button == 0) {
         for (Hit hit : this.hits) {
            if (inside((int)mouseX, (int)mouseY, hit.x, hit.y, hit.w, hit.h)) {
               Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
               hit.action.run();
               return true;
            }
         }
      }

      return super.mouseClicked(mouseX, mouseY, button);
   }
}
