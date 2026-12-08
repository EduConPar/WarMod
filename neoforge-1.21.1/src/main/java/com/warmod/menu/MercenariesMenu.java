package com.warmod.menu;

import com.warmod.i18n.Msg;
import com.warmod.contract.ContractService;
import com.warmod.domain.Company;
import com.warmod.domain.Contract;
import com.warmod.domain.Zone;
import com.warmod.mail.MailAddress;
import com.warmod.mail.MailService;
import com.warmod.state.WarState;
import com.warmod.util.PlayerNames;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * El tablón de mercenarios: el estandarte de cada compañía del servidor.
 *
 * <p>Clic izquierdo enseña quién la forma; clic derecho lleva a escribirles: en el libro, al correo de
 * la nación con la carta ya dirigida; en el cofre, deja el chat listo. Desde el
 * menú de una nación, quien lleva sus contratos puede además ofrecerles uno con shift+clic.
 */
public class MercenariesMenu extends ButtonMenu {
   private static final int PER_PAGE = 45;
   private static final int BACK = 45;
   private static final int PREV = 48;
   private static final int INFO = 49;
   private static final int NEXT = 50;
   /** Clave de {@code custom_data}, en la casilla del pie: "0" si quien mira no puede escribir en nombre de su nación. */
   public static final String MAIL = "warmod_mercenarios_correo";

   private final WarState state;
   /** La nación desde la que se mira, si se mira desde una. */
   private final String nationId;
   private final Runnable back;
   private int page;
   /** Si no es null, se están enseñando los miembros de esa compañía. */
   private String viewing;
   private List<Company> shown = List.of();

   public static void open(ServerPlayer player, WarState state, Zone nation, Runnable back) {
      String nationId = nation == null ? null : nation.id;
      ButtonMenu.open(player, Msg.raw("warmod.ui.mercenaries.1"), (id, inv, c, p) -> new MercenariesMenu(id, inv, c, p, state, nationId, back));
   }

   private MercenariesMenu(int id, Inventory inventory, SimpleContainer container, ServerPlayer player, WarState state, String nationId, Runnable back) {
      super(id, inventory, container, player);
      this.state = state;
      this.nationId = nationId;
      this.back = back;
   }

   private Optional<Zone> nation() {
      return this.nationId == null ? Optional.empty() : this.state.zone(this.nationId);
   }

   private boolean canOffer() {
      return this.nation().map(n -> ContractService.get().canContractFor(this.player.getUUID(), n)).orElse(false);
   }

   /** ¿Lleva quien mira el correo de esa nación? */
   private boolean canMail(Zone nation) {
      return com.warmod.protection.Protection.hasPermission(this.state, nation, this.player.getUUID(), com.warmod.domain.NationPermission.MAIL);
   }

   /** Cuántos son y, si la tiene, con quién está en permanencia. Dónde acampa no se le dice a nadie. */
   private List<String> facts(Company company, int people) {
      List<String> lore = new ArrayList<>();
      lore.add("§7" + people + Msg.raw("warmod.ui.mercenaries.2"));
      this.state.contracts().permanentOf(company.id)
         .ifPresent(c -> lore.add(Msg.raw("warmod.ui.mercenaries.5") + ContractService.get().nationName(c)));
      return lore;
   }

   @Override
   protected void build() {
      if (this.viewing != null) {
         Optional<Company> company = this.state.companies().byId(this.viewing);
         if (company.isPresent()) {
            this.buildMembers(company.get());
            return;
         }

         this.viewing = null;
      }

      clear(0, PER_PAGE);
      List<Company> all = new ArrayList<>(this.state.companies().all());
      all.sort(Comparator.comparing((Company c) -> c.displayName.toLowerCase()));
      int pages = Math.max(1, (all.size() + PER_PAGE - 1) / PER_PAGE);
      this.page = Math.min(this.page, pages - 1);
      this.shown = all.subList(this.page * PER_PAGE, Math.min(all.size(), (this.page + 1) * PER_PAGE));
      boolean canOffer = this.canOffer();
      for (int i = 0; i < this.shown.size(); i++) {
         Company company = this.shown.get(i);
         List<String> lore = this.facts(company, company.everyone().size());
         this.nation().ifPresent(n -> {
            long open = this.state.contracts().ofCompany(company.id).stream()
               .filter(c -> c.nationId.equals(n.id) && !c.status.closed()).count();
            if (open > 0) {
               lore.add("§e" + open + Msg.raw("warmod.ui.mercenaries.6") + n.displayName);
            }
         });
         lore.add("");
         lore.add(Msg.raw("warmod.ui.mercenaries.7"));
         lore.add(Msg.raw("warmod.ui.mercenaries.8"));
         if (canOffer) {
            lore.add(Msg.raw("warmod.ui.mercenaries.9"));
         }

         set(i, CompanyBook.withNexusBanner(Icons.banner(company.banner, this.player.level().registryAccess(), "§f⚔ " + company.displayName, lore), company));
      }

      if (this.back != null) {
         set(BACK, Icons.back());
      }

      if (this.page > 0) {
         set(PREV, Icons.of(Items.ARROW, Msg.raw("warmod.ui.mercenaries.10")));
      }

      if (this.page < pages - 1) {
         set(NEXT, Icons.of(Items.ARROW, Msg.raw("warmod.ui.mercenaries.11")));
      }

      ItemStack info = Icons.of(Items.IRON_SWORD, Msg.raw("warmod.ui.mercenaries.12"), "§7" + all.size() + Msg.raw("warmod.ui.mercenaries.13"),
         Msg.raw("warmod.ui.mercenaries.14"));
      // En el libro se les escribe desde el correo de la nación: hace falta llevarlo.
      set(INFO, com.warmod.fancymenu.MenuMirror.withData(info, MAIL, this.nation().map(this::canMail).orElse(true) ? "1" : "0"));
   }

   private void buildMembers(Company company) {
      clear(0, PER_PAGE);
      List<UUID> people = new ArrayList<>(company.leaders);
      company.members.stream().filter(m -> !company.leaders.contains(m)).forEach(people::add);
      var server = this.player.level().getServer();
      for (int i = 0; i < people.size() && i < PER_PAGE; i++) {
         UUID member = people.get(i);
         set(i, Icons.playerHead(member, PlayerNames.chatName(server, member), List.of(company.roleOf(member).coloured())));
      }

      set(INFO, CompanyBook.withNexusBanner(Icons.banner(company.banner, this.player.level().registryAccess(), "§f⚔ " + company.displayName,
         this.facts(company, people.size())), company));
      set(BACK, Icons.back());
   }

   @Override
   protected void onClick(int slot, int button, ClickType type) {
      if (this.viewing != null) {
         if (slot == BACK) {
            this.viewing = null;
            this.refresh();
         }

         return;
      }

      if (slot < this.shown.size()) {
         Company company = this.shown.get(slot);
         if (type == ClickType.QUICK_MOVE && this.canOffer()) {
            Zone nation = this.nation().orElseThrow();
            Runnable here = () -> open(this.player, this.state, this.state.zone(this.nationId).orElse(null), this.back);
            OfferMenu.open(this.player, this.state, nation.id, company.id, Contract.Side.NATION, null, null, here);
            return;
         }

         if (button == 1) {
            // En el libro, escribirles es una carta nueva en el correo de la nación, ya dirigida a ellos.
            Optional<Zone> from = this.nation();
            if (from.isPresent() && com.warmod.fancymenu.MenuMirror.inNativeBook(this.player)) {
               if (!this.canMail(from.get()) || NationBook.writeTo(this.player, from.get(), MailAddress.company(company.id))) {
                  return;
               }
            }

            MailAddress as = this.nation().map(n -> MailAddress.nation(n.id))
               .filter(a -> MailService.get().canUse(this.player.getUUID(), a))
               .orElse(null);
            this.player.closeContainer();
            MailService.openChat(this.player, MailService.writeCommand(MailAddress.company(company.id), as));
            return;
         }

         this.viewing = company.id;
         this.refresh();
         return;
      }

      switch (slot) {
         case BACK -> {
            if (this.back != null) {
               this.back.run();
            }
         }
         case PREV -> {
            this.page = Math.max(0, this.page - 1);
            this.refresh();
         }
         case NEXT -> {
            this.page++;
            this.refresh();
         }
         default -> {
         }
      }
   }
}
