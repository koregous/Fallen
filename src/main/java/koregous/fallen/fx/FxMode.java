package koregous.fallen.fx;

import java.util.Locale;

/**
 * {@code effects.performative}: how much spectacle skills produce.
 * <ul>
 *   <li>{@link #OFF}: the original, lightweight particles only.</li>
 *   <li>{@link #ON}: shaped particles and display-entity effects. Never touches terrain.</li>
 *   <li>{@link #VERY}: everything in ON, plus temporary block destruction (see {@link Destruction}).</li>
 * </ul>
 * YAML turns an unquoted {@code off} / {@code on} into a boolean, so {@code false} and {@code true} are accepted too.
 */
public enum FxMode {
    OFF, ON, VERY;

    public static FxMode parse(String raw) {
        if (raw == null) return OFF;
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "very" -> VERY;
            case "on", "true" -> ON;
            default -> OFF;
        };
    }
}
