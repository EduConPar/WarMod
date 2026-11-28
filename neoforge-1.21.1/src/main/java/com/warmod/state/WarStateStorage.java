package com.warmod.state;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.warmod.domain.ColonyOffer;
import com.warmod.domain.Company;
import com.warmod.domain.Faction;
import com.warmod.domain.FactionGuarantee;
import com.warmod.domain.FactionInvite;
import com.warmod.domain.Guarantee;
import com.warmod.domain.PlayerInvite;
import com.warmod.domain.War;
import com.warmod.domain.WarRecord;
import com.warmod.domain.Zone;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class WarStateStorage {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   public static final int SCHEMA_VERSION = 1;
   private final Path file;

   public WarStateStorage(Path file) {
      this.file = file;
   }

   public void load(WarState state) throws IOException {
      if (Files.exists(this.file)) {
         String content = Files.readString(this.file, StandardCharsets.UTF_8);

         WarStateStorage.StateData data;
         try {
            data = (WarStateStorage.StateData)GSON.fromJson(content, WarStateStorage.StateData.class);
            if (data == null) {
               throw new JsonSyntaxException("empty state file");
            }
         } catch (IllegalStateException | JsonSyntaxException var6) {
            Path backup = this.file.resolveSibling(this.file.getFileName() + ".broken-" + Instant.now().getEpochSecond());
            Files.copy(this.file, backup, StandardCopyOption.REPLACE_EXISTING);
            throw new WarStateStorage.CorruptStateException(backup, var6);
         }

         state.loadFrom(
            nonNull(data.zones),
            nonNull(data.factions),
            nonNull(data.playerInvites),
            nonNull(data.factionInvites),
            nonNull(data.colonyOffers),
            nonNull(data.guarantees),
            nonNull(data.factionGuarantees),
            nonNull(data.wars)
         );
         state.loadHistory(nonNull(data.warHistory));
         state.companies().loadFrom(nonNull(data.companies), nonNull(data.companyInvites), data.orphanDrops == null ? java.util.Map.of() : data.orphanDrops);
         state.contracts().loadFrom(nonNull(data.contracts), data.contractTrays == null ? java.util.Map.of() : data.contractTrays, data.nextContractId);
      }
   }

   public synchronized void save(WarState state) throws IOException {
      WarStateStorage.StateData data = new WarStateStorage.StateData();
      data.zones.addAll(state.zones());
      data.factions.addAll(state.factions());
      data.playerInvites.addAll(state.playerInvites());
      data.factionInvites.addAll(state.factionInvites());
      data.colonyOffers.addAll(state.colonyOffers());
      data.guarantees.addAll(state.guarantees());
      data.factionGuarantees.addAll(state.factionGuarantees());
      state.wars().stream().filter(w -> !w.practice).forEach(data.wars::add);
      data.warHistory.addAll(state.warHistory());
      data.companies.addAll(state.companies().all());
      data.companyInvites.addAll(state.companies().invites());
      data.orphanDrops.putAll(state.companies().orphanDrops());
      data.contracts.addAll(state.contracts().all());
      data.contractTrays.putAll(state.contracts().trays());
      data.nextContractId = state.contracts().nextId();
      Files.createDirectories(this.file.getParent());
      Path tmp = this.file.resolveSibling(this.file.getFileName() + ".tmp");
      Files.writeString(tmp, GSON.toJson(data), StandardCharsets.UTF_8);

      try {
         Files.move(tmp, this.file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException var5) {
         Files.move(tmp, this.file, StandardCopyOption.REPLACE_EXISTING);
      }
   }

   private static <T> List<T> nonNull(List<T> list) {
      return list == null ? List.of() : list;
   }

   public static final class CorruptStateException extends IOException {
      public final Path backup;

      CorruptStateException(Path backup, Throwable cause) {
         super("warMod state file is corrupt; backed up to " + backup, cause);
         this.backup = backup;
      }
   }

   static final class StateData {
      int schemaVersion = 1;
      List<Zone> zones = new ArrayList<>();
      List<Faction> factions = new ArrayList<>();
      List<PlayerInvite> playerInvites = new ArrayList<>();
      List<FactionInvite> factionInvites = new ArrayList<>();
      List<ColonyOffer> colonyOffers = new ArrayList<>();
      List<Guarantee> guarantees = new ArrayList<>();
      List<FactionGuarantee> factionGuarantees = new ArrayList<>();
      List<War> wars = new ArrayList<>();
      List<WarRecord> warHistory = new ArrayList<>();
      List<Company> companies = new ArrayList<>();
      List<PlayerInvite> companyInvites = new ArrayList<>();
      java.util.Map<String, List<String>> orphanDrops = new java.util.LinkedHashMap<>();
      List<com.warmod.domain.Contract> contracts = new ArrayList<>();
      java.util.Map<String, List<com.warmod.domain.ItemAmount>> contractTrays = new java.util.LinkedHashMap<>();
      long nextContractId = 1;
   }
}
