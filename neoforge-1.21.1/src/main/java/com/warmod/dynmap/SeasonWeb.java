package com.warmod.dynmap;

import com.google.gson.Gson;
import com.warmod.WarMod;
import com.warmod.calendar.CalendarService;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.minecraft.server.level.ServerLevel;

/**
 * Replaces Dynmap's clock ("largeclock") on the web map with three self-contained
 * boxes in a row - season (icon+name), the calendar date (e.g. "12 de Marzo de
 * 2026"), and the time - plus separate sun and moon sprites that both arc low-to-
 * high-to-low, rising with their center on the season box's outer left edge (so
 * only their inner half ever renders at first) and setting on the time box's outer
 * right edge, through the date box's center at noon/midnight, passing behind each
 * box's text rather than orbiting inside the old 150px clock box. Each box clips
 * its own copy of both sprites (overflow:hidden), so an icon crossing an edge is
 * cut off cleanly rather than the whole thing blinking on/off. Near every rise/set
 * boundary the two icons' active windows deliberately overlap for a short while, so
 * the outgoing one keeps sliding toward its exit corner while the incoming one is
 * already emerging from the opposite corner instead of one instantly swapping for
 * the other - anchoring rise/set to the group's outer edges keeps the two apart
 * during that overlap instead of bunching them together mid-box.
 * Works entirely by dropping static files into Dynmap's own web root and patching
 * its index.html - the same technique warmod already uses there (see its
 * DynmapBridge/WebResources) - so it needs no Dynmap Java API at all, just plain
 * file I/O gated on ModList.isLoaded.
 *
 * Dynmap's own clock is hidden outright (season.js just sets display:none on
 * .largeclock) rather than moved/measured, so there's no dependency on when that
 * component happens to get created - an earlier version raced against it and could
 * sit in the wrong place for a while. All three boxes are built and positioned by
 * season.js itself in one pass, reusing Dynmap's own getMinecraftTime() helper for
 * the HH:MM digits (but NOT for the text's day/night color - its [0,13700)=day
 * split doesn't line up with the sun/moon rise/set window, so both now share the
 * same day/night test to stay in sync; an earlier version used getMinecraftTime
 * for the color and left a stretch where the sun was already up but the text
 * still showed night's colour). The moon icon is cropped from Dynmap's own
 * images/moon.png; the sun icon is the real vanilla Minecraft sun.png
 * (environment/sun.png, via Dynmap's own bundled copy), cropped tight around its
 * small bright square. That texture has no alpha channel (it's meant for
 * additive blending in-game), so used as-is it rendered as an opaque black
 * square here; its brightness is converted to opacity instead, so the black
 * background turns properly transparent.
 *
 * season.js injects its own <style> tag at runtime instead of relying on a separate
 * css/override.css file: that file is linked without a cache-busting query string, so
 * a browser that already had it cached (e.g. from warmod being installed first) could
 * keep serving a stale copy indefinitely and never pick up new rules appended to it.
 * install() also deletes any block this mod wrote into override.css back when it
 * still used that approach (see cleanupLegacyOverrideCss) - left in place, its old,
 * no-longer-redeclared properties silently outrank the current CSS for anything
 * the current rules don't happen to override too.
 */
public final class SeasonWeb {
   private static final String[] SEASON_KEYS = {"spring", "summer", "autumn", "winter"};
   private static final String[] SEASON_LABELS = {"Primavera", "Verano", "Otoño", "Invierno"};

   private static final Gson GSON = new Gson();
   private static boolean installed = false;
   private static int lastSeasonIndex = -1;
   private static String lastDate = null;

   private SeasonWeb() {
   }

   public static void onServerStarted() {
      lastSeasonIndex = -1;
      lastDate = null;
      Path webRoot = webRoot();

      try {
         install(webRoot);
         installed = true;
      } catch (IOException e) {
         installed = false;
         WarMod.LOGGER.error("No se pudo instalar el widget de estacion en el Dynmap web ({})", webRoot, e);
      }
   }

   public static void tick(ServerLevel level) {
      if (!installed) {
         return;
      }

      CalendarService.FullDate date = CalendarService.get(level);
      int seasonIndex = seasonIndexForDate(date.info().monthNumber(), date.info().dayOfMonth());
      String formattedDate = com.warmod.i18n.Msg.raw("warmod.ui.web.date", date.info().dayOfMonth(), date.info().monthName(), date.year());
      if (seasonIndex == lastSeasonIndex && formattedDate.equals(lastDate)) {
         return;
      }

      lastSeasonIndex = seasonIndex;
      lastDate = formattedDate;
      writeSeasonJson(seasonIndex, formattedDate);
   }

   // The season shown here follows the real equinox/solstice dates directly off the
   // displayed calendar date - Primavera 20 Mar, Verano 21 Jun, Otoño 22 Sep, Invierno
   // 21 Dic - rather than Serene Seasons' own Early/Mid/Late subseason boundaries
   // (date.info().monthIndex() / 3), which only approximate those dates (see
   // SeasonShift) and drifted the widget's season a few days early/late.
   private static int seasonIndexForDate(int monthNumber, int dayOfMonth) {
      int key = monthNumber * 100 + dayOfMonth;
      if (key < 320 || key >= 1221) {
         return 3; // Invierno
      } else if (key < 621) {
         return 0; // Primavera
      } else if (key < 922) {
         return 1; // Verano
      } else {
         return 2; // Otoño
      }
   }

   private static Path webRoot() {
      return FMLPaths.GAMEDIR.get().resolve(WarMod.config.dynmapWebPath);
   }

   private static void writeSeasonJson(int seasonIndex, String formattedDate) {
      try {
         Path target = webRoot().resolve(WarMod.MOD_ID).resolve("season.json");
         Files.createDirectories(target.getParent());
         SeasonJson json = new SeasonJson(SEASON_KEYS[seasonIndex], com.warmod.i18n.Msg.raw("warmod.ui.season." + seasonIndex), formattedDate);
         Files.writeString(target, GSON.toJson(json), StandardCharsets.UTF_8);
      } catch (IOException e) {
         WarMod.LOGGER.error("No se pudo escribir {}/season.json", WarMod.MOD_ID, e);
      }
   }

   private static void install(Path webRoot) throws IOException {
      Path assetDir = webRoot.resolve(WarMod.MOD_ID);
      copyResourceWithVersion("/dynmap_web/season.js", assetDir.resolve("season.js"));
      copyResource("/dynmap_web/flower.png", assetDir.resolve("flower.png"));
      copyResource("/dynmap_web/sun.png", assetDir.resolve("sun.png"));
      copyResource("/dynmap_web/leaf.png", assetDir.resolve("leaf.png"));
      copyResource("/dynmap_web/snowflake.png", assetDir.resolve("snowflake.png"));
      copyResource("/dynmap_web/arc_sun.png", assetDir.resolve("arc_sun.png"));
      copyResource("/dynmap_web/arc_moon.png", assetDir.resolve("arc_moon.png"));
      patchIndexHtml(webRoot.resolve("index.html"));
      cleanupLegacyOverrideCss(webRoot.resolve("css").resolve("override.css"));
   }

   // The very first version of this widget wrote its positioning CSS straight into
   // css/override.css (marked with these begin/end comments) before switching to
   // injecting a <style> tag from season.js instead (specifically to dodge
   // override.css's own lack of cache-busting). Switching approaches never
   // deleted that old block, so it sat there indefinitely: since the current CSS
   // doesn't redeclare every property the old block set (e.g. it no longer puts
   // #skipnight-season in position:absolute at a fixed offset), the old rule kept
   // winning for whatever properties only IT still set - pulling the season box
   // out of the flex row and pinning it to that stale spot instead.
   private static final String LEGACY_CSS_BEGIN = "/* skipnight:begin - auto-generated, do not edit this block */";
   private static final String LEGACY_CSS_END = "/* skipnight:end */";

   private static void cleanupLegacyOverrideCss(Path cssPath) throws IOException {
      if (!Files.exists(cssPath)) {
         return;
      }

      String content = Files.readString(cssPath, StandardCharsets.UTF_8);
      int beginIdx = content.indexOf(LEGACY_CSS_BEGIN);
      int endIdx = content.indexOf(LEGACY_CSS_END);
      if (beginIdx < 0 || endIdx < beginIdx) {
         return;
      }

      String withoutBlock = content.substring(0, beginIdx) + content.substring(endIdx + LEGACY_CSS_END.length()).replaceFirst("^\r?\n", "");
      if (!withoutBlock.equals(content)) {
         Files.writeString(cssPath, withoutBlock, StandardCharsets.UTF_8);
         WarMod.LOGGER.info("Eliminado un bloque CSS de Skipnight obsoleto en {}", cssPath);
      }
   }

   private static void copyResource(String resourcePath, Path target) throws IOException {
      try (InputStream in = SeasonWeb.class.getResourceAsStream(resourcePath)) {
         if (in == null) {
            throw new IOException("Recurso no encontrado en el jar: " + resourcePath);
         }

         Files.createDirectories(target.getParent());
         Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
      }
   }

   // season.js references its own images (arc_sun.png, flower.png, etc.) with no
   // versioning of their own; stamping the mod version into it here (as a ?v=
   // query string on every image URL it uses) is what forces a browser that
   // cached an older image under that same URL to fetch the new one instead.
   private static void copyResourceWithVersion(String resourcePath, Path target) throws IOException {
      String content;
      try (InputStream in = SeasonWeb.class.getResourceAsStream(resourcePath)) {
         if (in == null) {
            throw new IOException("Recurso no encontrado en el jar: " + resourcePath);
         }

         content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      }

      content = content.replace("WARMOD_ASSET_VERSION", modVersion());
      Files.createDirectories(target.getParent());
      Files.writeString(target, content, StandardCharsets.UTF_8);
   }

   private static void patchIndexHtml(Path indexPath) throws IOException {
      if (!Files.exists(indexPath)) {
         WarMod.LOGGER.warn("No se encontro index.html de Dynmap en {} - el widget de estacion no se pudo instalar", indexPath);
         return;
      }

      String content = Files.readString(indexPath, StandardCharsets.UTF_8);
      String scriptTag = "\t<script type=\"text/javascript\" src=\"" + WarMod.MOD_ID + "/season.js?v=" + modVersion() + "\"></script>";

      // Drop any previously installed tag first (regardless of its version query string)
      // so a mod update always forces the browser to fetch the new season.js instead of
      // keeping whatever it had cached under the old URL.
      String patched = content.replaceAll("[ \t]*<script[^>]*src=\"(?:skipnight|warmod)/season\\.js[^\"]*\"[^>]*></script>\r?\n?", "");
      if (!patched.contains(scriptTag)) {
         patched = patched.replaceFirst("(?i)</head>", scriptTag + "\n</head>");
      }

      if (!patched.equals(content)) {
         Files.writeString(indexPath, patched, StandardCharsets.UTF_8);
         WarMod.LOGGER.info("Parcheado {} ({}/season.js v{} cargado)", indexPath, WarMod.MOD_ID, modVersion());
      }
   }

   private static String modVersion() {
      return ModList.get()
         .getModContainerById(WarMod.MOD_ID)
         .map(container -> container.getModInfo().getVersion().toString())
         .orElse("dev");
   }

   private record SeasonJson(String season, String label, String date) {
   }
}
