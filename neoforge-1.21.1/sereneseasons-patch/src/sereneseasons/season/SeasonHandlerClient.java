package sereneseasons.season;

import glitchcore.event.TickEvent.Client;
import glitchcore.event.TickEvent.Phase;
import java.util.HashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import sereneseasons.api.season.Season;
import sereneseasons.init.ModConfig;

public class SeasonHandlerClient {
   static Season.SubSeason lastSeason = null;
   public static final HashMap<ResourceKey<Level>, Integer> clientSeasonCycleTicks = new HashMap<>();
   public static final HashMap<ResourceKey<Level>, Integer> clientCompletedCycles = new HashMap<>();

   public static void onClientTick(Client event) {
      Player player = Minecraft.getInstance().player;
      if (player != null) {
         ResourceKey<Level> dimension = player.level().dimension();
         if (event.getPhase() == Phase.END && ModConfig.seasons.isDimensionWhitelisted(dimension)) {
            clientSeasonCycleTicks.compute(dimension, (k, v) -> v == null ? 0 : (v + 1) % SeasonTime.ZERO.getCycleDuration());
            SeasonTime calendar = new SeasonTime(clientSeasonCycleTicks.get(dimension));
            if (calendar.getSubSeason() != lastSeason) {
               Minecraft.getInstance().levelRenderer.allChanged();
               lastSeason = calendar.getSubSeason();
            }
         }
      }
   }
}
