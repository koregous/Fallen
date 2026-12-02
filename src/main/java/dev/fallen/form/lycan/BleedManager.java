package dev.fallen.form.lycan;

import dev.fallen.FallenPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Damage over time for the Lycan's Claws. One bleed per target: a new hit refreshes the timer.
 * It pulses every few game ticks (config) and takes health directly (no armor, no hurt flash, no knockback, no sound spam);
 * a bleed that would kill goes through a real damage call so the kill is credited to the Lycan.
 */
public final class BleedManager {
    private static final class Bleed {
        Player source;
        final LivingEntity target;
        int ticksLeft;
        double perPulse;
        int interval;
        int age;

        Bleed(Player source, LivingEntity target, int ticks, double perPulse, int interval) {
            this.source = source;
            this.target = target;
            this.ticksLeft = ticks;
            this.perPulse = perPulse;
            this.interval = interval;
        }
    }

    private final FallenPlugin plugin;
    private final Map<UUID, Bleed> active = new HashMap<>();
    private BukkitTask task;

    public BleedManager(FallenPlugin plugin) { this.plugin = plugin; }

    public void apply(Player source, LivingEntity target, int durationTicks, double perPulse, int intervalTicks) {
        if (durationTicks <= 0 || perPulse <= 0) return;
        intervalTicks = Math.max(1, intervalTicks);
        Bleed b = active.get(target.getUniqueId());
        if (b == null) {
            active.put(target.getUniqueId(), new Bleed(source, target, durationTicks, perPulse, intervalTicks));
        } else {
            b.source = source;
            b.ticksLeft = Math.max(b.ticksLeft, durationTicks);
            b.perPulse = Math.max(b.perPulse, perPulse);
            b.interval = intervalTicks;
        }
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    /** True while this target is bleeding from a claw hit, Pounce or Eclipse. */
    public boolean isBleeding(LivingEntity target) {
        Bleed b = active.get(target.getUniqueId());
        return b != null && b.ticksLeft > 0;
    }

    /**
     * Rend: ends this wolf's bleed on the target and returns the damage it still had left to deal (0 when the target
     * is not bleeding, or the bleed belongs to someone else, e.g. a Wraith's Eclipse).
     */
    public double consume(Player source, LivingEntity target) {
        Bleed b = active.get(target.getUniqueId());
        if (b == null || b.ticksLeft <= 0 || !b.source.getUniqueId().equals(source.getUniqueId())) return 0;
        // pulses still to come: the game ticks left that land on a multiple of the interval
        int pulses = (b.age + b.ticksLeft) / b.interval - b.age / b.interval;
        active.remove(target.getUniqueId());
        return Math.max(0, pulses) * b.perPulse;
    }

    /** Damage that skips armor and the hurt flash, like a bleed pulse. A lethal amount goes through a real damage call so the kill counts. */
    public void burst(Player source, LivingEntity target, double dmg) {
        if (dmg <= 0 || !target.isValid() || target.isDead()) return;
        double hp = target.getHealth();
        if (hp - dmg <= 0) plugin.skills().dealQuiet(source, target, hp + 1000);
        else target.setHealth(hp - dmg);
    }

    private void tick() {
        Iterator<Bleed> it = active.values().iterator();
        while (it.hasNext()) {
            Bleed b = it.next();
            LivingEntity t = b.target;
            if (!t.isValid() || t.isDead() || !b.source.isOnline() || b.ticksLeft-- <= 0) { it.remove(); continue; }
            if (++b.age % b.interval != 0) continue; // damage comes in pulses, every "interval" game ticks
            double hp = t.getHealth();
            if (hp - b.perPulse <= 0) {
                plugin.skills().dealQuiet(b.source, t, hp + 1000); // lethal: real damage, so the kill and its Essence count
                it.remove();
                continue;
            }
            t.setHealth(hp - b.perPulse);
            {
                t.getWorld().spawnParticle(Particle.DUST, t.getLocation().add(0, t.getHeight() * 0.5, 0), 6, 0.2, 0.3, 0.2, 0,
                        new Particle.DustOptions(Color.fromRGB(150, 0, 0), 1.1f));
            }
        }
        if (active.isEmpty() && task != null) { task.cancel(); task = null; }
    }
}
