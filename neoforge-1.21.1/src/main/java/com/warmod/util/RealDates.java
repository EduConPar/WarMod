package com.warmod.util;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

public final class RealDates {
    private RealDates() {
    }

    /**
     * Rounds a real-world timestamp down to the start of its minute (drops seconds and
     * milliseconds). Signed/copied-date tooltips only ever show minute-level precision,
     * but two copies crafted a few milliseconds apart (e.g. across separate shift-click
     * "quick move" iterations) would otherwise carry different timestamps and refuse to
     * stack with each other. Truncating makes same-minute copies byte-for-byte equal
     * without losing the hour/minute the tooltip actually displays.
     */
    public static long truncateToMinute(long timestampMillis) {
        return Instant.ofEpochMilli(timestampMillis).truncatedTo(ChronoUnit.MINUTES).toEpochMilli();
    }
}
