package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.domain.Company;
import com.warmod.domain.Organization;
import com.warmod.domain.Zone;
import com.warmod.state.WarState;
import java.util.Optional;
import com.warmod.war.RegionPainter;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * El cofre virtual de {@code /nation menu} y {@code /compania menu}.
 *
 * <p>Sirve igual a una nación que a una compañía: guarda el id y el tipo, y cada pantalla recibe la
 * organización ya releída del estado. Las pantallas que solo tienen sentido en una nación heredan de
 * {@link ZoneScreen}.
 *
 * <p>Es siempre el mismo contenedor de seis filas: cambiar de pantalla no reabre nada, solo rellena
 * de nuevo las casillas. Así no parpadea y no hay que llevar la cuenta de menús encadenados.
 *
 * <p>Por defecto ningún clic mueve objetos —el menú es de botones, no de guardar cosas—, salvo en las
 * casillas que una pantalla declare de depósito, que es como el apartado de protección recibe el
 * material.
 */
public class NationMenu extends ChestMenu {
   public static final int ROWS = 6;
   public static final int SIZE = ROWS * 9;

   private final WarState state;
   private final RegionPainter painter;
   private final ServerPlayer player;
   private final String orgId;
   private final Organization.Kind kind;
   /**
    * De qué nación se vino, si es que se vino de alguna. Un líder de la capital entra en el menú de
    * sus colonias sin salir del suyo, y sin esto se quedaría dentro sin manera de volver.
    */
   private final String originZoneId;
   private final SimpleContainer container;
   private MenuScreen screen;

   public static void open(WarState state, RegionPainter painter, ServerPlayer player, Organization org) {
      open(state, painter, player, org, homeFor(org, player), null);
   }

   /** @param screen por dónde abrirlo, para volver al mismo sitio tras pasar por un cuadro de texto. */
   public static void open(WarState state, RegionPainter painter, ServerPlayer player, Organization org, MenuScreen screen) {
      open(state, painter, player, org, screen, null);
   }

   /** @param originZoneId la nación desde la que se entró, para poder volver a ella. */
   public static void open(
      WarState state, RegionPainter painter, ServerPlayer player, Organization org, MenuScreen screen, String originZoneId
   ) {
      SimpleContainer container = new SimpleContainer(SIZE);
      String orgId = org.id();
      Organization.Kind kind = org.kind();
      player.openMenu(
         new SimpleMenuProvider(
            (id, inv, p) -> new NationMenu(id, inv, container, state, painter, (ServerPlayer)p, orgId, kind, screen, originZoneId),
            Component.literal(org.displayName())
         )
      );
   }

   /** «la nación» o «la compañía», para los textos que sirven a las dos. */
   public static String theNoun(Organization org) {
      return org.kind() == Organization.Kind.COMPANY ? Msg.raw("warmod.ui.nation_menu.1") : Msg.raw("warmod.ui.nation_menu.2");
   }

   /** La portada de cada tipo de organización. */
   static MenuScreen homeFor(Organization org, ServerPlayer player) {
      return org.kind() == Organization.Kind.COMPANY ? companyHome(player) : new MainScreen();
   }

   /** Con el libro de FancyMenu configurado, la compañía se abre por el campamento, que lleva las pestañas. */
   private static MenuScreen companyHome(ServerPlayer player) {
      boolean book = !com.warmod.fancymenu.MenuMirror.guiFor(player, CompanyBook.KEY_PREFIX + "campamento").isEmpty();
      return book ? new CompanyNexusScreen() : new CompanyMainScreen();
   }

   private NationMenu(
      int id,
      Inventory inventory,
      SimpleContainer container,
      WarState state,
      RegionPainter painter,
      ServerPlayer player,
      String orgId,
      Organization.Kind kind,
      MenuScreen screen,
      String originZoneId
   ) {
      super(net.minecraft.world.inventory.MenuType.GENERIC_9x6, id, inventory, container, ROWS);
      this.state = state;
      this.painter = painter;
      this.player = player;
      this.orgId = orgId;
      this.kind = kind;
      this.originZoneId = originZoneId;
      this.container = container;
      this.show(screen);
   }

   /** Para {@code fancyMenuScreens}: una clave por pantalla, {@code warmod:nacion/MainScreen}. */
   public String fancyMenuKey() {
      String base = this.kind == Organization.Kind.COMPANY ? "warmod:compania/" : "warmod:nacion/";
      return base + (this.screen == null ? "" : this.screen.fancyMenuKey());
   }

   /** Para {@code /pantalla texto}: lo escrito en la pantalla de FancyMenu, a la pantalla actual. */
   public void fancyMenuText(String text) {
      Organization org = this.organization();
      if (org != null && this.screen != null) {
         this.screen.onText(this, org, text, this.player);
      }
   }

   /** Para {@code /pantalla buscar}: lo escrito en el buscador de la pantalla de FancyMenu. */
   public void fancyMenuSearch(String text) {
      Organization org = this.organization();
      if (org != null && this.screen != null) {
         this.screen.onSearch(this, org, text, this.player);
      }
   }

   public WarState state() {
      return this.state;
   }

   /** El id de la nación desde la que se entró, para arrastrarlo al reabrir el menú. */
   public String originId() {
      return this.originZoneId;
   }

   /** La nación desde la que se entró aquí, si se vino de otra. */
   public Optional<Zone> origin() {
      return this.originZoneId == null ? Optional.empty() : this.state.zone(this.originZoneId);
   }

   /** El pincel de regiones, para que la pantalla de regiones pueda arrancarlo sin pasar por el chat. */
   public RegionPainter painter() {
      return this.painter;
   }

   public ServerPlayer player() {
      return this.player;
   }

   /** La organización sobre la que trabaja el menú, releída del estado por si ha cambiado bajo los pies. */
   public Organization organization() {
      return this.kind == Organization.Kind.COMPANY
         ? this.state.companies().byId(this.orgId).orElse(null)
         : this.state.zone(this.orgId).orElse(null);
   }

   /** La nación del menú, o null si es el de una compañía. */
   public Zone zone() {
      return this.organization() instanceof Zone zone ? zone : null;
   }

   /** La compañía del menú, o null si es el de una nación. */
   public Company company() {
      return this.organization() instanceof Company company ? company : null;
   }

   /** La portada de este menú: la de la nación o la de la compañía. */
   public MenuScreen home() {
      return this.kind == Organization.Kind.COMPANY ? companyHome(this.player) : new MainScreen();
   }

   public SimpleContainer container() {
      return this.container;
   }

   /** Cambia de pantalla y la pinta. */
   public void show(MenuScreen next) {
      this.screen = next;
      this.refresh();
   }

   /** Vuelve a pintar la pantalla actual, para reflejar un cambio recién hecho. */
   public void refresh() {
      Organization org = this.organization();
      if (org == null) {
         this.player.closeContainer();
         return;
      }

      for (int i = 0; i < SIZE; i++) {
         this.container.setItem(i, ItemStack.EMPTY);
      }

      this.screen.build(this, org);
      NationBook.remember(this);
      this.broadcastChanges();
   }

   @Override
   public void clicked(int slot, int button, ClickType input, Player who) {
      boolean inMenu = slot >= 0 && slot < SIZE;
      // En un menú de ejemplo no se aporta material: se perdería en una nación que no existe.
      if (inMenu && this.screen.isDepositSlot(slot) && who instanceof ServerPlayer clicker && DemoMenu.blocked(this.state, clicker)) {
         this.broadcastChanges();
         return;
      }

      if (inMenu && !this.screen.isDepositSlot(slot)) {
         Organization org = this.organization();
         if (org != null && who instanceof ServerPlayer clicker) {
            this.screen.onClick(this, org, slot, button, input, clicker);
         }

         this.broadcastChanges();
         return;
      }

      super.clicked(slot, button, input, who);
      if (inMenu) {
         this.screen.onDeposit(this, slot);
      }
   }

   /**
    * El shift+clic solo vale para las casillas de depósito. Vanilla lo usa para barrer objetos entre
    * el inventario y el contenedor, y aquí el contenedor son botones: sin esta atadura, un shift+clic
    * desde el inventario los pisaba, y otro sobre un botón se lo llevaba puesto.
    */
   @Override
   public ItemStack quickMoveStack(Player who, int index) {
      if (DemoMenu.is(this.state)) {
         return ItemStack.EMPTY;
      }

      boolean inMenu = index >= 0 && index < SIZE;
      if (inMenu && !this.screen.isDepositSlot(index)) {
         return ItemStack.EMPTY;
      }

      if (inMenu) {
         ItemStack moved = super.quickMoveStack(who, index);
         this.screen.onDeposit(this, index);
         return moved;
      }

      // Viene del inventario del jugador. Vanilla lo repartiría por todo el contenedor, botones
      // incluidos, así que el destino se acota a mano a las casillas de depósito.
      int first = -1;
      int last = -1;
      int count = 0;
      for (int i = 0; i < SIZE; i++) {
         if (this.screen.isDepositSlot(i)) {
            if (first < 0) {
               first = i;
            }

            last = i;
            count++;
         }
      }

      Slot from = this.slots.get(index);
      // Si alguna vez las casillas de depósito dejan de ir seguidas, mejor no mover nada que
      // arriesgarse a soltar el objeto encima de un botón.
      if (first < 0 || count != last - first + 1 || !from.hasItem()) {
         return ItemStack.EMPTY;
      }

      ItemStack stack = from.getItem();
      ItemStack before = stack.copy();
      if (!this.moveItemStackTo(stack, first, last + 1, false)) {
         return ItemStack.EMPTY;
      }

      from.setByPlayer(stack);
      for (int i = first; i <= last; i++) {
         this.screen.onDeposit(this, i);
      }

      return before;
   }

   @Override
   public void removed(Player who) {
      // Lo que quedara en las casillas de depósito vuelve a su dueño: el menú no guarda nada.
      if (who instanceof ServerPlayer p) {
         for (int i = 0; i < SIZE; i++) {
            if (this.screen.isDepositSlot(i)) {
               ItemStack left = this.container.removeItemNoUpdate(i);
               if (!left.isEmpty()) {
                  p.getInventory().placeItemBackInInventory(left);
               }
            }
         }
      }

      super.removed(who);
   }
}
