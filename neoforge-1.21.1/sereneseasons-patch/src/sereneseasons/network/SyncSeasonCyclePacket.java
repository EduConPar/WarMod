package sereneseasons.network;

import glitchcore.network.CustomPacket;
import glitchcore.network.CustomPacket.Context;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import sereneseasons.season.SeasonHandlerClient;

public class SyncSeasonCyclePacket implements CustomPacket<SyncSeasonCyclePacket> {
   public ResourceKey<Level> dimension;
   public int seasonCycleTicks;
   public int completedCycles;

   public SyncSeasonCyclePacket() {
   }

   public SyncSeasonCyclePacket(ResourceKey<Level> dimension, int seasonCycleTicks, int completedCycles) {
      this.dimension = dimension;
      this.seasonCycleTicks = seasonCycleTicks;
      this.completedCycles = completedCycles;
   }

   public void encode(FriendlyByteBuf buf) {
      buf.writeUtf(this.dimension.location().toString());
      buf.writeInt(this.seasonCycleTicks);
      buf.writeInt(this.completedCycles);
   }

   public SyncSeasonCyclePacket decode(FriendlyByteBuf buf) {
      return new SyncSeasonCyclePacket(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(buf.readUtf())), buf.readInt(), buf.readInt());
   }

   public void handle(SyncSeasonCyclePacket packet, Context context) {
      context.getPlayer().ifPresent(player -> {
         ResourceKey<Level> playerDimension = player.level().dimension();
         if (playerDimension.equals(packet.dimension)) {
            SeasonHandlerClient.clientSeasonCycleTicks.put(playerDimension, packet.seasonCycleTicks);
            SeasonHandlerClient.clientCompletedCycles.put(playerDimension, packet.completedCycles);
         }
      });
   }
}
