package koregous.fallen.form.frostling;

import koregous.fallen.FallenPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Shared Frostling helpers: slow, freeze (immobilize), fang particles, ground lookup. */
public final class FrostEffects {
    static final Particle.DustOptions WHITE = new Particle.DustOptions(Color.WHITE, 1.2f);
    static final Particle.DustOptions BLUE = new Particle.DustOptions(Color.fromRGB(80, 170, 255), 1.2f);

    private final FallenPlugin plugin;
    private final Set<UUID> unaware = new HashSet<>();

    public FrostEffects(FallenPlugin plugin) { this.plugin = plugin; }

    /** Applies Slowness without weakening a stronger slow the target already has. */
    public void slow(LivingEntity e, int ticks, int amplifier) {
        PotionEffect cur = e.getPotionEffect(PotionEffectType.SLOWNESS);
        if (cur != null && cur.getAmplifier() > amplifier && cur.getDuration() >= ticks) return;
        e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, amplifier, false, true, false));
    }

    /** Immobilizes: Slowness VII (cannot walk), frost overlay, and mobs lose their AI for the duration (not bosses). */
    public void freeze(LivingEntity e, int ticks) {
        if (ticks <= 0) return;
        e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 6, false, true, false));
        e.setFreezeTicks(Math.min(e.getMaxFreezeTicks(), Math.max(e.getFreezeTicks(), ticks + 40)));
        World w = e.getWorld();
        w.spawnParticle(Particle.SNOWFLAKE, e.getLocation().add(0, e.getHeight() / 2, 0), 12, 0.3, 0.4, 0.3, 0.02);
        if (e instanceof Mob m && !bossLike(m) && m.isAware() && unaware.add(m.getUniqueId())) {
            m.setAware(false);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                unaware.remove(m.getUniqueId());
                if (m.isValid()) m.setAware(true);
            }, ticks);
        }
    }

    /** Bosses (max health at or above stagger.immune-max-health) are slowed instead of frozen. */
    public boolean bossLike(LivingEntity e) {
        AttributeInstance max = e.getAttribute(Attribute.MAX_HEALTH);
        return max != null && max.getValue() >= plugin.getConfig().getDouble("stagger.immune-max-health", 100);
    }

    /** Ends a freeze early (a shatter): the Slowness, the frost overlay and the lost awareness all come back. */
    public void thaw(LivingEntity e) {
        e.removePotionEffect(PotionEffectType.SLOWNESS);
        e.setFreezeTicks(0);
        if (e instanceof Mob m && unaware.remove(m.getUniqueId()) && m.isValid()) m.setAware(true);
    }

    /** Puts a point on the floor near it (up out of a block, or down off a ledge). */
    public static Location ground(Location l) {
        Block b = l.getBlock();
        for (int i = 0; i < 2 && !b.isPassable(); i++) b = b.getRelative(0, 1, 0);
        for (int i = 0; i < 4 && b.getRelative(0, -1, 0).isPassable() && b.getY() > l.getWorld().getMinHeight(); i++) {
            b = b.getRelative(0, -1, 0);
        }
        return new Location(l.getWorld(), l.getX(), b.getY(), l.getZ());
    }

    /** One fang: a narrowing cone of blue and white dust with a snowflake tip. */
    public static void fang(Location base) {
        World w = base.getWorld();
        for (double h = 0; h <= 1.5; h += 0.3) {
            double r = 0.55 * (1 - h / 1.5);
            int pts = h < 1.2 ? 6 : 1;
            for (int i = 0; i < pts; i++) {
                double a = Math.PI * 2 * i / pts + h;
                Location at = base.clone().add(Math.cos(a) * r, h, Math.sin(a) * r);
                w.spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0, (i % 2 == 0) ? WHITE : BLUE);
            }
        }
        w.spawnParticle(Particle.SNOWFLAKE, base.clone().add(0, 1.5, 0), 3, 0.1, 0.1, 0.1, 0.01);
    }

    public static void ring(Location c, double radius, int points, double y) {
        World w = c.getWorld();
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            Location at = c.clone().add(Math.cos(a) * radius, y, Math.sin(a) * radius);
            w.spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0, i % 2 == 0 ? WHITE : BLUE);
            if (i % 3 == 0) w.spawnParticle(Particle.SNOWFLAKE, at, 1, 0.05, 0.05, 0.05, 0.01);
        }
    }
}
