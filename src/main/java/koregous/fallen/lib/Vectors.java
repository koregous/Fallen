package koregous.fallen.lib;

import org.bukkit.Location;
import org.bukkit.util.Vector;

/** Horizontal directions that never come out as zero or NaN. */
public final class Vectors {
    private Vectors() { }

    /** {@code v} flattened and normalised, or +Z when there is no horizontal part. Changes and may return {@code v}. */
    public static Vector flat(Vector v) {
        v.setY(0);
        if (v.lengthSquared() < 1.0e-4) v = new Vector(0, 0, 1);
        return v.normalize();
    }

    /** The horizontal way {@code from} is facing. */
    public static Vector facing(Location from) {
        return flat(from.getDirection());
    }

    /** The horizontal direction from {@code origin} to {@code target}, for knockback. */
    public static Vector away(Location origin, Location target) {
        return flat(target.toVector().subtract(origin.toVector()));
    }
}
