package com.warmod.contract;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.warmod.domain.Company;
import com.warmod.domain.Zone;
import com.warmod.i18n.Msg;
import com.warmod.menu.ContractsMenu;
import com.warmod.menu.MercenariesMenu;
import com.warmod.state.WarState;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /mercenarios} abre el tablón de compañías para cualquiera; {@code /contratos}, los contratos de la
 * compañía o nación que lleve el jugador. Todo lo demás se hace desde esos menús.
 */
public final class ContractCommand {
   private final WarState state;

   public ContractCommand(WarState state) {
      this.state = state;
   }

   public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(Commands.literal("mercenarios").executes(this::mercenaries));
      dispatcher.register(Commands.literal("mercenaries").executes(this::mercenaries));
      dispatcher.register(Commands.literal("contratos").executes(this::contracts));
      dispatcher.register(Commands.literal("contracts").executes(this::contracts));
   }

   private int mercenaries(CommandContext<CommandSourceStack> ctx) {
      ServerPlayer player = ctx.getSource().getPlayer();
      if (player == null) {
         ctx.getSource().sendFailure(Msg.err("warmod.err.not_player"));
         return 0;
      }

      // Desde su nación, si es de alguna: así puede ofrecer contratos si lleva los suyos.
      Zone nation = this.state.zonesOf(player.getUUID()).stream().filter(z -> !WarState.isMercenary(z, player.getUUID())).findFirst().orElse(null);
      MercenariesMenu.open(player, this.state, nation, null);
      return 1;
   }

   private int contracts(CommandContext<CommandSourceStack> ctx) {
      ServerPlayer player = ctx.getSource().getPlayer();
      if (player == null) {
         ctx.getSource().sendFailure(Msg.err("warmod.err.not_player"));
         return 0;
      }

      ContractService service = ContractService.get();
      Optional<Company> company = this.state.companies().of(player.getUUID()).filter(c -> service.canContractFor(player.getUUID(), c));
      if (company.isPresent()) {
         ContractsMenu.open(player, this.state, company.get(), null);
         return 1;
      }

      Optional<Zone> nation = this.state.zones().stream().filter(z -> service.canContractFor(player.getUUID(), z)).findFirst();
      if (nation.isPresent()) {
         ContractsMenu.open(player, this.state, nation.get(), null);
         return 1;
      }

      ctx.getSource().sendFailure(Msg.err("warmod.contract.err.no_permission"));
      return 0;
   }
}
