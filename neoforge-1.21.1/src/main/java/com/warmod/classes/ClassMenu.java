package com.warmod.classes;

import com.warmod.i18n.Msg;
import com.warmod.menu.Icons;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * La pantalla de elección de clase: un cofre virtual de tres filas con las tres opciones.
 *
 * <p>Es la misma idea que el menú de naciones —contenedor de servidor, iconos como botones, ningún
 * objeto que se pueda mover— y por el mismo motivo: así funciona con un cliente vanilla, sin pedirle
 * a nadie que instale nada.
 *
 * <p>La elección es definitiva, así que va en dos pasos: el clic sobre una clase no la asigna, abre
 * una confirmación en el mismo contenedor. Sin eso, un clic despistado al entrar por primera vez
 * decide la partida entera.
 */
public class ClassMenu extends ChestMenu {
   public static final int ROWS = 3;
   public static final int SIZE = ROWS * 9;

   private static final int WARRIOR = 11;
   private static final int MAGE = 13;
   private static final int ENGINEER = 15;
   private static final int CONFIRM = 11;
   private static final int CANCEL = 15;
   private static final int SUBJECT = 13;
   /** Primera casilla de la fila donde se ofrecen las armas. Caben siete. */
   private static final int WEAPON_FIRST = 10;
   private static final int WEAPON_BACK = 18;

   private final ServerPlayer player;
   private final SimpleContainer container;
   /** La clase sobre la que se ha pulsado y está a la espera de confirmación. */
   private PlayerClass pending;
   /** Las armas ofrecidas, cuando toca elegir una. Vacía mientras no toque. */
   private List<String> weaponIds = List.of();

   /** Para {@code fancyMenuScreens}: {@code warmod:clase}, {@code warmod:clase/confirmar} o {@code warmod:clase/arma}. */
   public String fancyMenuKey() {
      return !this.weaponIds.isEmpty() ? "warmod:clase/arma" : this.pending != null ? "warmod:clase/confirmar" : "warmod:clase";
   }

   public static void open(ServerPlayer player) {
      SimpleContainer container = new SimpleContainer(SIZE);
      player.openMenu(
         new SimpleMenuProvider(
            (id, inv, p) -> new ClassMenu(id, inv, container, (ServerPlayer)p), Component.literal(Msg.raw("warmod.ui.class_menu.1"))
         )
      );
      // Con el cofre ya abierto: la pantalla de FancyMenu, si hay, va encima.
      com.warmod.api.CharacterApi.openClassScreen(player);
   }

   private ClassMenu(int id, Inventory inventory, SimpleContainer container, ServerPlayer player) {
      super(MenuType.GENERIC_9x3, id, inventory, container, ROWS);
      this.player = player;
      this.container = container;
      this.refresh();
   }

   private void refresh() {
      for (int i = 0; i < SIZE; i++) {
         this.container.setItem(i, Icons.filler());
      }

      if (!this.weaponIds.isEmpty()) {
         this.buildWeaponChoice();
      } else if (this.pending == null) {
         this.container.setItem(WARRIOR, icon(PlayerClass.WARRIOR));
         this.container.setItem(MAGE, icon(PlayerClass.MAGE));
         this.container.setItem(ENGINEER, icon(PlayerClass.ENGINEER));
      } else {
         this.container.setItem(SUBJECT, icon(this.pending));
         this.container
            .setItem(
               CONFIRM,
               Icons.of(
                  Items.LIME_STAINED_GLASS_PANE,
                  Msg.raw("warmod.ui.class_menu.2") + this.pending.plainLabel(),
                  Msg.raw("warmod.ui.class_menu.3"),
                  "",
                  Msg.raw("warmod.ui.class_menu.4")
               )
            );
         this.container
            .setItem(CANCEL, Icons.of(Items.RED_STAINED_GLASS_PANE, Msg.raw("warmod.ui.class_menu.5"), Msg.raw("warmod.ui.class_menu.6")));
      }

      this.broadcastChanges();
   }

   /**
    * La pantalla de elegir arma, que solo sale para las clases que ofrecen varias.
    *
    * <p>Se pinta a partir de las que existen de verdad en el servidor, no de la lista escrita: si
    * Epic Fight no estuviera, aquí aparecería solo la espada de hierro en vez de seis huecos rotos.
    */
   private void buildWeaponChoice() {
      List<net.minecraft.world.item.Item> items = ClassKits.choices(this.pending);
      for (int i = 0; i < items.size() && i < 7; i++) {
         this.container
            .setItem(
               WEAPON_FIRST + i,
               Icons.of(
                  items.get(i),
                  "§f" + items.get(i).getDescription().getString(),
                  Msg.raw("warmod.ui.class_menu.7"),
                  "",
                  Msg.raw("warmod.ui.class_menu.8")
               )
            );
      }

      this.container.setItem(WEAPON_BACK, Icons.of(Items.ARROW, Msg.raw("warmod.ui.class_menu.9"), Msg.raw("warmod.ui.class_menu.10")));
   }

   /** El icono de una clase con todos sus números, leídos del enum para que no se desfasen. */
   private ItemStack icon(PlayerClass playerClass) {
      List<String> lore = new ArrayList<>();

      switch (playerClass) {
         case WARRIOR -> {
            lore.add(Msg.raw("warmod.ui.class_menu.11"));
            lore.add("");
            lore.add(Msg.raw("warmod.ui.class_menu.12"));
            lore.add(Msg.raw("warmod.ui.class_menu.13"));
            lore.add(Msg.raw("warmod.ui.class_menu.14"));
            lore.add(Msg.raw("warmod.ui.class_menu.15"));
            lore.add(Msg.raw("warmod.ui.class_menu.16"));
         }
         case MAGE -> {
            lore.add(Msg.raw("warmod.ui.class_menu.17"));
            lore.add("");
            lore.add(Msg.raw("warmod.ui.class_menu.18"));
            lore.add(Msg.raw("warmod.ui.class_menu.19"));
            lore.add(Msg.raw("warmod.ui.class_menu.20"));
            lore.add(Msg.raw("warmod.ui.class_menu.21") + startingSpells());
            lore.add(Msg.raw("warmod.ui.class_menu.22") + hearts(playerClass) + Msg.raw("warmod.ui.class_menu.23"));
            lore.add(Msg.raw("warmod.ui.class_menu.24"));
         }
         case ENGINEER -> {
            lore.add(Msg.raw("warmod.ui.class_menu.25"));
            lore.add("");
            lore.add(Msg.raw("warmod.ui.class_menu.26"));
            lore.add(Msg.raw("warmod.ui.class_menu.27"));
            lore.add(Msg.raw("warmod.ui.class_menu.28"));
            lore.add(Msg.raw("warmod.ui.class_menu.16"));
         }
      }

      lore.add("");
      lore.add(Msg.raw("warmod.ui.class_menu.29") + hearts(playerClass) + Msg.raw("warmod.ui.class_menu.30") + (int)playerClass.maxMana);
      if (playerClass.meleeMultiplier != 1.0) {
         lore.add(Msg.raw("warmod.ui.class_menu.31") + playerClass.meleeMultiplier);
      }

      if (this.pending == null) {
         lore.add("");
         lore.add(Msg.raw("warmod.ui.class_menu.32"));
      }

      return Icons.titled(playerClass.icon(), playerClass.label(), lore);
   }

   /** Lo que diga la config, para que el icono no prometa hechizos que luego no están. */
   private static String startingSpells() {
      int spells = com.warmod.WarMod.config == null ? 0 : com.warmod.WarMod.config.mageStartingSpells;
      if (spells <= 0 || !com.warmod.WarMod.ironsSpellbooksLoaded) {
         return "";
      }

      return spells == 1 ? Msg.raw("warmod.ui.class_menu.33") : Msg.raw("warmod.ui.class_menu.34") + spells + Msg.raw("warmod.ui.class_menu.35");
   }

   private static String hearts(PlayerClass playerClass) {
      double hearts = playerClass.maxHealth / 2.0;
      return hearts == Math.floor(hearts) ? String.valueOf((int)hearts) : String.valueOf(hearts);
   }

   @Override
   public void clicked(int slot, int button, ClickType input, Player who) {
      if (slot < 0 || slot >= SIZE) {
         // Clic en el inventario propio. No se llama a super: mover objetos mientras se elige clase
         // no aporta nada y evita que se cuele un intercambio con el contenedor.
         return;
      }

      if (this.pending == null) {
         switch (slot) {
            case WARRIOR -> this.pending = PlayerClass.WARRIOR;
            case MAGE -> this.pending = PlayerClass.MAGE;
            case ENGINEER -> this.pending = PlayerClass.ENGINEER;
            default -> {
               return;
            }
         }

         this.refresh();
         return;
      }

      // Elegir arma, si es que esta clase elige.
      if (!this.weaponIds.isEmpty()) {
         if (slot == WEAPON_BACK) {
            this.weaponIds = List.of();
            this.pending = null;
            this.refresh();
            return;
         }

         int index = slot - WEAPON_FIRST;
         if (index >= 0 && index < this.weaponIds.size()) {
            PlayerClass chosen = this.pending;
            String weapon = this.weaponIds.get(index);
            this.player.closeContainer();
            ClassManager.choose(this.player, chosen, weapon, List.of());
         }

         return;
      }

      if (slot == CONFIRM) {
         PlayerClass chosen = this.pending;
         List<String> choices = ClassKits.choiceIds(chosen);
         if (!choices.isEmpty()) {
            // Esta clase elige arma: un paso más antes de cerrar.
            this.weaponIds = choices;
            this.refresh();
            return;
         }

         this.player.closeContainer();
         ClassManager.choose(this.player, chosen, null, List.of());
      } else if (slot == CANCEL) {
         this.pending = null;
         this.refresh();
      }
   }

   /** Nada se mueve de aquí: el contenedor son botones. */
   @Override
   public ItemStack quickMoveStack(Player who, int index) {
      return ItemStack.EMPTY;
   }

   @Override
   public boolean stillValid(Player who) {
      return true;
   }
}
