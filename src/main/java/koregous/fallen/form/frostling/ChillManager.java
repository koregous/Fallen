package koregous.fallen.form.frostling;

import koregous.fallen.FallenPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * The Frostling combo. Frostblade hits, Icedust, the frost trail and the Winter Storm build Chill stacks on an enemy;
 * at {@code chill.threshold} stacks it freezes; a frozen enemy is what Glacial Pulse shatters. Stacks fade a few
 * seconds after the last one, and a thawed or shattered enemy cannot be chilled again for a short moment, so nothing
 * can be locked down forever.
 */
public final class ChillManager {
    private final FallenPlugin plugin;
    private final FrostEffects frost;
    private final Map<UUID, Chill> records = new HashMap<>();

    private static final class Chill {
        final LivingEntity target;
        int stacks;
        long expiresAt;   // the stacks fade at this time
        long frozenUntil;
        long immuneUntil; // no new stacks until then
        Chill(LivingEntity target) { this.target = target; }
    }

    public ChillManager(FallenPlugin plugin, FrostEffects frost) {
        this.plugin = plugin;
        this.frost = frost;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 10L);
    }

    private double cfg(String key, double def) { return plugin.getConfig().getDouble("chill." + key, def); }

    public int threshold() { return Math.max(1, (int) cfg("threshold", 4)); }

    // ------------------------------------------------------------------ queries

    public int stacksOf(Entity e) {
        Chill c = e == null ? null : records.get(e.getUniqueId());
        return c == null || System.currentTimeMillis() >= c.expiresAt ? 0 : c.stacks;
    }

    public boolean isFrozen(Entity e) {
        Chill c = e == null ? null : records.get(e.getUniqueId());
        return c != null && System.currentTimeMillis() < c.frozenUntil;
    }

    // ------------------------------------------------------------------ building and freezing

    /** Adds Chill to a valid target. Returns its stacks afterwards (0 when nothing was added). */
    public int addStacks(Player src, LivingEntity target, int n) {
        if (n <= 0 || target == null || !target.isValid() || target.isDead()) return 0;
        if (!plugin.targeting().isTarget(src, target)) return 0;
        long now = System.currentTimeMillis();
        Chill c = records.computeIfAbsent(target.getUniqueId(), id -> new Chill(target));
        if (now < c.frozenUntil || now < c.immuneUntil) return 0; // frozen already, or just thawed
        if (now >= c.expiresAt) c.stacks = 0;
        c.stacks = Math.min(threshold(), c.stacks + n);
        c.expiresAt = now + (long) (cfg("duration-seconds", 4) * 1000);

        World w = target.getWorld();
        Location top = target.getLocation().add(0, target.getHeight() * 0.6, 0);
        w.spawnParticle(Particle.SNOWFLAKE, top, 3 + c.stacks * 2, 0.25, 0.3, 0.25, 0.02);
        w.playSound(top, Sound.BLOCK_GLASS_HIT, 0.4f, 0.8f + 0.2f * c.stacks);
        if (c.stacks >= threshold()) freeze(src, c, now);
        return c.stacks;
    }

    private void freeze(Player src, Chill c, long now) {
        LivingEntity t = c.target;
        long ms = (long) (cfg("freeze-seconds", 1.6) * 1000);
        int ticks = (int) (ms / 50);
        c.stacks = 0;
        c.frozenUntil = now + ms;
        c.immuneUntil = c.frozenUntil + (long) (cfg("refreeze-immune-seconds", 3) * 1000);
        if (frost.bossLike(t)) frost.slow(t, ticks, (int) cfg("boss-slow-amplifier", 2)); // bosses are slowed, not held
        else frost.freeze(t, ticks);

        World w = t.getWorld();
        Location mid = t.getLocation().add(0, t.getHeight() * 0.5, 0);
        w.spawnParticle(Particle.SNOWFLAKE, mid, 30, 0.4, 0.5, 0.4, 0.05);
        w.playSound(mid, Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 1.1f);
        int frenzy = plugin.getConfig().getInt("frenzy.frostling-sources.freeze", 1);
        if (frenzy > 0) plugin.skills().addFrenzy(src, frenzy);
    }

    /** Breaks a freeze (Glacial Pulse). Returns true if the target was frozen. */
    public boolean shatter(LivingEntity e) {
        Chill c = records.get(e.getUniqueId());
        long now = System.currentTimeMillis();
        if (c == null || now >= c.frozenUntil) return false;
        c.frozenUntil = 0;
        c.stacks = 0;
        c.immuneUntil = now + (long) (cfg("shatter-immune-seconds", 2) * 1000);
        frost.thaw(e);
        return true;
    }

    // ------------------------------------------------------------------ upkeep

    private void tick() {
        long now = System.currentTimeMillis();
        Iterator<Chill> it = records.values().iterator();
        while (it.hasNext()) {
            Chill c = it.next();
            LivingEntity t = c.target;
            if (!t.isValid() || t.isDead()) { it.remove(); continue; }
            if (c.stacks > 0 && now >= c.expiresAt) c.stacks = 0;
            boolean frozen = now < c.frozenUntil;
            Location mid = t.getLocation().add(0, t.getHeight() * 0.6, 0);
            if (frozen) t.getWorld().spawnParticle(Particle.SNOWFLAKE, mid, 8, 0.35, 0.45, 0.35, 0.01);
            else if (c.stacks > 0) t.getWorld().spawnParticle(Particle.SNOWFLAKE, mid, 1 + c.stacks, 0.25, 0.3, 0.25, 0.01);
            if (c.stacks == 0 && !frozen && now >= c.immuneUntil) it.remove();
        }
    }
}
