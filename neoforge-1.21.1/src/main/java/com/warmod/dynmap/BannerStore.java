package com.warmod.dynmap;

import com.warmod.WarMod;
import com.warmod.domain.BannerData;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

public final class BannerStore {
   private static final String SUBDIR = "warmod/banners";
   private final Path bannerDir;

   public BannerStore(Path dynmapWebRoot) {
      this.bannerDir = dynmapWebRoot.resolve("warmod/banners");
   }

   public Optional<String> store(String zoneId, BannerData banner) {
      try {
         Files.createDirectories(this.bannerDir);
         Files.write(this.bannerDir.resolve(zoneId + ".png"), BannerRenderer.toPng(banner));
         int version = banner == null ? 0 : banner.hashCode();
         return Optional.of("warmod/banners/" + zoneId + ".png?v=" + Integer.toHexString(version) + "-" + BannerRenderer.VERSION);
      } catch (RuntimeException | IOException var4) {
         WarMod.LOGGER.warn("Could not write banner image for zone '{}' under {}", new Object[]{zoneId, this.bannerDir, var4});
         return Optional.empty();
      }
   }

   public void delete(String zoneId) {
      try {
         Files.deleteIfExists(this.bannerDir.resolve(zoneId + ".png"));
      } catch (IOException var3) {
         WarMod.LOGGER.warn("Could not delete banner image for zone '{}'", zoneId, var3);
      }
   }
}
