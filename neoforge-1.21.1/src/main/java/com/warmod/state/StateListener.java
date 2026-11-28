package com.warmod.state;

import java.util.Collection;

public interface StateListener {
   default void stateChanged() {
   }

   default void labelsChanged(Collection<String> zoneIds) {
   }

   default void colorChanged(String zoneId) {
   }

   default void geometryChanged(Collection<String> zoneIds) {
   }
}
