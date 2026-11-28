package com.warmod.compat.season;

import sereneseasons.api.season.ISeasonState;

/**
 * Shared time offset used to align both the calendar display and the season color
 * blending to real-world equinox/solstice dates. Serene Seasons lays out its 12
 * SubSeasons as three equal thirds per season (Early/Mid/Late), each mapped 1:1 to a
 * calendar month starting on day 1. Astronomically the equinoxes/solstices fall about
 * a third of a month before that (~Mar 20, Jun 21, Sep 23, Dec 21 instead of Apr 1,
 * Jul 1, Oct 1, Jan 1), so shifting the whole cycle back by 1/3 of a SubSeason puts the
 * start of each Mid-SubSeason within a couple of days of the real date.
 */
public final class SeasonShift {
   private SeasonShift() {
   }

   public static int shiftTicks(ISeasonState state) {
      return Math.round(state.getSubSeasonDuration() / 3.0f);
   }
}
