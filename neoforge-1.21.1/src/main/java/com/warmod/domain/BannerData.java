package com.warmod.domain;

import java.util.List;

public record BannerData(String baseColor, List<BannerData.Layer> layers) {
   public List<BannerData.Layer> layers() {
      return this.layers == null ? List.of() : this.layers;
   }

   public record Layer(String pattern, String color) {
   }
}
