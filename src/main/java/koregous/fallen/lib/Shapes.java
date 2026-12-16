package koregous.fallen.lib;

import org.bukkit.Location;

/** Point layouts for particle effects. */
public final class Shapes {
    private Shapes() { }

    @FunctionalInterface
    public interface Point {
        void at(int index, Location location);
    }

    /**
     * Calls {@code point} for {@code count} evenly spaced points on a flat circle, {@code y} above the centre.
     *
     * @param phase rotation in radians (advance it over time to spin the ring)
     */
    public static void circle(Location center, double radius, double y, int count, double phase, Point point) {
        for (int i = 0; i < count; i++) {
            double a = Math.PI * 2 * i / count + phase;
            point.at(i, center.clone().add(Math.cos(a) * radius, y, Math.sin(a) * radius));
        }
    }
}
