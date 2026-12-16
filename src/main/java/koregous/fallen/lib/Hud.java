package koregous.fallen.lib;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;

/** Pieces of an action bar line. */
public final class Hud {
    private Hud() { }

    /** A running ultimate or buff: "LABEL 3.4s". The label keeps {@code color}; the time is white. */
    public static Component timer(String label, TextColor color, long untilMs, long now) {
        return Component.text(label + " ", color)
                .append(Component.text(TimeText.tenths(TimeText.left(untilMs, now)) + "s", NamedTextColor.WHITE));
    }

    /** {@code filled} of {@code total} cells, e.g. a resource bar or charge pips. */
    public static Component bar(int filled, int total, String full, String empty, TextColor on, TextColor off) {
        int n = Math.max(0, Math.min(total, filled));
        return Component.empty()
                .append(Component.text(full.repeat(n), on))
                .append(Component.text(empty.repeat(Math.max(0, total - n)), off));
    }
}
