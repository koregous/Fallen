package koregous.fallen.form.lycan;

import koregous.fallen.FallenPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Damage over time for the Lycan's Claws. One bleed per target: a new hit refreshes the timer.
 * It pulses every few game ticks (config) and takes health directly (no armor, no hurt flash, no knockback, no sound spam);
 * a bleed that would kill goes through a real damage call so the kill is credited to the Lycan.
 */
public final class BleedManager {
    /** One source of bleed damage on a target (claws, Savage Leap, a Frenzy bleed). Each keeps its own timer. */
    private static final class Part {
        double perPulse;
        int ticksLeft;

        Part(double perPulse, int ticksLeft) {
            this.perPulse = perPulse;
            this.ticksLeft = ticksLeft;
        }
    }

    /**
     * A target bleeds for the strongest part still running, so a Savage Leap bleed (1.0 per pulse) fades back to the
     * claw bleed (0.25 per pulse) when its own timer ends instead of raising the claw bleed for good.
     */
    private static final class Bleed {
        Player source;
        final LivingEntity target;
        final List<Part> parts = new ArrayList<>();
        int interval;
        int age;

        Bleed(Player source, LivingEntity target, int interval) {
            this.source = source;
            this.target = target;
            this.interval = interval;
        }

        void add(int ticks, double perPulse) {
            for (Part part : parts) {
                if (Math.abs(part.perPulse - perPulse) < 1.0E-6) { part.ticksLeft = Math.max(part.ticksLeft, ticks); return; }
            }
            parts.add(new Part(perPulse, ticks));
        }

        int ticksLeft() {
            int most = 0;
            for (Part part : parts) most = Math.max(most, part.ticksLeft);
            return most;
        }

        /** Damage of the next pulse, given that the part must still be running {@code ahead} game ticks from now. */
        double pulse(int ahead) {
            double best = 0;
            for (Part part : parts) if (part.ticksLeft >= ahead) best = Math.max(best, part.perPulse);
            return best;
        }
    }

    /** What Rend took off a target, so a hit that ends up cancelled can give the bleed back. */
    public static final class Saved {
        private final Player source;
        private final LivingEntity target;
        private final List<Part> parts = new ArrayList<>();
        private final int interval;
        private final int age;
        private final double remaining;

        private Saved(Bleed b, double remaining) {
            this.source = b.source;
            this.target = b.target;
            for (Part part : b.parts) parts.add(new Part(part.perPulse, part.ticksLeft));
            this.interval = b.interval;
            this.age = b.age;
            this.remaining = remaining;
        }

        /** Damage the bleed still had left to deal when it was taken. */
        public double remaining() { return remaining; }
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
            b = new Bleed(source, target, intervalTicks);
            active.put(target.getUniqueId(), b);
        }
        b.source = source;
        b.interval = intervalTicks;
        b.add(durationTicks, perPulse);
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    /** True while this target is bleeding from a claw hit, Savage Leap or Eclipse. */
    public boolean isBleeding(LivingEntity target) {
        Bleed b = active.get(target.getUniqueId());
        return b != null && b.ticksLeft() > 0;
    }

    /**
     * Rend: ends this wolf's bleed on the target and returns what it took (null when the target is not bleeding, or
     * the bleed belongs to someone else, e.g. a Wraith's Eclipse). {@link Saved#remaining()} is the damage the bleed
     * still had left to deal. Give it back with {@link #restore} if the hit that triggered the Rend is cancelled.
     */
    public Saved consume(Player source, LivingEntity target) {
        Bleed b = active.get(target.getUniqueId());
        if (b == null || b.ticksLeft() <= 0 || !b.source.getUniqueId().equals(source.getUniqueId())) return null;
        // pulses still to come: the game ticks ahead that land on a multiple of the interval
        double left = 0;
        int ahead = b.ticksLeft();
        for (int k = 1; k <= ahead; k++) {
            if ((b.age + k) % b.interval == 0) left += b.pulse(k);
        }
        active.remove(target.getUniqueId());
        return new Saved(b, left);
    }

    /** Puts back a bleed taken by {@link #consume}. Anything that bled the target since is kept alongside it. */
    public void restore(Saved saved) {
        if (saved == null || !saved.target.isValid() || saved.target.isDead() || !saved.source.isOnline()) return;
        Bleed b = active.get(saved.target.getUniqueId());
        if (b == null) {
            b = new Bleed(saved.source, saved.target, saved.interval);
            b.age = saved.age;
            active.put(saved.target.getUniqueId(), b);
        }
        for (Part part : saved.parts) b.add(part.ticksLeft, part.perPulse);
        if (task == null) task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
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
            if (!t.isValid() || t.isDead() || !b.source.isOnline() || b.ticksLeft() <= 0) { it.remove(); continue; }
            double pulse = b.pulse(1); // the strongest part that is still running this tick
            b.parts.removeIf(part -> --part.ticksLeft < 0);
            if (++b.age % b.interval != 0) continue; // damage comes in pulses, every "interval" game ticks
            // enemies standing in the wolf's Hunting Ground bleed harder
            pulse *= 1.0 + plugin.skills().huntingGround().bleedBonus(b.source, t);
            double hp = t.getHealth();
            if (hp - pulse <= 0) {
                plugin.skills().dealQuiet(b.source, t, hp + 1000); // lethal: real damage, so the kill and its Essence count
                it.remove();
                continue;
            }
            t.setHealth(hp - pulse);
            t.getWorld().spawnParticle(Particle.DUST, t.getLocation().add(0, t.getHeight() * 0.5, 0), 6, 0.2, 0.3, 0.2, 0,
                    new Particle.DustOptions(Color.fromRGB(150, 0, 0), 1.1f));
        }
        if (active.isEmpty() && task != null) { task.cancel(); task = null; }
    }
}
