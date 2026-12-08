package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.WarMod;
import com.warmod.contract.ContractService;
import com.warmod.domain.Company;
import com.warmod.domain.Contract;
import com.warmod.domain.ItemAmount;
import com.warmod.domain.War;
import com.warmod.domain.Zone;
import com.warmod.state.WarState;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Redactar una oferta o una contraoferta: tipo, forma de pago, guerra o periodo, nota y precio.
 *
 * <p>El precio se marca con muestras: clic con un objeto en el cursor pone esa cantidad, clic derecho
 * suma uno, y con el cursor vacío se quita o se resta. Las muestras no gastan nada; lo que haya que
 * pagar se saca del inventario al enviar o al aceptar, según toque.
 */
public class OfferMenu extends ButtonMenu {
   private static final int TYPE = 1;
   private static final int PAYMENT = 3;
   private static final int WAR_OR_PERIOD = 5;
   private static final int NOTE = 7;
   private static final int PRICE_LABEL = 13;
   private static final int PRICE_FIRST = 18;
   private static final int PRICE_LAST = 35;
   private static final int BACK = 45;
   private static final int SUMMARY = 49;
   private static final int SEND = 53;
   private static final double[] PERIODS = {1, 3, 7, 14, 30};
   /** Clave de {@code custom_data}, en el resumen: lo elegido, para la página del libro. */
   public static final String STATE = "warmod_oferta";

   private final WarState state;
   private final String nationId;
   private final String companyId;
   private final Contract.Side by;
   /** Si es una contraoferta, a qué contrato. */
   private final String contractId;
   private final Contract.Offer draft;
   private final List<ItemStack> price = new ArrayList<>();
   private final Runnable back;

   public static void open(ServerPlayer player, WarState state, String nationId, String companyId, Contract.Side by, String contractId,
                           Contract.Offer draft, Runnable back) {
      ButtonMenu.open(player, contractId == null ? Msg.raw("warmod.ui.offer.1") : Msg.raw("warmod.ui.offer.2") + contractId,
         (id, inv, c, p) -> new OfferMenu(id, inv, c, p, state, nationId, companyId, by, contractId, draft, back));
   }

   private OfferMenu(int id, Inventory inventory, SimpleContainer container, ServerPlayer player, WarState state, String nationId, String companyId,
                     Contract.Side by, String contractId, Contract.Offer draft, Runnable back) {
      super(id, inventory, container, player);
      this.state = state;
      this.nationId = nationId;
      this.companyId = companyId;
      this.by = by;
      this.contractId = contractId;
      this.draft = draft == null ? new Contract.Offer() : draft.copy();
      this.draft.by = by;
      this.back = back;
      for (ItemAmount amount : this.draft.price) {
         ItemStack sample = ContractService.sample(amount, player.registryAccess());
         if (!sample.isEmpty()) {
            this.price.add(sample.copyWithCount(amount.count));
         }
      }
   }

   private void syncDraft() {
      this.draft.price = ContractService.amountsOf(this.price, this.player.registryAccess());
   }

   private Optional<Zone> nation() {
      return this.state.zone(this.nationId);
   }

   @Override
   protected void build() {
      ContractService contracts = ContractService.get();
      Optional<Zone> nation = this.nation();
      Optional<Company> company = this.state.companies().byId(this.companyId);
      if (nation.isEmpty() || company.isEmpty()) {
         this.player.closeContainer();
         return;
      }

      set(TYPE, switch (this.draft.type) {
         case BATTLE -> Icons.of(Items.IRON_SWORD, Msg.raw("warmod.ui.offer.3"),
            Msg.raw("warmod.ui.offer.4"),
            Msg.raw("warmod.ui.offer.5"), "", Msg.raw("warmod.ui.offer.6"));
         case PERMANENT -> Icons.of(Items.SHIELD, Msg.raw("warmod.ui.offer.7"),
            Msg.raw("warmod.ui.offer.8"),
            Msg.raw("warmod.ui.offer.9"),
            Msg.raw("warmod.ui.offer.10"),
            Msg.raw("warmod.ui.offer.11"), "", Msg.raw("warmod.ui.offer.6"));
         case ERRAND -> Icons.of(Items.PAPER, Msg.raw("warmod.ui.offer.12"),
            Msg.raw("warmod.ui.offer.13"),
            Msg.raw("warmod.ui.offer.14"), "", Msg.raw("warmod.ui.offer.6"));
      });

      if (this.draft.type != Contract.Type.PERMANENT) {
         boolean held = this.draft.payment == Contract.Payment.HELD;
         set(PAYMENT, Icons.of(held ? Items.ENDER_CHEST : Items.GOLD_INGOT, held ? Msg.raw("warmod.ui.offer.15") : Msg.raw("warmod.ui.offer.16"),
            held ? Msg.raw("warmod.ui.offer.17") : Msg.raw("warmod.ui.offer.18"),
            held ? Msg.raw("warmod.ui.offer.19") : "",
            this.by == Contract.Side.NATION && held && this.contractId == null ? Msg.raw("warmod.ui.offer.20") : "",
            "", Msg.raw("warmod.ui.offer.21")));
      }

      if (this.draft.type == Contract.Type.BATTLE) {
         List<War> wars = contracts.warsOf(nation.get());
         if (this.draft.warId == null && !wars.isEmpty()) {
            this.draft.warId = wars.get(0).id;
         }

         set(WAR_OR_PERIOD, Icons.of(Items.FIRE_CHARGE, Msg.raw("warmod.ui.offer.22") + contracts.warLabel(this.draft.warId),
            wars.isEmpty() ? "§c" + nation.get().displayName + Msg.raw("warmod.ui.offer.23") : "§7" + wars.size() + Msg.raw("warmod.ui.offer.24"),
            Msg.raw("warmod.ui.offer.25"), "", Msg.raw("warmod.ui.offer.26")));
      } else if (this.draft.type == Contract.Type.PERMANENT) {
         set(WAR_OR_PERIOD, Icons.of(Items.CLOCK, Msg.raw("warmod.ui.offer.27") + ContractService.formatDays(this.draft.periodDays) + Msg.raw("warmod.ui.offer.28"),
            Msg.raw("warmod.ui.offer.29"), "", Msg.raw("warmod.ui.offer.30")));
      }

      set(NOTE, Icons.of(Items.NAME_TAG, Msg.raw("warmod.ui.offer.31"),
         this.draft.note.isBlank() ? Msg.raw("warmod.ui.offer.32") : "§7«" + this.draft.note + "»",
         "", Msg.raw("warmod.ui.offer.33")));

      set(PRICE_LABEL, Icons.of(Items.EMERALD, Msg.raw("warmod.ui.offer.34") + (this.draft.type == Contract.Type.PERMANENT ? Msg.raw("warmod.ui.offer.35") : ""),
         Msg.raw("warmod.ui.offer.36"),
         Msg.raw("warmod.ui.offer.37"),
         Msg.raw("warmod.ui.offer.38"),
         Msg.raw("warmod.ui.offer.39"),
         Msg.raw("warmod.ui.offer.40"),
         Msg.raw("warmod.ui.offer.41")));
      clear(PRICE_FIRST, PRICE_LAST + 1);
      for (int i = 0; i < this.price.size() && PRICE_FIRST + i <= PRICE_LAST; i++) {
         ItemStack shown = this.price.get(i).copy();
         int count = shown.getCount();
         shown.setCount(Math.min(count, shown.getMaxStackSize()));
         List<String> lore = new ArrayList<>();
         lore.add("§f×" + count);
         shown.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(
            lore.stream().<net.minecraft.network.chat.Component>map(net.minecraft.network.chat.Component::literal).toList()));
         set(PRICE_FIRST + i, shown);
      }

      this.syncDraft();
      set(BACK, Icons.back());
      ItemStack summary = Icons.titled(Items.BOOK, "§f" + nation.get().displayName + " ⇄ " + company.get().displayName,
         List.of("§7" + contracts.termsText(this.draft, this.player.registryAccess())));
      // Para el libro: tipo, pago, periodo, cuántas guerras hay, si es contraoferta y si al enviar se deposita.
      String chosen = this.draft.type.name() + "|" + this.draft.payment.name() + "|" + (int)this.draft.periodDays + "|"
         + contracts.warsOf(nation.get()).size() + "|" + (this.contractId == null ? 0 : 1) + "|"
         + (this.by == Contract.Side.NATION && this.contractId == null ? 1 : 0);
      com.warmod.fancymenu.MenuMirror.withData(summary, STATE, chosen);
      com.warmod.fancymenu.MenuMirror.withData(summary, STATE + "_guerra", contracts.warLabel(this.draft.warId));
      com.warmod.fancymenu.MenuMirror.withData(summary, STATE + "_nota", this.draft.note);
      set(SUMMARY, summary);
      set(SEND, Icons.of(Items.LIME_CONCRETE, this.contractId == null ? Msg.raw("warmod.ui.offer.42") : Msg.raw("warmod.ui.offer.43"),
         Msg.raw("warmod.ui.offer.44"), Msg.raw("warmod.ui.offer.45"), "", Msg.raw("warmod.ui.offer.46")));
   }

   @Override
   protected void onClick(int slot, int button, ClickType type) {
      if (slot >= PRICE_FIRST && slot <= PRICE_LAST) {
         this.editPrice(slot - PRICE_FIRST, button);
         this.refresh();
         return;
      }

      switch (slot) {
         case TYPE -> {
            Contract.Type[] types = Contract.Type.values();
            this.draft.type = types[(this.draft.type.ordinal() + 1) % types.length];
            this.refresh();
         }
         case PAYMENT -> {
            if (this.draft.type != Contract.Type.PERMANENT) {
               this.draft.payment = this.draft.payment == Contract.Payment.HELD ? Contract.Payment.UPFRONT : Contract.Payment.HELD;
               this.refresh();
            }
         }
         case WAR_OR_PERIOD -> {
            this.cycleWarOrPeriod();
            this.refresh();
         }
         case NOTE -> {
            this.syncDraft();
            Runnable reopen = () -> open(this.player, this.state, this.nationId, this.companyId, this.by, this.contractId, this.draft, this.back);
            TextPrompt.open(this.player, Msg.raw("warmod.ui.offer.47"), this.draft.note, List.of(Msg.raw("warmod.ui.offer.48")), text -> {
               this.draft.note = text.length() > 200 ? text.substring(0, 200) : text;
               reopen.run();
            }, reopen);
         }
         case BACK -> {
            if (this.back != null) {
               this.back.run();
            } else {
               this.player.closeContainer();
            }
         }
         case SEND -> this.send();
         default -> {
         }
      }
   }

   /** ¿La redacta la compañía? Entonces las pestañas del libro son las suyas. */
   public boolean ofCompany() {
      return this.by == Contract.Side.COMPANY;
   }

   /**
    * Lo que elige la página del libro, sin pasar por los botones del cofre: {@code tipo <tipo>},
    * {@code pago <forma>}, {@code periodo <días>}, {@code guerra <1|-1>} y {@code nota [texto]}.
    */
   public void fancyMenuText(String text) {
      String[] parts = text.trim().split(" ", 2);
      String value = parts.length > 1 ? parts[1].trim() : "";
      switch (parts[0]) {
         case "tipo" -> {
            for (Contract.Type type : Contract.Type.values()) {
               if (type.name().equalsIgnoreCase(value)) {
                  this.draft.type = type;
               }
            }
         }
         case "pago" -> {
            for (Contract.Payment payment : Contract.Payment.values()) {
               if (payment.name().equalsIgnoreCase(value) && this.draft.type != Contract.Type.PERMANENT) {
                  this.draft.payment = payment;
               }
            }
         }
         case "periodo" -> {
            for (double period : PERIODS) {
               if (String.valueOf((int)period).equals(value)) {
                  this.draft.periodDays = period;
               }
            }
         }
         case "guerra" -> {
            if (this.draft.type == Contract.Type.BATTLE) {
               this.cycleWarOrPeriod(value.startsWith("-") ? -1 : 1);
            }
         }
         case "nota" -> this.draft.note = value.length() > 200 ? value.substring(0, 200) : value;
         default -> {
            return;
         }
      }

      this.refresh();
   }

   private void cycleWarOrPeriod() {
      this.cycleWarOrPeriod(1);
   }

   private void cycleWarOrPeriod(int step) {
      if (this.draft.type == Contract.Type.BATTLE) {
         List<War> wars = this.nation().map(n -> ContractService.get().warsOf(n)).orElse(List.of());
         if (wars.isEmpty()) {
            return;
         }

         int index = 0;
         for (int i = 0; i < wars.size(); i++) {
            if (wars.get(i).id.equals(this.draft.warId)) {
               index = Math.floorMod(i + step, wars.size());
            }
         }

         this.draft.warId = wars.get(index).id;
      } else if (this.draft.type == Contract.Type.PERMANENT) {
         int index = 0;
         for (int i = 0; i < PERIODS.length; i++) {
            if (PERIODS[i] == this.draft.periodDays) {
               index = Math.floorMod(i + step, PERIODS.length);
            }
         }

         this.draft.periodDays = PERIODS[index];
      }
   }

   private void editPrice(int index, int button) {
      ItemStack carried = this.getCarried();
      if (!carried.isEmpty()) {
         int existing = -1;
         for (int i = 0; i < this.price.size(); i++) {
            if (ItemStack.isSameItemSameComponents(this.price.get(i), carried)) {
               existing = i;
            }
         }

         if (existing >= 0) {
            ItemStack stack = this.price.get(existing);
            stack.setCount(Math.min(99_999, button == 1 ? stack.getCount() + 1 : carried.getCount()));
         } else if (this.price.size() <= PRICE_LAST - PRICE_FIRST) {
            this.price.add(carried.copyWithCount(button == 1 ? 1 : carried.getCount()));
         }

         return;
      }

      if (index >= this.price.size()) {
         return;
      }

      ItemStack stack = this.price.get(index);
      if (button == 1 && stack.getCount() > 1) {
         stack.setCount(stack.getCount() - 1);
      } else {
         this.price.remove(index);
      }
   }

   private void send() {
      this.syncDraft();
      ContractService contracts = ContractService.get();
      Optional<Zone> nation = this.nation();
      Optional<Company> company = this.state.companies().byId(this.companyId);
      if (nation.isEmpty() || company.isEmpty()) {
         this.player.closeContainer();
         return;
      }

      Contract.Offer offer = this.draft.copy();
      offer.by = this.by;
      boolean sent;
      if (this.contractId == null) {
         sent = contracts.open(this.player, nation.get(), company.get(), offer).isPresent();
      } else {
         sent = this.state.contracts().byId(this.contractId).map(c -> contracts.counter(this.player, c, offer)).orElse(false);
      }

      if (sent) {
         if (this.back != null) {
            this.back.run();
         } else {
            this.player.closeContainer();
         }
      } else {
         WarMod.LOGGER.debug("Oferta de {} no enviada", this.player.getGameProfile().getName());
      }
   }
}
