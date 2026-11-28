package com.warmod.domain;

import java.util.HashSet;
import java.util.Set;

public class Faction {
   public String id;
   public String displayName;
   public String founderZoneId;
   public Set<String> memberZoneIds = new HashSet<>();
   public BannerData banner;
   public Integer color;

   public Faction() {
   }

   public Faction(String id, String displayName, String founderZoneId) {
      this.id = id;
      this.displayName = displayName;
      this.founderZoneId = founderZoneId;
      this.memberZoneIds.add(founderZoneId);
   }

   public void normalize() {
      if (this.memberZoneIds == null) {
         this.memberZoneIds = new HashSet<>();
      }
   }
}
