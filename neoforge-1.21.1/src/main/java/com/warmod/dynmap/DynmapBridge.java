package com.warmod.dynmap;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.warmod.WarMod;
import com.warmod.domain.BannerData;
import com.warmod.domain.ChunkKey;
import com.warmod.domain.Faction;
import com.warmod.domain.MarkerRef;
import com.warmod.domain.Zone;
import com.warmod.state.StateListener;
import com.warmod.state.WarState;
import java.awt.Color;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.level.ServerPlayer;
import org.dynmap.DynmapCommonAPI;
import org.dynmap.markers.AreaMarker;
import org.dynmap.markers.GenericMarker;
import org.dynmap.markers.MarkerAPI;
import org.dynmap.markers.MarkerSet;
import org.dynmap.markers.EnterExitMarker.EnterExitText;

public final class DynmapBridge implements StateListener {
   private final WarState state;
   private final String dynmapWebPath;
   private volatile MarkerAPI markerApi;
   private volatile DynmapCommonAPI api;
   private volatile MinecraftServer server;
   private volatile BannerStore bannerStore;
   private volatile Path webRoot;
   private final Set<String> orphanZoneIds = ConcurrentHashMap.newKeySet();
   private static final String EXTRA_SUFFIX = "_wm";
   private static final String BATTLE_PREFIX = "warmod_battle_";
   private static final String BATTLE_SET_ID = "warmod_battles";
   private final Map<String, DynmapBridge.BattleOverlay> battleOverlays = new ConcurrentHashMap<>();
   private static final String REGIONS_SET_ID = "warmod_regions";
   private static final String FACTIONS_SET_ID = "warmod_factions";
   private volatile String viewsJsonWritten;
   private volatile String battlesJsonWritten;

   public DynmapBridge(WarState state, String dynmapWebPath) {
      this.state = state;
      this.dynmapWebPath = dynmapWebPath;
   }

   public void apiEnabled(DynmapCommonAPI api) {
      this.api = api;
      this.markerApi = api.getMarkerAPI();
      WarMod.LOGGER.info("Dynmap API enabled");
      this.onServerThread(this::refreshAll);
   }

   public void apiDisabled(DynmapCommonAPI api) {
      this.markerApi = null;
      this.api = null;
      WarMod.LOGGER.info("Dynmap API disabled");
   }

   public void onServerStarted(MinecraftServer server) {
      this.server = server;
      levelName = server.getWorldData().getLevelName();
      this.migrateWorldNames();
      Path webRoot = server.getServerDirectory().resolve(this.dynmapWebPath);
      this.webRoot = webRoot;
      this.bannerStore = new BannerStore(webRoot);
      WebResources.install(webRoot);
      this.writeBattlesJson();
      if (this.markerApi != null) {
         this.onServerThread(this::refreshAll);
      }
   }

   public void onServerStopping() {
      this.server = null;
   }

   /** La API completa de Dynmap, o null si aún no está lista. */
   public DynmapCommonAPI api() {
      return this.api;
   }

   public boolean isAvailable() {
      return this.markerApi != null;
   }

   private void onServerThread(Runnable task) {
      MinecraftServer s = this.server;
      if (s != null) {
         s.execute(task);
      }
   }

   @Override
   public void labelsChanged(Collection<String> zoneIds) {
      this.onServerThread(() -> zoneIds.forEach(id -> this.state.zone(id).ifPresent(this::applyLabel)));
   }

   @Override
   public void colorChanged(String zoneId) {
      this.onServerThread(() -> this.state.zone(zoneId).ifPresent(this::applyColor));
   }

   @Override
   public void geometryChanged(Collection<String> zoneIds) {
      this.onServerThread(() -> {
         zoneIds.forEach(id -> this.state.zone(id).ifPresent(zone -> {
            this.applyGeometry(zone);
            this.applyLabel(zone);
            this.applyColor(zone);
            this.applyDescription(zone);
         }));
         this.rebuildViewSets();
         this.raiseBattleOverlays();
      });
   }

   @Override
   public void stateChanged() {
      this.onServerThread(() -> {
         this.state.zones().forEach(this::applyDescription);
         this.rebuildViewSets();
         this.raiseBattleOverlays();
      });
   }

   public Optional<AreaMarker> resolve(MarkerRef ref) {
      MarkerAPI api = this.markerApi;
      if (api != null && ref != null) {
         MarkerSet set = api.getMarkerSet(ref.markerSetId());
         return set == null ? Optional.empty() : Optional.ofNullable(set.findAreaMarker(ref.markerId()));
      } else {
         return Optional.empty();
      }
   }

   private List<AreaMarker> resolveAll(Zone zone) {
      List<AreaMarker> markers = new ArrayList<>();
      this.resolve(zone.marker).ifPresent(markers::add);
      MarkerAPI api = this.markerApi;
      if (api != null && zone.marker != null) {
         MarkerSet set = api.getMarkerSet(zone.marker.markerSetId());
         if (set != null) {
            String prefix = zone.marker.markerId() + "_wm";

            for (AreaMarker m : set.getAreaMarkers()) {
               if (m.getMarkerID().startsWith(prefix)) {
                  markers.add(m);
               }
            }
         }
      }

      return markers;
   }

   private void applyLabel(Zone zone) {
      List<AreaMarker> markers = this.resolveAll(zone);
      if (markers.isEmpty()) {
         // Una zona recién fundada se registra antes de reclamar su primer chunk: sin territorio no
         // hay nada que dibujar, así que no le falta ningún marcador.
         if (!zone.chunks.isEmpty()) {
            this.markOrphan(zone);
         }
      } else {
         markers.forEach(m -> m.setLabel(MarkerLabels.labelFor(zone, this.state)));
      }
   }

   private void applyColor(Zone zone) {
      if (zone.color != null || zone.fillColor != null) {
         List<AreaMarker> markers = this.resolveAll(zone);
         if (markers.isEmpty()) {
            if (!zone.chunks.isEmpty()) {
               this.markOrphan(zone);
            }
         } else {
            // Cada color se aplica por su cuenta: tocar el borde no debe arrastrar el relleno. Las
            // zonas viejas ya traen el relleno fijado en Zone.normalize().
            markers.forEach(m -> {
               if (zone.fillColor != null) {
                  m.setFillStyle(m.getFillOpacity(), zone.fillColor);
               }

               if (zone.color != null) {
                  m.setLineStyle(m.getLineWeight(), m.getLineOpacity(), zone.color);
               }
            });
         }
      }
   }

   private void applyDescription(Zone zone) {
      BannerStore store = this.bannerStore;
      Optional<String> bannerUrl = store == null ? Optional.empty() : store.store(zone.id, zone.banner);
      String html = ZonePopup.buildHtml(zone, this.state, this::playerCard, bannerUrl);
      this.resolveAll(zone).forEach(m -> m.setDescription(html));
   }

   public void clearDescription(String zoneId, MarkerRef ref) {
      this.onServerThread(() -> {
         this.resolve(ref).ifPresent(marker -> marker.setDescription(null));
         this.deleteExtras(ref, 0);
         BannerStore store = this.bannerStore;
         if (store != null) {
            store.delete(zoneId);
         }
      });
   }

   /**
    * Borra del mapa todo rastro de una zona: el área principal, los trozos sueltos que tuviera, la
    * descripción y su estandarte. Se usa al disolver una nación, porque a partir de ahí ya no hay
    * zona a la que preguntarle su geometría y las áreas se quedarían pintadas para siempre.
    */
   public void clearZone(String zoneId, MarkerRef ref) {
      this.onServerThread(() -> {
         MarkerAPI api = this.markerApi;
         if (api != null && ref != null) {
            MarkerSet set = api.getMarkerSet(ref.markerSetId());
            if (set != null) {
               AreaMarker main = set.findAreaMarker(ref.markerId());
               if (main != null) {
                  main.deleteMarker();
               }
            }
         }

         this.deleteExtras(ref, 0);
         this.clearOrphan(zoneId);
         BannerStore store = this.bannerStore;
         if (store != null) {
            store.delete(zoneId);
         }
      });
   }

   private void applyGeometry(Zone zone) {
      MarkerAPI api = this.markerApi;
      if (api != null && zone.marker != null && (!zone.chunks.isEmpty() || this.hasAnyMarker(zone))) {
         MarkerSet set = api.getMarkerSet(zone.marker.markerSetId());
         if (set == null) {
            set = api.createMarkerSet(zone.marker.markerSetId(), zone.marker.markerSetId(), null, true);
            if (set == null) {
               return;
            }
         }

         List<ChunkOutliner.Outline> outlines = new ArrayList<>(ChunkOutliner.outline(zone.chunks));
         if (outlines.isEmpty()) {
            AreaMarker main = set.findAreaMarker(zone.marker.markerId());
            if (main != null) {
               main.deleteMarker();
            }

            this.deleteExtras(zone.marker, 0);
            WarMod.LOGGER.warn("Zone '{}' has no claimed chunks left; its map markers were removed", zone.id);
         } else {
            outlines.sort((a, b) -> Integer.compare(b.xs().length, a.xs().length));
            ChunkOutliner.Outline first = outlines.get(0);
            AreaMarker main = set.findAreaMarker(zone.marker.markerId());
            if (main == null) {
               main = set.createAreaMarker(zone.marker.markerId(), MarkerLabels.labelFor(zone, this.state), false, zone.world, first.xs(), first.zs(), true);
               if (main == null) {
                  return;
               }

               this.clearOrphan(zone.id);
            } else {
               main.setCornerLocations(first.xs(), first.zs());
            }

            for (int i = 1; i < outlines.size(); i++) {
               String extraId = zone.marker.markerId() + "_wm" + i;
               ChunkOutliner.Outline outline = outlines.get(i);
               AreaMarker extra = set.findAreaMarker(extraId);
               if (extra == null) {
                  extra = set.createAreaMarker(extraId, MarkerLabels.labelFor(zone, this.state), false, zone.world, outline.xs(), outline.zs(), true);
                  if (extra == null) {
                     continue;
                  }
               } else {
                  extra.setCornerLocations(outline.xs(), outline.zs());
               }

               extra.setFillStyle(main.getFillOpacity(), main.getFillColor());
               extra.setLineStyle(main.getLineWeight(), main.getLineOpacity(), main.getLineColor());
               EnterExitText greeting = main.getGreetingText();
               extra.setGreetingText(greeting == null ? null : greeting.title, greeting == null ? null : greeting.subtitle);
               EnterExitText farewell = main.getFarewellText();
               extra.setFarewellText(farewell == null ? null : farewell.title, farewell == null ? null : farewell.subtitle);
            }

            this.deleteExtras(zone.marker, outlines.size() - 1);
         }
      }
   }

   private boolean hasAnyMarker(Zone zone) {
      return !this.resolveAll(zone).isEmpty();
   }

   private void deleteExtras(MarkerRef ref, int keep) {
      MarkerAPI api = this.markerApi;
      if (api != null && ref != null) {
         MarkerSet set = api.getMarkerSet(ref.markerSetId());
         if (set != null) {
            String prefix = ref.markerId() + "_wm";

            for (AreaMarker m : new ArrayList<>(set.getAreaMarkers())) {
               if (m.getMarkerID().startsWith(prefix)) {
                  try {
                     if (Integer.parseInt(m.getMarkerID().substring(prefix.length())) > keep) {
                        m.deleteMarker();
                     }
                  } catch (NumberFormatException var9) {
                  }
               }
            }
         }
      }
   }

   private MarkerSet battleSet(MarkerAPI api) {
      MarkerSet set = api.getMarkerSet("warmod_battles");
      if (set == null) {
         set = api.createMarkerSet("warmod_battles", "Battles", null, false);
         if (set == null) {
            return null;
         }
      }

      set.setLayerPriority(10);
      return set;
   }

   public void showBattleOverlay(String overlayId, Zone zone, Set<Long> chunks, String label, String description, boolean taken) {
      this.battleOverlays.put(overlayId, new DynmapBridge.BattleOverlay(zone, Set.copyOf(chunks), label, description, taken));
      this.writeBattlesJson();
      this.onServerThread(() -> this.drawBattleOverlay(overlayId));
   }

   private void drawBattleOverlay(String overlayId) {
      DynmapBridge.BattleOverlay overlay = this.battleOverlays.get(overlayId);
      MarkerAPI api = this.markerApi;
      if (overlay != null && api != null) {
         MarkerSet set = this.battleSet(api);
         if (set != null) {
            String prefix = "warmod_battle_" + overlayId + "_";

            for (AreaMarker m : new ArrayList<>(set.getAreaMarkers())) {
               if (m.getMarkerID().startsWith(prefix)) {
                  m.deleteMarker();
               }
            }

            int i = 0;

            for (ChunkOutliner.Outline outline : ChunkOutliner.outline(overlay.chunks())) {
               AreaMarker marker = set.createAreaMarker(prefix + i++, overlay.label(), false, overlay.zone().world, outline.xs(), outline.zs(), false);
               if (marker != null) {
                  marker.setFillStyle(0.45, overlay.taken() ? 13395456 : 13369344);
                  marker.setLineStyle(3, 0.9, overlay.taken() ? 16750848 : 16711680);
                  if (overlay.description() != null) {
                     marker.setDescription(overlay.description());
                  }
               }
            }
         }
      }
   }

   private void raiseBattleOverlays() {
      for (String overlayId : this.battleOverlays.keySet()) {
         this.drawBattleOverlay(overlayId);
      }
   }

   private MarkerSet viewSet(MarkerAPI api, String id, String label) {
      MarkerSet set = api.getMarkerSet(id);
      if (set == null) {
         set = api.createMarkerSet(id, label, null, false);
      }

      if (set != null) {
         set.setHideByDefault(true);
      }

      return set;
   }

   private void rebuildViewSets() {
      MarkerAPI api = this.markerApi;
      if (api != null) {
         MarkerSet regionsSet = this.viewSet(api, "warmod_regions", "Regions");
         MarkerSet factionsSet = this.viewSet(api, "warmod_factions", "Factions");
         if (regionsSet != null && factionsSet != null) {
            for (AreaMarker m : new ArrayList<>(regionsSet.getAreaMarkers())) {
               m.deleteMarker();
            }

            for (AreaMarker m : new ArrayList<>(factionsSet.getAreaMarkers())) {
               m.deleteMarker();
            }

            Set<String> zoneSetIds = new HashSet<>();
            Map<String, double[]> factionSpans = new HashMap<>();
            Map<String, Faction> factionById = new HashMap<>();

            for (Zone zone : this.state.zones()) {
               if (zone.marker != null) {
                  zoneSetIds.add(zone.marker.markerSetId());
               }

               int zoneColor = this.colorOf(zone);

               for (Entry<String, Set<Long>> entry : zone.regions.entrySet()) {
                  int i = 0;
                  String popup = this.regionPopup(zone, entry.getKey());

                  for (ChunkOutliner.Outline outline : ChunkOutliner.outline(entry.getValue())) {
                     AreaMarker marker = regionsSet.createAreaMarker(
                        "warmod_region_" + zone.id + "_" + slugId(entry.getKey()) + "_" + i++,
                        entry.getKey() + " (" + zone.displayName + ")",
                        false,
                        zone.world,
                        outline.xs(),
                        outline.zs(),
                        false
                     );
                     if (marker != null) {
                        marker.setFillStyle(0.35, zoneColor);
                        marker.setLineStyle(2, 0.85, zoneColor);
                        marker.setDescription(popup);
                     }
                  }
               }

               Faction faction = this.state.effectiveFaction(zone).orElse(null);
               if (faction != null) {
                  int factionColor = this.factionColor(faction);
                  String factionPopupHtml = this.factionPopup(faction);
                  int i = 0;

                  for (ChunkOutliner.Outline outlinex : ChunkOutliner.outline(zone.chunks)) {
                     AreaMarker marker = factionsSet.createAreaMarker(
                        "warmod_fview_" + zone.id + "_" + i++, faction.displayName, false, zone.world, outlinex.xs(), outlinex.zs(), false
                     );
                     if (marker != null) {
                        marker.setFillStyle(0.35, factionColor);
                        marker.setLineStyle(2, 0.9, factionColor);
                        marker.setDescription(factionPopupHtml);
                     }
                  }
               }

               if (faction != null && !zone.chunks.isEmpty()) {
                  factionById.put(faction.id, faction);
                  double[] span = factionSpans.computeIfAbsent(
                     faction.id + "|" + zone.world, k -> new double[]{0.0, 0.0, 0.0, Double.MAX_VALUE, -Double.MAX_VALUE}
                  );

                  for (long chunk : zone.chunks) {
                     double x = ChunkKey.x(chunk) * 16 + 8;
                     double z = ChunkKey.z(chunk) * 16 + 8;
                     span[0] += x;
                     span[1] += z;
                     span[2]++;
                     span[3] = Math.min(span[3], x);
                     span[4] = Math.max(span[4], x);
                  }
               }
            }

            this.writeViewsJson(zoneSetIds, factionSpans, factionById);
         }
      }
   }

   /** Color con el que se pintan las regiones de la zona: el del relleno, no el del borde. */
   private int colorOf(Zone zone) {
      if (zone.fillColor != null) {
         return zone.fillColor;
      } else {
         return zone.color != null ? zone.color : this.resolve(zone.marker).<Integer>map(AreaMarker::getFillColor).orElse(3377407);
      }
   }

   private int factionColor(Faction faction) {
      if (faction.color != null) {
         return faction.color;
      } else {
         Zone founder = this.state.zone(faction.founderZoneId).orElse(null);
         if (founder != null && founder.color != null) {
            return founder.color;
         } else {
            float hue = (faction.id.hashCode() & 65535) / 65536.0F;
            return Color.HSBtoRGB(hue, 0.65F, 0.9F) & 16777215;
         }
      }
   }

   private String regionPopup(Zone zone, String region) {
      boolean capital = region.equals(zone.capitalRegion);
      StringBuilder html = new StringBuilder(256);
      html.append("<table style=\"border-collapse:collapse\"><tr>");
      this.bannerUrl(zone.id, zone.banner)
         .ifPresent(
            url -> html.append("<td style=\"vertical-align:top;padding:2px 8px 2px 2px\">")
               .append("<img src=\"")
               .append(ZonePopup.escape(url))
               .append("\" width=\"40\" height=\"80\" style=\"border:1px solid #777\" alt=\"\"/></td>")
         );
      html.append("<td style=\"vertical-align:top;font-family:Monocraft,monospace;padding:2px\">")
         .append("<div style=\"font-size:11px;color:#555555\">")
         .append(ZonePopup.escape("[" + zone.displayName + "]"))
         .append("</div>")
         .append("<div style=\"font-size:20px;line-height:1.1")
         .append(capital ? ";font-weight:bold" : "")
         .append("\">")
         .append(ZonePopup.escape(region))
         .append("</div>")
         .append("</td></tr></table>");
      return html.toString();
   }

   private String factionPopup(Faction faction) {
      String bannerKey = "faction_" + faction.id;
      BannerData bannerData = faction.banner;
      if (bannerData == null) {
         Zone founder = this.state.zone(faction.founderZoneId).orElse(null);
         if (founder != null) {
            bannerKey = founder.id;
            bannerData = founder.banner;
         }
      }

      StringBuilder html = new StringBuilder(384);
      html.append("<table style=\"border-collapse:collapse\"><tr>");
      this.bannerUrl(bannerKey, bannerData)
         .ifPresent(
            url -> html.append("<td style=\"vertical-align:top;padding:2px 8px 2px 2px\">")
               .append("<img src=\"")
               .append(ZonePopup.escape(url))
               .append("\" width=\"40\" height=\"80\" style=\"border:1px solid #777\" alt=\"\"/></td>")
         );
      html.append("<td style=\"vertical-align:top;font-family:Monocraft,monospace;padding:2px\">")
         .append("<div style=\"font-size:20px;font-weight:bold;line-height:1.1\">")
         .append(ZonePopup.escape(faction.displayName))
         .append("</div>");
      List<String> memberIds = new ArrayList<>();
      memberIds.add(faction.founderZoneId);
      faction.memberZoneIds.stream().sorted().filter(id -> !id.equals(faction.founderZoneId)).forEach(memberIds::add);
      Set<UUID> listed = new HashSet<>();

      for (String memberId : memberIds) {
         Zone member = this.state.zone(memberId).orElse(null);
         if (member != null) {
            boolean founder = memberId.equals(faction.founderZoneId);
            List<Zone> zones = new ArrayList<>();
            zones.add(member);
            zones.addAll(this.state.coloniesOf(member.id));

            for (Zone z : zones) {
               for (UUID leader : z.leaders) {
                  boolean bold = founder && z == member;
                  this.appendPopupPlayer(html, leader, bold, listed);
               }

               for (UUID inhabitant : z.members) {
                  this.appendPopupPlayer(html, inhabitant, false, listed);
               }
            }
         }
      }

      html.append("</td></tr></table>");
      return html.toString();
   }

   private void appendPopupPlayer(StringBuilder html, UUID id, boolean bold, Set<UUID> listed) {
      if (listed.add(id)) {
         PlayerCard card = this.playerCard(id);
         html.append("<div style=\"font-size:12px;margin-top:1px").append(bold ? ";font-weight:bold" : "").append("\">");
         card.headUrl()
            .ifPresent(
               url -> html.append("<img src=\"")
                  .append(ZonePopup.escape(url))
                  .append("\" width=\"16\" height=\"16\" style=\"vertical-align:middle;margin-right:4px\" alt=\"\"/>")
            );
         html.append(ZonePopup.escape(card.name())).append("</div>");
      }
   }

   private static String slugId(String name) {
      return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
   }

   private void writeViewsJson(Set<String> zoneSetIds, Map<String, double[]> factionSpans, Map<String, Faction> factionById) {
      Path root = this.webRoot;
      if (root != null) {
         JsonObject json = new JsonObject();
         JsonArray sets = new JsonArray();
         zoneSetIds.stream().sorted().forEach(sets::add);
         json.add("zoneSets", sets);
         JsonArray labels = new JsonArray();
         factionSpans.entrySet().stream().sorted(Entry.comparingByKey()).forEach(entry -> {
            String factionId = entry.getKey().substring(0, entry.getKey().indexOf(124));
            String world = entry.getKey().substring(entry.getKey().indexOf(124) + 1);
            Faction faction = factionById.get(factionId);
            double[] span = entry.getValue();
            JsonObject label = new JsonObject();
            label.addProperty("world", world);
            label.addProperty("x", span[0] / span[2]);
            label.addProperty("z", span[1] / span[2]);
            label.addProperty("width", Math.max(64.0, span[4] - span[3]));
            label.addProperty("name", faction.displayName);
            label.addProperty("color", String.format("#%06X", this.factionColor(faction)));
            labels.add(label);
         });
         json.add("factionLabels", labels);
         String content = json.toString();
         if (!content.equals(this.viewsJsonWritten)) {
            try {
               Path file = root.resolve("warmod/views.json");
               Files.createDirectories(file.getParent());
               Files.writeString(file, content, StandardCharsets.UTF_8);
               this.viewsJsonWritten = content;
            } catch (IOException var10) {
               WarMod.LOGGER.warn("Could not write views.json for the map view switcher", var10);
            }
         }
      }
   }

   private void writeBattlesJson() {
      Path root = this.webRoot;
      if (root != null) {
         JsonArray battles = new JsonArray();

         for (Entry<String, DynmapBridge.BattleOverlay> entry : this.battleOverlays.entrySet()) {
            DynmapBridge.BattleOverlay overlay = entry.getValue();
            long sx = 0L;
            long sz = 0L;

            for (long chunk : overlay.chunks()) {
               sx += ChunkKey.x(chunk);
               sz += ChunkKey.z(chunk);
            }

            int n = Math.max(1, overlay.chunks().size());
            JsonObject battle = new JsonObject();
            battle.addProperty("world", overlay.zone().world);
            battle.addProperty("x", sx * 16L / n + 8L);
            battle.addProperty("z", sz * 16L / n + 8L);
            battle.addProperty("markerId", "warmod_battle_" + entry.getKey() + "_0");
            battle.addProperty("label", overlay.label());
            battles.add(battle);
         }

         JsonObject json = new JsonObject();
         json.add("battles", battles);
         String content = json.toString();
         if (!content.equals(this.battlesJsonWritten)) {
            try {
               Path file = root.resolve("warmod/battles.json");
               Files.createDirectories(file.getParent());
               Files.writeString(file, content, StandardCharsets.UTF_8);
               this.battlesJsonWritten = content;
            } catch (IOException var13) {
               WarMod.LOGGER.warn("Could not write battles.json for the web map notice", var13);
            }
         }
      }
   }

   public String battleDescription(List<DynmapBridge.SideFlag> attackers, List<DynmapBridge.SideFlag> defenders, long endsAtMillis) {
      long remaining = Math.max(0L, endsAtMillis - System.currentTimeMillis());
      String clock = remaining / 60000L + ":" + String.format("%02d", remaining / 1000L % 60L);
      StringBuilder html = new StringBuilder(768);
      html.append("<table style=\"border-collapse:collapse;font-family:Monocraft,monospace;").append("text-align:center;margin:0 auto\"><tr>");
      this.appendSideCell(html, attackers);
      html.append("<td style=\"padding:2px 8px;text-align:center;vertical-align:middle\">")
         .append("<span style=\"font-size:13px;color:#cc0000;font-weight:bold\">")
         .append("<span style=\"font-size:0\">[wmclock:")
         .append(endsAtMillis)
         .append("]</span>")
         .append("<span>")
         .append(clock)
         .append("</span></span><br/>")
         .append("<span style=\"font-size:18px;font-weight:bold\">VS</span></td>");
      this.appendSideCell(html, defenders);
      html.append("</tr></table>");
      return html.toString();
   }

   private void appendSideCell(StringBuilder html, List<DynmapBridge.SideFlag> flags) {
      html.append("<td style=\"padding:2px 4px;text-align:center;vertical-align:middle\">")
         .append("<table style=\"border-collapse:collapse;text-align:center;margin:0 auto\"><tr>");

      for (DynmapBridge.SideFlag flag : flags) {
         html.append("<td style=\"font-size:13px;font-weight:bold;padding:2px 4px;")
            .append("text-align:center;vertical-align:bottom\">")
            .append(ZonePopup.escape(flag.name()))
            .append("</td>");
      }

      html.append("</tr><tr>");

      for (DynmapBridge.SideFlag flag : flags) {
         html.append("<td style=\"padding:2px 4px;text-align:center;vertical-align:middle\">");
         this.bannerUrl(flag.bannerKey(), flag.banner())
            .ifPresent(
               url -> html.append("<img src=\"")
                  .append(ZonePopup.escape(url))
                  .append("\" width=\"40\" height=\"80\" style=\"border:1px solid #777\" alt=\"\"/>")
            );
         html.append("</td>");
      }

      html.append("</tr></table></td>");
   }

   private Optional<String> bannerUrl(String key, BannerData banner) {
      BannerStore store = this.bannerStore;
      return store != null && key != null ? store.store(key, banner) : Optional.empty();
   }

   public void clearBattleOverlays(String overlayIdPrefix) {
      this.battleOverlays.keySet().removeIf(id -> id.startsWith(overlayIdPrefix));
      this.writeBattlesJson();
      this.onServerThread(() -> {
         MarkerAPI api = this.markerApi;
         if (api != null) {
            String prefix = "warmod_battle_" + overlayIdPrefix;

            for (MarkerSet set : api.getMarkerSets()) {
               for (AreaMarker m : new ArrayList<>(set.getAreaMarkers())) {
                  if (m.getMarkerID().startsWith(prefix)) {
                     m.deleteMarker();
                  }
               }
            }
         }
      });
   }

   private void migrateLegacyZone(Zone zone) {
      Optional<AreaMarker> markerOpt = this.resolve(zone.marker);
      if (!markerOpt.isEmpty()) {
         AreaMarker m = markerOpt.get();
         int n = m.getCornerCount();
         double[] xs = new double[n];
         double[] zs = new double[n];

         for (int i = 0; i < n; i++) {
            xs[i] = m.getCornerX(i);
            zs[i] = m.getCornerZ(i);
         }

         Set<Long> chunks = ChunkRasterizer.rasterize(xs, zs);
         if (chunks.isEmpty()) {
            WarMod.LOGGER
               .warn("Could not rasterize marker {}:{} of zone '{}' into chunks", new Object[]{zone.marker.markerSetId(), zone.marker.markerId(), zone.id});
         } else {
            this.state.setChunks(zone, chunks);
            WarMod.LOGGER.info("Migrated zone '{}' to chunk claims: {} chunks", zone.id, chunks.size());
         }
      }
   }

   private String playerName(UUID id) {
      MinecraftServer s = this.server;
      if (s == null) {
         return id.toString().substring(0, 8);
      } else {
         ServerPlayer online = s.getPlayerList().getPlayer(id);
         return online != null
            ? online.getGameProfile().getName()
            : s.getProfileCache().get(id).<String>map(GameProfile::getName).orElse(id.toString().substring(0, 8));
      }
   }

   private PlayerCard playerCard(UUID id) {
      String name = this.playerName(id);
      MinecraftServer s = this.server;
      if (s == null) {
         return new PlayerCard(name, Optional.empty());
      } else {
         String url = "tiles/faces/16x16/" + name + ".png";
         Path facesDir = s.getServerDirectory().resolve(this.dynmapWebPath).resolve("tiles/faces");
         if (!Files.isDirectory(facesDir)) {
            return new PlayerCard(name, Optional.of(url));
         } else {
            boolean exists = Files.isRegularFile(facesDir.resolve("16x16").resolve(name + ".png"));
            return new PlayerCard(name, exists ? Optional.of(url) : Optional.empty());
         }
      }
   }

   public void refreshDescriptions() {
      this.onServerThread(() -> this.state.zones().forEach(this::applyDescription));
   }

   public void refreshAll() {
      if (this.markerApi != null) {
         this.orphanZoneIds.clear();

         for (Zone zone : new ArrayList<>(this.state.zones())) {
            if (zone.chunks.isEmpty()) {
               this.migrateLegacyZone(zone);
               if (zone.chunks.isEmpty()) {
                  this.markOrphan(zone);
               }
            } else {
               this.applyGeometry(zone);
               this.applyLabel(zone);
               this.applyColor(zone);
               this.applyDescription(zone);
            }
         }

         if (!this.orphanZoneIds.isEmpty()) {
            WarMod.LOGGER.warn("Zones with missing Dynmap markers (fix with /nation admin fixmarker): {}", String.join(", ", this.orphanZoneIds));
         }

         this.snapUnboundMarkers();
         this.rebuildViewSets();
         this.raiseBattleOverlays();
      }
   }

   private void snapUnboundMarkers() {
      MarkerAPI api = this.markerApi;
      if (api != null) {
         Set<MarkerRef> bound = new HashSet<>();

         for (Zone zone : this.state.zones()) {
            if (zone.marker != null) {
               bound.add(zone.marker);
            }
         }

         for (MarkerSet set : api.getMarkerSets()) {
            for (AreaMarker m : new ArrayList<>(set.getAreaMarkers())) {
               if (!m.getMarkerID().matches(".*_wm\\d+$") && !bound.contains(new MarkerRef(set.getMarkerSetID(), m.getMarkerID()))) {
                  int n = m.getCornerCount();
                  if (n >= 2) {
                     double[] xs = new double[n];
                     double[] zs = new double[n];
                     boolean aligned = true;

                     for (int i = 0; i < n; i++) {
                        xs[i] = m.getCornerX(i);
                        zs[i] = m.getCornerZ(i);
                        aligned &= xs[i] % 16.0 == 0.0 && zs[i] % 16.0 == 0.0;
                     }

                     if (!aligned || n <= 2) {
                        Set<Long> chunks = ChunkRasterizer.rasterize(xs, zs);
                        List<ChunkOutliner.Outline> outlines = new ArrayList<>(ChunkOutliner.outline(chunks));
                        if (!outlines.isEmpty()) {
                           outlines.sort((a, b) -> Integer.compare(b.xs().length, a.xs().length));
                           m.setCornerLocations(outlines.get(0).xs(), outlines.get(0).zs());
                           WarMod.LOGGER
                              .info(
                                 "Snapped unregistered marker {}:{} to the chunk grid ({} chunks)",
                                 new Object[]{set.getMarkerSetID(), m.getMarkerID(), chunks.size()}
                              );
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private void markOrphan(Zone zone) {
      if (this.orphanZoneIds.add(zone.id)) {
         WarMod.LOGGER
            .warn(
               "Dynmap marker {}:{} for zone '{}' not found",
               new Object[]{zone.marker == null ? "?" : zone.marker.markerSetId(), zone.marker == null ? "?" : zone.marker.markerId(), zone.id}
            );
      }
   }

   public boolean isOrphan(Zone zone) {
      return this.orphanZoneIds.contains(zone.id);
   }

   public void clearOrphan(String zoneId) {
      this.orphanZoneIds.remove(zoneId);
   }

   public List<String> markerSetIds() {
      MarkerAPI api = this.markerApi;
      return api == null ? List.of() : api.getMarkerSets().stream().<String>map(MarkerSet::getMarkerSetID).toList();
   }

   public List<String> areaMarkerIds(String markerSetId) {
      MarkerAPI api = this.markerApi;
      if (api == null) {
         return List.of();
      } else {
         MarkerSet set = api.getMarkerSet(markerSetId);
         return set == null ? List.of() : set.getAreaMarkers().stream().<String>map(GenericMarker::getMarkerID).toList();
      }
   }

   public Optional<Zone> zoneAt(String dimensionId, double x, double z) {
      long key = ChunkKey.pack(Math.floorDiv((int)Math.floor(x), 16), Math.floorDiv((int)Math.floor(z), 16));

      for (Zone zone : this.state.zones()) {
         if (!zone.chunks.isEmpty() && worldMatches(zone.world, dimensionId) && zone.chunks.contains(key)) {
            return Optional.of(zone);
         }
      }

      if (this.markerApi == null) {
         return Optional.empty();
      } else {
         for (Zone zonex : this.state.zones()) {
            if (zonex.chunks.isEmpty()) {
               Optional<AreaMarker> marker = this.resolve(zonex.marker);
               if (!marker.isEmpty()) {
                  AreaMarker m = marker.get();
                  if (worldMatches(m.getWorld(), dimensionId)) {
                     int n = m.getCornerCount();
                     double[] xs = new double[n];
                     double[] zs = new double[n];

                     for (int i = 0; i < n; i++) {
                        xs[i] = m.getCornerX(i);
                        zs[i] = m.getCornerZ(i);
                     }

                     if (PolygonUtil.contains(xs, zs, x, z)) {
                        return Optional.of(zonex);
                     }
                  }
               }
            }
         }

         return Optional.empty();
      }
   }

   /**
    * Cómo llama Dynmap al overworld. No es el id de dimensión: Dynmap usa el nombre del mundo —«New
    * World» en una partida individual, el level-name en un servidor— y de ahí derivan los otros dos.
    * Se toma al arrancar, porque hasta entonces no hay servidor a quien preguntárselo.
    */
   private static volatile String levelName;

   /**
    * Pone al día las zonas que guardaron el id de dimensión en vez del nombre de Dynmap.
    *
    * <p>Las naciones fundadas antes de saber que Dynmap nombra los mundos a su manera guardaron
    * «minecraft:overworld», que Dynmap no reconoce, así que su territorio nunca llegaba a dibujarse.
    * Se corrige al arrancar y de una vez: quedan escritas con el nombre bueno y no hay que volver a
    * pasar por aquí.
    */
   private void migrateWorldNames() {
      int fixed = 0;

      for (Zone zone : this.state.zones()) {
         if (zone.world != null && zone.world.indexOf(':') >= 0) {
            String corrected = this.worldNameForDimension(zone.world);
            if (!corrected.equals(zone.world)) {
               WarMod.LOGGER.info("Zona '{}': mundo '{}' -> '{}' (Dynmap no reconocía el id de dimensión)", zone.id, zone.world, corrected);
               zone.world = corrected;
               fixed++;
            }
         }
      }

      if (fixed > 0) {
         this.state.markChanged();
         this.deleteMarkersInPhantomWorlds();
      }
   }

   /**
    * Borra los marcadores que quedaron dados de alta en un «mundo» que era en realidad un id de
    * dimensión. Sin esto seguirían ahí para siempre: Dynmap los guarda en su propio markers.yml y
    * los publica en un fichero aparte, así que corregir la zona no los limpia.
    */
   private void deleteMarkersInPhantomWorlds() {
      MarkerAPI api = this.markerApi;
      if (api == null) {
         return;
      }

      int removed = 0;

      for (MarkerSet set : api.getMarkerSets()) {
         for (AreaMarker marker : new ArrayList<>(set.getAreaMarkers())) {
            if (marker.getWorld() != null && marker.getWorld().indexOf(':') >= 0) {
               marker.deleteMarker();
               removed++;
            }
         }
      }

      if (removed > 0) {
         WarMod.LOGGER.info("Borrados {} marcadores que estaban en un mundo inexistente", removed);
      }
   }

   /** El nombre con el que hay que darle de alta un área a Dynmap para este mundo. */
   public String worldNameFor(net.minecraft.server.level.ServerLevel level) {
      return this.worldNameForDimension(level.dimension().location().toString());
   }

   public String worldNameForDimension(String dimensionId) {
      // Se deriva del nombre del mundo y solo de ahí. La versión anterior miraba primero los
      // marcadores ya dibujados «porque son la fuente más fiable», y era justo al revés: si una
      // versión previa los había creado con el id de dimensión, encontraba ese nombre malo, lo daba
      // por bueno y la migración no corregía nada.
      String base = levelName != null ? levelName : "world";
      return switch (normalize(dimensionId)) {
         case "the_nether" -> base + "_nether";
         case "the_end" -> base + "_the_end";
         default -> base;
      };
   }

   public static boolean worldMatches(String dynmapWorld, String dimensionId) {
      if (dynmapWorld != null && dimensionId != null) {
         String w = normalize(dynmapWorld);
         String d = normalize(dimensionId);
         if (w.equals(d)) {
            return true;
         } else {
            // Además de los nombres clásicos, se acepta el nombre del propio mundo, que es el que
            // usa Dynmap-Fabric: «New World» en una partida individual, el level-name en un servidor.
            String base = levelName == null ? null : normalize(levelName);
            return switch (d) {
               case "overworld" -> w.equals("world") || w.equals(base);
               case "the_nether" -> w.equals("world_nether") || w.equals("dim_1") || w.equals("nether")
                  || (base != null && w.equals(base + "_nether"));
               case "the_end" -> w.equals("world_the_end") || w.equals("dim1") || w.equals("end")
                  || (base != null && w.equals(base + "_the_end"));
               default -> false;
            };
         }
      } else {
         return false;
      }
   }

   private static String normalize(String name) {
      String s = name.toLowerCase(Locale.ROOT);
      if (s.startsWith("minecraft:")) {
         s = s.substring("minecraft:".length());
      }

      return s.replace(':', '_').replace('/', '_').replace('-', '_');
   }

   private record BattleOverlay(Zone zone, Set<Long> chunks, String label, String description, boolean taken) {
   }

   public record SideFlag(String bannerKey, BannerData banner, String name) {
   }
}
