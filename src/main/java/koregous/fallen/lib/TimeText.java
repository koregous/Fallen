package koregous.fallen.lib;

import java.util.Locale;

/** Cooldown and timer numbers. The text never carries the "s" unit; callers add it where they want it. */
public final class TimeText {
    private TimeText() { }

    /** Seconds from {@code now} until {@code untilMs} (epoch ms), never below zero. */
    public static double left(long untilMs, long now) {
        return Math.max(0, (untilMs - now) / 1000.0);
    }

    /** One decimal: "3.4". */
    public static String tenths(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    /** No decimals, rounded half up: "3". Apply {@link Math#ceil} first for a countdown that never shows 0 early. */
    public static String whole(double value) {
        return String.format(Locale.ROOT, "%.0f", value);
    }
}
