package koregous.fallen.lib;

import org.bukkit.Location;
import org.bukkit.block.Block;

public final class Locations {
    private Locations() { }

    /** Puts a point on the floor near it (up out of a block, or down off a ledge). */
    public static Location ground(Location l) {
        Block b = l.getBlock();
        for (int i = 0; i < 2 && !b.isPassable(); i++) b = b.getRelative(0, 1, 0);
        for (int i = 0; i < 4 && b.getRelative(0, -1, 0).isPassable() && b.getY() > l.getWorld().getMinHeight(); i++) {
            b = b.getRelative(0, -1, 0);
        }
        return new Location(l.getWorld(), l.getX(), b.getY(), l.getZ());
    }
}
