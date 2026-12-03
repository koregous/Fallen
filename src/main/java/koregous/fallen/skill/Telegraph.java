package koregous.fallen.skill;

import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/** Shared ground-targeting and ground-marking helpers (Hellcircle, Cataclysm). */
public final class Telegraph {
    private Telegraph() { }

    /**
     * Where the player is aiming: the block the crosshair hits within range, or a point on the ground in front of
     * the player when nothing is hit.
     */
    public static Location aimPoint(Player p, double range, double fallbackDistance) {
        World w = p.getWorld();
        Location eye = p.getEyeLocation();
        RayTraceResult r = w.rayTraceBlocks(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true);
        if (r != null && r.getHitPosition() != null) {
            return r.getHitPosition().toLocation(w);
        }
        Vector f = eye.getDirection().setY(0);
        if (f.lengthSquared() < 1.0e-4) f = new Vector(0, 0, 1);
        return p.getLocation().add(f.normalize().multiply(Math.min(range, fallbackDistance)));
    }

    /** Flat ring of coloured dust (readable by everyone nearby). */
    public static void ring(Location c, double radius, Color color, float size) {
        World w = c.getWorld();
        int n = Math.max(24, (int) (radius * 6));
        Particle.DustOptions opt = new Particle.DustOptions(color, size);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            w.spawnParticle(Particle.DUST, c.clone().add(Math.cos(a) * radius, 0.15, Math.sin(a) * radius), 1, 0, 0, 0, 0, opt);
        }
    }

    /** The Hellcircle rune: soul-fire ring with two overlapping triangles inside. */
    public static void drawCircle(Location c, double radius, int ticks) {
        World w = c.getWorld();
        double spin = ticks * 0.05;
        int n = 40;
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n + spin;
            w.spawnParticle(Particle.SOUL_FIRE_FLAME, c.clone().add(Math.cos(a) * radius, 0.1, Math.sin(a) * radius), 1, 0, 0, 0, 0);
        }
        double inner = radius * 0.6;
        for (int tri = 0; tri < 2; tri++) {
            for (int k = 0; k < 3; k++) {
                double a1 = Math.PI * 2 * k / 3 + tri * Math.PI / 3 - spin;
                double a2 = Math.PI * 2 * (k + 1) / 3 + tri * Math.PI / 3 - spin;
                for (int s = 0; s < 5; s++) {
                    double f = s / 5.0;
                    double x = Math.cos(a1) * (1 - f) + Math.cos(a2) * f;
                    double z = Math.sin(a1) * (1 - f) + Math.sin(a2) * f;
                    w.spawnParticle(Particle.FLAME, c.clone().add(x * inner, 0.1, z * inner), 1, 0, 0, 0, 0);
                }
            }
        }
    }
}
