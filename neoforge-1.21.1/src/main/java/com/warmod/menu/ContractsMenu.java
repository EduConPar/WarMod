package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.contract.ContractService;
import com.warmod.domain.Company;
import com.warmod.domain.Contract;
import com.warmod.domain.ItemAmount;
import com.warmod.domain.Ledger;
import com.warmod.domain.Organization;
import com.warmod.domain.Zone;
import com.warmod.mail.MailAddress;
import com.warmod.mail.MailService;
import com.warmod.state.ContractBook;
import com.warmod.state.WarState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Los contratos de una nación o de una compañía: la lista, cada contrato con sus botones y la bandeja
 * de lo cobrado o reembolsado.
 *
 * <p>Los botones que no tienen vuelta atrás —aceptar, rechazar, liberar, cancelar, terminar— piden un
 * segundo clic.
 */
public class ContractsMenu extends ButtonMenu {
   private static final int PER_PAGE = 45;
   private static final int BACK = 45;
   private static final int FIND = 47;
   private static final int TRAY = 49;
   private static final int PREV = 52;
   private static final int NEXT = 53;
   // Detalle
   private static final int INFO = 4;
   private static final int MAIL = 22;
   private static final int LEFT = 29;
   private static final int LEFT_2 = 30;
   private static final int MIDDLE = 31;
   private static final int RIGHT = 33;
   private static final int DEPOSIT = 40;

   private enum Mode {
      LIST,
      DETAIL,
      TRAY
   }

   private final WarState state;
   private final String orgId;
   private final Contract.Side side;
   private final Runnable back;
   private Mode mode = Mode.LIST;

   /** Para {@code fancyMenuScreens}: {@code warmod:contratos/list}, {@code /detail} o {@code /tray}. */
   public String fancyMenuKey() {
      return "warmod:contratos/" + this.mode.name().toLowerCase(java.util.Locale.ROOT);
   }
   private String contractId;

   /** ¿Son los contratos de una compañía (y no los de una nación)? */
   public boolean ofCompany() {
      return this.side == Contract.Side.COMPANY;
   }
   private int page;
   private int armed = -1;
   private List<Contract> shownContracts = List.of();
   private List<ItemAmount> shownTray = List.of();

   public static void open(ServerPlayer player, WarState state, Organization org, Runnable back) {
      Contract.Side side = org instanceof Zone ? Contract.Side.NATION : Contract.Side.COMPANY;
      String id = org.id();
      ButtonMenu.open(player, Msg.raw("warmod.ui.contracts.1") + org.displayName(), (menuId, inv, c, p) -> new ContractsMenu(menuId, inv, c, p, state, id, side, back));
   }

   /** Abre directamente un contrato. */
   public static void openContract(ServerPlayer player, WarState state, Organization org, String contractId, Runnable back) {
      Contract.Side side = org instanceof Zone ? Contract.Side.NATION : Contract.Side.COMPANY;
      String id = org.id();
      ButtonMenu.open(player, Msg.raw("warmod.ui.contracts.1") + org.displayName(), (menuId, inv, c, p) -> {
         ContractsMenu menu = new ContractsMenu(menuId, inv, c, p, state, id, side, back);
         menu.mode = Mode.DETAIL;
         menu.contractId = contractId;
         return menu;
      });
   }

   private ContractsMenu(int id, Inventory inventory, SimpleContainer container, ServerPlayer player, WarState state, String orgId,
                         Contract.Side side, Runnable back) {
      super(id, inventory, container, player);
      this.state = state;
      this.orgId = orgId;
      this.side = side;
      this.back = back;
   }

   private Optional<Organization> org() {
      return this.side == Contract.Side.NATION
         ? this.state.zone(this.orgId).map(z -> (Organization)z)
         : this.state.companies().byId(this.orgId).map(c -> (Organization)c);
   }

   private boolean allowed(Organization org) {
      ContractService contracts = ContractService.get();
      return org instanceof Zone zone ? contracts.canContractFor(this.player.getUUID(), zone) : contracts.canContractFor(this.player.getUUID(), (Company)org);
   }

   private String trayKey() {
      return this.side == Contract.Side.NATION ? ContractBook.nationKey(this.orgId) : ContractBook.companyKey(this.orgId);
   }

   private void reopenHere() {
      Runnable back = this.back;
      this.org().ifPresent(org -> open(this.player, this.state, org, back));
   }

   @Override
   protected void build() {
      Optional<Organization> org = this.org();
      if (org.isEmpty() || !this.allowed(org.get())) {
         this.player.closeContainer();
         return;
      }

      switch (this.mode) {
         case LIST -> this.buildList(org.get());
         case DETAIL -> this.buildDetail(org.get());
         case TRAY -> this.buildTray();
      }
   }

   // --- lista ------------------------------------------------------------------------------------

   private List<Contract> contracts() {
      List<Contract> all = new ArrayList<>(this.side == Contract.Side.NATION
         ? this.state.contracts().ofNation(this.orgId)
         : this.state.contracts().ofCompany(this.orgId));
      all.sort(Comparator.comparingInt((Contract c) -> this.priority(c)).thenComparing(c -> -c.terms().at));
      return all;
   }

   private int priority(Contract contract) {
      if (contract.status == Contract.Status.NEGOTIATING) {
         return contract.turn() == this.side ? 0 : 1;
      }

      return contract.status == Contract.Status.ACTIVE ? 2 : 3;
   }

   private void buildList(Organization org) {
      clear(0, PER_PAGE);
      List<Contract> all = this.contracts();
      int pages = Math.max(1, (all.size() + PER_PAGE - 1) / PER_PAGE);
      this.page = Math.min(this.page, pages - 1);
      this.shownContracts = all.subList(this.page * PER_PAGE, Math.min(all.size(), (this.page + 1) * PER_PAGE));
      for (int i = 0; i < this.shownContracts.size(); i++) {
         set(i, this.contractIcon(this.shownContracts.get(i), true));
      }

      if (this.back != null) {
         set(BACK, Icons.back());
      }

      set(FIND, this.side == Contract.Side.NATION
         ? Icons.of(Items.IRON_SWORD, Msg.raw("warmod.ui.contracts.2"), Msg.raw("warmod.ui.contracts.3"), "", Msg.raw("warmod.ui.contracts.4"))
         : Icons.of(Items.WRITABLE_BOOK, Msg.raw("warmod.ui.contracts.5"), Msg.raw("warmod.ui.contracts.6"), "", Msg.raw("warmod.ui.contracts.7")));
      int trayItems = Ledger.total(this.state.contracts().tray(this.trayKey()));
      set(TRAY, Icons.of(trayItems > 0 ? Items.CHEST : Items.BARREL,
         this.side == Contract.Side.NATION ? Msg.raw("warmod.ui.contracts.8") : Msg.raw("warmod.ui.contracts.9"),
         trayItems > 0 ? "§f" + trayItems + Msg.raw("warmod.ui.contracts.10") : Msg.raw("warmod.ui.contracts.11"),
         this.side == Contract.Side.NATION ? Msg.raw("warmod.ui.contracts.12") : Msg.raw("warmod.ui.contracts.13"),
         "", Msg.raw("warmod.ui.contracts.14")));
      if (this.page > 0) {
         set(PREV, Icons.of(Items.ARROW, Msg.raw("warmod.ui.contracts.15")));
      }

      if (this.page < pages - 1) {
         set(NEXT, Icons.of(Items.ARROW, Msg.raw("warmod.ui.contracts.16")));
      }
   }

   private ItemStack contractIcon(Contract contract, boolean forList) {
      ContractService contracts = ContractService.get();
      String other = this.side == Contract.Side.NATION ? "⚔ " + contracts.companyName(contract) : "⚐ " + contracts.nationName(contract);
      List<String> lore = new ArrayList<>();
      lore.add("§8" + contract.id);
      lore.add(this.statusLine(contract));
      lore.add("");
      lore.add("§7" + contracts.termsText(contract.terms(), this.player.registryAccess()));
      if (!contract.escrow.isEmpty()) {
         lore.add(Msg.raw("warmod.ui.contracts.17") + ContractService.describe(contract.escrow, this.player.registryAccess()));
      }

      if (contract.isPermanentActive()) {
         long now = System.currentTimeMillis();
         lore.add(Msg.raw("warmod.ui.contracts.18") + com.warmod.company.CompanyService.remaining(contract.nextChargeAt, now));
         if (contract.graceUntil > 0L) {
            lore.add(Msg.raw("warmod.ui.contracts.19") + com.warmod.company.CompanyService.remaining(contract.graceUntil, now));
         }
      }

      if (contract.status.closed() && contract.endReason != null) {
         lore.add(Msg.raw("warmod.ui.contracts.20") + contract.endReason);
      }

      if (forList) {
         lore.add("");
         lore.add(Msg.raw("warmod.ui.contracts.21"));
      }

      ItemStack icon = switch (contract.status) {
         case NEGOTIATING -> contract.turn() == this.side ? new ItemStack(Items.WRITABLE_BOOK) : new ItemStack(Items.BOOK);
         case ACTIVE -> new ItemStack(contract.terms().type == Contract.Type.PERMANENT ? Items.SHIELD : Items.IRON_SWORD);
         default -> new ItemStack(Items.PAPER);
      };
      return Icons.titled(icon.getItem(), (contract.status.closed() ? "§7" : "§f") + other, lore);
   }

   private String statusLine(Contract contract) {
      return switch (contract.status) {
         case NEGOTIATING -> contract.turn() == this.side ? Msg.raw("warmod.ui.contracts.22") : Msg.raw("warmod.ui.contracts.23");
         case ACTIVE -> contract.awaitsRelease()
            ? (contract.battleServed ? Msg.raw("warmod.ui.contracts.24") : Msg.raw("warmod.ui.contracts.25"))
            : Msg.raw("warmod.ui.contracts.26");
         case COMPLETED -> Msg.raw("warmod.ui.contracts.27");
         case REJECTED -> Msg.raw("warmod.ui.contracts.28");
         case CANCELLED -> Msg.raw("warmod.ui.contracts.29");
         case ENDED -> Msg.raw("warmod.ui.contracts.30");
      };
   }

   // --- detalle ----------------------------------------------------------------------------------

   private void buildDetail(Organization org) {
      Optional<Contract> found = this.state.contracts().byId(this.contractId);
      if (found.isEmpty()) {
         this.mode = Mode.LIST;
         this.buildList(org);
         return;
      }

      Contract contract = found.get();
      ContractService contracts = ContractService.get();
      ItemStack info = this.contractIcon(contract, false);
      List<String> history = new ArrayList<>();
      int from = Math.max(0, contract.offers.size() - 4);
      for (int i = from; i < contract.offers.size(); i++) {
         Contract.Offer offer = contract.offers.get(i);
         history.add("§8" + (i + 1) + ". " + (offer.by == Contract.Side.NATION ? contracts.nationName(contract) : contracts.companyName(contract))
            + ": " + contracts.termsText(offer, this.player.registryAccess()));
      }

      set(INFO, info);
      set(13, Icons.titled(Items.MAP, Msg.raw("warmod.ui.contracts.31"), history));
      set(MAIL, Icons.of(Items.FEATHER, Msg.raw("warmod.ui.contracts.32"), Msg.raw("warmod.ui.contracts.33"), "", Msg.raw("warmod.ui.contracts.34")));

      if (contract.status == Contract.Status.NEGOTIATING) {
         if (contract.turn() == this.side) {
            List<ItemAmount> missing = ContractBook.missingToAccept(contract);
            set(LEFT, this.confirmable(LEFT, Items.LIME_CONCRETE, Msg.raw("warmod.ui.contracts.35"),
               missing.isEmpty() ? Msg.raw("warmod.ui.contracts.36") : this.side == Contract.Side.NATION
                  ? Msg.raw("warmod.ui.contracts.37") + ContractService.describe(missing, this.player.registryAccess())
                  : Msg.raw("warmod.ui.contracts.38") + ContractService.describe(missing, this.player.registryAccess())));
            set(MIDDLE, Icons.of(Items.WRITABLE_BOOK, Msg.raw("warmod.ui.contracts.39"), Msg.raw("warmod.ui.contracts.40"), "", Msg.raw("warmod.ui.contracts.34")));
            set(RIGHT, this.confirmable(RIGHT, Items.RED_CONCRETE, Msg.raw("warmod.ui.contracts.41"), Msg.raw("warmod.ui.contracts.42")));
         } else {
            set(MIDDLE, this.confirmable(MIDDLE, Items.BARRIER, Msg.raw("warmod.ui.contracts.43"), Msg.raw("warmod.ui.contracts.44")));
         }

         if (this.side == Contract.Side.NATION && !ContractBook.missingToAccept(contract).isEmpty()) {
            set(DEPOSIT, Icons.of(Items.HOPPER, Msg.raw("warmod.ui.contracts.45"),
               "§7" + ContractService.describe(ContractBook.missingToAccept(contract), this.player.registryAccess()),
               Msg.raw("warmod.ui.contracts.46"), "", Msg.raw("warmod.ui.contracts.47")));
         }
      } else if (contract.awaitsRelease() && this.side == Contract.Side.NATION) {
         set(LEFT, this.confirmable(LEFT, Items.EMERALD_BLOCK, Msg.raw("warmod.ui.contracts.48"), Msg.raw("warmod.ui.contracts.49")));
         set(RIGHT, this.confirmable(RIGHT, Items.REDSTONE_BLOCK, Msg.raw("warmod.ui.contracts.50"), Msg.raw("warmod.ui.contracts.51")));
      } else if (contract.isPermanentActive()) {
         if (this.side == Contract.Side.NATION) {
            set(LEFT, Icons.of(Items.GOLD_NUGGET, Msg.raw("warmod.ui.contracts.52"), Msg.raw("warmod.ui.contracts.53"), "", Msg.raw("warmod.ui.contracts.47")));
            set(LEFT_2, Icons.of(Items.GOLD_INGOT, Msg.raw("warmod.ui.contracts.54"), Msg.raw("warmod.ui.contracts.55"), "", Msg.raw("warmod.ui.contracts.47")));
         }

         set(RIGHT, this.confirmable(RIGHT, Items.RED_CONCRETE, Msg.raw("warmod.ui.contracts.56"),
            Msg.raw("warmod.ui.contracts.57"), Msg.raw("warmod.ui.contracts.58")));
      }

      set(BACK, Icons.back());
   }

   private ItemStack confirmable(int slot, net.minecraft.world.item.Item item, String name, String... lore) {
      List<String> lines = new ArrayList<>(List.of(lore));
      lines.add("");
      lines.add(this.armed == slot ? Msg.raw("warmod.ui.contracts.59") : Msg.raw("warmod.ui.contracts.34"));
      return Icons.titled(item, this.armed == slot ? Msg.raw("warmod.ui.contracts.60") + name : name, lines);
   }

   // --- bandeja ----------------------------------------------------------------------------------

   private void buildTray() {
      clear(0, PER_PAGE);
      List<ItemAmount> tray = this.state.contracts().tray(this.trayKey());
      this.shownTray = new ArrayList<>(tray.subList(0, Math.min(PER_PAGE, tray.size())));
      for (int i = 0; i < this.shownTray.size(); i++) {
         ItemAmount amount = this.shownTray.get(i);
         ItemStack sample = ContractService.sample(amount, this.player.registryAccess());
         if (sample.isEmpty()) {
            continue;
         }

         ItemStack shown = sample.copyWithCount(Math.min(amount.count, sample.getMaxStackSize()));
         shown.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(
            net.minecraft.network.chat.Component.literal("§f×" + amount.count),
            net.minecraft.network.chat.Component.literal(Msg.raw("warmod.ui.contracts.61")))));
         set(i, shown);
      }

      set(BACK, Icons.back());
   }

   // --- clics ------------------------------------------------------------------------------------

   @Override
   protected void onClick(int slot, int button, ClickType type) {
      Optional<Organization> org = this.org();
      if (org.isEmpty() || !this.allowed(org.get())) {
         this.player.closeContainer();
         return;
      }

      switch (this.mode) {
         case LIST -> this.clickList(org.get(), slot);
         case DETAIL -> this.clickDetail(org.get(), slot);
         case TRAY -> this.clickTray(slot, type);
      }
   }

   private void clickList(Organization org, int slot) {
      if (slot < this.shownContracts.size()) {
         this.mode = Mode.DETAIL;
         this.contractId = this.shownContracts.get(slot).id;
         this.armed = -1;
         this.refresh();
         return;
      }

      switch (slot) {
         case BACK -> {
            if (this.back != null) {
               this.back.run();
            }
         }
         case TRAY -> {
            this.mode = Mode.TRAY;
            this.refresh();
         }
         case PREV -> {
            this.page = Math.max(0, this.page - 1);
            this.refresh();
         }
         case NEXT -> {
            this.page++;
            this.refresh();
         }
         case FIND -> {
            Runnable here = this::reopenHere;
            if (org instanceof Zone zone) {
               MercenariesMenu.open(this.player, this.state, zone, here);
            } else {
               TextPrompt.openInBook(this.player, Msg.raw("warmod.ui.contracts.62"), "", List.of(Msg.raw("warmod.ui.contracts.63")), name -> {
                  Optional<Zone> nation = this.state.resolveZone(name.trim());
                  if (nation.isEmpty()) {
                     this.player.sendSystemMessage(com.warmod.i18n.Msg.err("warmod.err.no_zone", name.trim()));
                     here.run();
                     return;
                  }

                  OfferMenu.open(this.player, this.state, nation.get().id, this.orgId, Contract.Side.COMPANY, null, null, here);
               }, here);
            }
         }
         default -> {
         }
      }
   }

   private void clickDetail(Organization org, int slot) {
      Optional<Contract> found = this.state.contracts().byId(this.contractId);
      if (slot == BACK || found.isEmpty()) {
         this.mode = Mode.LIST;
         this.armed = -1;
         this.refresh();
         return;
      }

      Contract contract = found.get();
      ContractService contracts = ContractService.get();
      boolean myTurn = contract.status == Contract.Status.NEGOTIATING && contract.turn() == this.side;
      boolean employerHolds = contract.awaitsRelease() && this.side == Contract.Side.NATION;
      boolean destructive = slot == LEFT && (myTurn || employerHolds)
         || slot == RIGHT && (myTurn || employerHolds || contract.isPermanentActive())
         || slot == MIDDLE && contract.status == Contract.Status.NEGOTIATING && !myTurn;
      if (destructive && this.armed != slot) {
         this.armed = slot;
         this.refresh();
         return;
      }

      this.armed = -1;
      switch (slot) {
         case MAIL -> {
            MailAddress self = this.side == Contract.Side.NATION ? MailAddress.nation(this.orgId) : MailAddress.company(this.orgId);
            MailAddress other = this.side == Contract.Side.NATION ? MailAddress.company(contract.companyId) : MailAddress.nation(contract.nationId);
            MailAddress as = MailService.get().canUse(this.player.getUUID(), self) ? self : null;
            this.player.closeContainer();
            MailService.openChat(this.player, MailService.writeCommand(other, as));
            return;
         }
         case LEFT -> {
            if (contract.status == Contract.Status.NEGOTIATING && contract.turn() == this.side) {
               contracts.accept(this.player, contract);
            } else if (contract.awaitsRelease()) {
               contracts.release(this.player, contract);
            } else if (contract.isPermanentActive()) {
               contracts.fund(this.player, contract, 1);
            }
         }
         case LEFT_2 -> {
            if (contract.isPermanentActive()) {
               contracts.fund(this.player, contract, 4);
            }
         }
         case MIDDLE -> {
            if (contract.status == Contract.Status.NEGOTIATING && contract.turn() == this.side) {
               String id = contract.id;
               Runnable back = () -> openContract(this.player, this.state, org, id, this.back);
               OfferMenu.open(this.player, this.state, contract.nationId, contract.companyId, this.side, id, contract.terms(), back);
               return;
            }

            if (contract.status == Contract.Status.NEGOTIATING) {
               contracts.withdraw(this.player, contract);
            }
         }
         case RIGHT -> {
            if (contract.status == Contract.Status.NEGOTIATING) {
               contracts.reject(this.player, contract);
            } else if (contract.awaitsRelease()) {
               contracts.cancelHeld(this.player, contract);
            } else if (contract.isPermanentActive()) {
               contracts.terminate(this.player, contract);
            }
         }
         case DEPOSIT -> contracts.depositMissing(this.player, contract);
         default -> {
         }
      }

      this.refresh();
   }

   private void clickTray(int slot, ClickType type) {
      if (slot == BACK) {
         this.mode = Mode.LIST;
         this.refresh();
         return;
      }

      if (slot >= this.shownTray.size()) {
         return;
      }

      ItemAmount amount = this.shownTray.get(slot);
      ItemStack sample = ContractService.sample(amount, this.player.registryAccess());
      int wanted = type == ClickType.QUICK_MOVE ? amount.count : Math.min(amount.count, Math.max(1, sample.getMaxStackSize()));
      // Primero sale de la bandeja y luego se da: si no cabe, lo que sobra vuelve. Nunca al revés.
      int taken = this.state.contracts().takeFromTray(this.trayKey(), amount.item, wanted);
      int given = ContractService.give(this.player, new ItemAmount(amount.item, taken), taken);
      this.state.contracts().putBack(this.trayKey(), amount.item, taken - given);
      this.refresh();
   }
}
