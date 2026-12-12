package koregous.fallen.fx;

import koregous.fallen.FallenPlugin;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Shared spectacle for skills. Every method checks {@code effects.enhanced} / {@code effects.destructive} itself and does
 * nothing when the setting is off or the skill tier is below {@code effects.min-tier}, so a skill just calls what it wants and the config decides. Display entities are never persistent and are
 * all removed on shutdown, so a crash or reload cannot leave any behind.
 */
public final class Fx {
    private final FallenPlugin plugin;
    private final Destruction destruction;
    private final Set<Display> live = new HashSet<>();

    public Fx(FallenPlugin plugin) {
        this.plugin = plugin;
        this.destruction = new Destruction(plugin, this);
    }

    public void start() { destruction.start(); }

    public void shutdown() {
        for (Display d : new HashSet<>(live)) if (d.isValid()) d.remove();
        live.clear();
        destruction.shutdown();
    }

    // ------------------------------------------------------------------ switches

    /**
     * {@code effects.enhanced}: extra visual effects (funnels, pillars, orbiting shards, sigils). They only
     * show from {@code effects.min-tier} up, so the base tiers keep their original, cheap look.
     */
    public boolean extra(int tier) {
        var cfg = plugin.getConfig();
        return cfg.getBoolean("effects.enhanced", true) && tier >= minTier();
    }

    /**
     * {@code effects.destructive}: temporary block destruction around big hits. Independent of the visuals, gated by
     * the same tier, and limited to {@code effects.destructive-worlds}.
     */
    public boolean destructive(World w, int tier) {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean("effects.destructive", false) || tier < minTier()) return false;
        List<String> worlds = cfg.getStringList("effects.destructive-worlds");
        return worlds.contains("*") || worlds.contains(w.getName());
    }

    private int minTier() { return Math.max(1, plugin.getConfig().getInt("effects.min-tier", 3)); }

    Destruction destruction() { return destruction; }

    // ------------------------------------------------------------------ effects

    /**
     * A funnel of spiral arms that curls inwards while a skill channels. Call once per tick.
     * {@code prog} is 0..1 through the channel, {@code tick} counts up from 0 and spins the arms.
     */
    public void vortex(int tier, Location c, double radius, double prog, int tick, Color from, Color to) {
        World w = c.getWorld();
        if (!extra(tier)) return;
        Particle.DustTransition dust = new Particle.DustTransition(from, to, 1.6f);
        int arms = 3;
        double phase = tick * 0.30;
        for (int arm = 0; arm < arms; arm++) {
            double base = phase + arm * (Math.PI * 2 / arms);
            for (int i = 0; i < 10; i++) {
                double t = i / 9.0;                                   // 0 = outer edge, 1 = centre
                double r = Math.max(0.3, radius * (1.0 - t) * (1.0 - 0.6 * prog));
                double a = base + t * 2.2;                            // the arms curl inwards
                double y = 0.2 + t * (0.8 + 2.5 * prog);              // the funnel rises as the channel completes
                w.spawnParticle(Particle.DUST_COLOR_TRANSITION,
                        c.getX() + Math.cos(a) * r, c.getY() + y, c.getZ() + Math.sin(a) * r,
                        1, 0, 0, 0, 0, dust);
            }
        }
    }

    /** A rising double helix of fire, for impacts. */
    public void pillar(int tier, Location c, double radius, double height, int ticks, Color from, Color to) {
        World w = c.getWorld();
        if (!extra(tier)) return;
        Particle.DustTransition dust = new Particle.DustTransition(from, to, 2.0f);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                t++;
                if (t > ticks) { cancel(); return; }
                double frac = t / (double) ticks;
                double y = height * frac;
                double rr = radius * (1.0 - 0.5 * frac);
                for (int trail = 0; trail < 3; trail++) {
                    double yy = y - trail * 0.8;
                    if (yy < 0) break;
                    for (int k = 0; k < 2; k++) {
                        double a = t * 0.7 - trail * 0.5 + k * Math.PI;
                        w.spawnParticle(Particle.DUST_COLOR_TRANSITION,
                                c.getX() + Math.cos(a) * rr, c.getY() + yy, c.getZ() + Math.sin(a) * rr,
                                1, 0, 0, 0, 0, dust);
                    }
                }
                w.spawnParticle(Particle.FLAME, c.getX(), c.getY() + y, c.getZ(), 3, rr * 0.3, 0.2, rr * 0.3, 0.02);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /**
     * Rim flames and a counter-rotating dashed ring for a lingering circle on the ground. Call every few ticks while
     * the circle lasts; {@code tick} spins it.
     */
    public void sigil(int tier, Location c, double radius, int tick, Color from, Color to) {
        sigil(tier, c, radius, tick, from, to, Particle.SOUL_FIRE_FLAME);
    }

    /** Same, with the particle the rim posts burn with (a green spore, a red ember...). */
    public void sigil(int tier, Location c, double radius, int tick, Color from, Color to, Particle post) {
        World w = c.getWorld();
        if (!extra(tier)) return;
        int posts = Math.max(8, (int) (radius * 2.5));
        for (int i = 0; i < posts; i++) {
            double a = Math.PI * 2 * i / posts - tick * 0.03;
            double rise = 0.15 + 0.12 * (1 + Math.sin(tick * 0.25 + i * 1.3)); // flames breathe at different heights
            // count 0: the offset is the direction and extra the speed, so the flame streaks upwards
            w.spawnParticle(post, c.getX() + Math.cos(a) * radius, c.getY(),
                    c.getZ() + Math.sin(a) * radius, 0, 0, rise, 0, 1.0);
        }
        Particle.DustTransition dust = new Particle.DustTransition(from, to, 1.2f);
        int dashes = 24;
        double inner = radius * 0.8;
        for (int i = 0; i < dashes; i++) {
            if (((i + tick / 5) & 1) != 0) continue;
            double a = Math.PI * 2 * i / dashes + tick * 0.06;
            w.spawnParticle(Particle.DUST_COLOR_TRANSITION, c.getX() + Math.cos(a) * inner, c.getY() + 0.15,
                    c.getZ() + Math.sin(a) * inner, 1, 0, 0, 0, 0, dust);
        }
    }

    // ------------------------------------------------------------------ more effects

    /** A burst of block shards flung out and let fall (display entities, visual only; nothing is destroyed). */
    public void shards(int tier, Location at, Material block, int count, double power) {
        if (!extra(tier)) return;
        World w = at.getWorld();
        int n = Math.min(count, plugin.getConfig().getInt("effects.display.max-shards", 12));
        BlockData data = block.createBlockData();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < n; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            double dist = (1.2 + rnd.nextDouble() * 2.8) * power;
            float height = (float) ((1.5 + rnd.nextDouble() * 2.5) * power);
            float size = 0.2f + rnd.nextFloat() * 0.2f;
            float spin = rnd.nextFloat() * 4f;
            Vector3f apex = new Vector3f((float) (Math.cos(a) * dist * 0.6), height, (float) (Math.sin(a) * dist * 0.6));
            Vector3f land = new Vector3f((float) (Math.cos(a) * dist), 0f, (float) (Math.sin(a) * dist));
            BlockDisplay d = w.spawn(at, BlockDisplay.class, e -> {
                e.setBlock(data);
                e.setPersistent(false);
                e.setTransformation(tumble(size, 0f));
            });
            track(d, 22L);
            var sched = plugin.getServer().getScheduler();
            sched.runTaskLater(plugin, () -> {
                if (!d.isValid()) return;
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(8);
                d.setTransformation(tumble(size, spin, apex));
            }, 2L);
            sched.runTaskLater(plugin, () -> {
                if (!d.isValid()) return;
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(8);
                d.setTransformation(tumble(size, spin * 2f, land));
            }, 11L);
        }
    }

    /**
     * A glowing mote that curves from {@code from} to a target that may move (souls rushing to their caster).
     * {@code to} returns null when the target is gone, which ends the stream.
     */
    public void stream(int tier, Location from, Supplier<Location> to, Color a, Color b, int ticks) {
        if (!extra(tier)) return;
        World w = from.getWorld();
        Particle.DustTransition dust = new Particle.DustTransition(a, b, 1.3f);
        double side = ThreadLocalRandom.current().nextBoolean() ? 1 : -1;
        Vector start = from.toVector();
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                t++;
                Location end = to.get();
                if (end == null || t > ticks) { cancel(); return; }
                Vector e = end.toVector();
                Vector chord = e.clone().subtract(start);
                Vector perp = new Vector(-chord.getZ(), 0, chord.getX());
                if (perp.lengthSquared() > 1.0e-6) perp.normalize().multiply(side * Math.min(2.0, chord.length() * 0.35));
                Vector ctrl = start.clone().add(chord.clone().multiply(0.5)).add(perp).add(new Vector(0, 1.2, 0));
                double f = t / (double) ticks;
                for (int k = 0; k < 3; k++) {
                    double ff = Math.max(0, f - k * 0.05);
                    ff = ff * ff; // accelerates as it nears the target
                    double u = 1 - ff;
                    double x = u * u * start.getX() + 2 * u * ff * ctrl.getX() + ff * ff * e.getX();
                    double y = u * u * start.getY() + 2 * u * ff * ctrl.getY() + ff * ff * e.getY();
                    double z = u * u * start.getZ() + 2 * u * ff * ctrl.getZ() + ff * ff * e.getZ();
                    w.spawnParticle(Particle.DUST_COLOR_TRANSITION, x, y, z, 1, 0, 0, 0, 0, dust);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** A slowly turning shell of particles (a dome over a zone) for {@code ticks}. */
    public void dome(int tier, Location c, double radius, int ticks, Color from, Color to) {
        if (!extra(tier)) return;
        World w = c.getWorld();
        Particle.DustTransition dust = new Particle.DustTransition(from, to, 1.4f);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                t += 3;
                if (t > ticks) { cancel(); return; }
                double spin = t * 0.05;
                for (int m = 0; m < 5; m++) { // meridians
                    double phi = spin + m * (Math.PI * 2 / 5);
                    for (int j = 1; j <= 6; j++) {
                        double el = (Math.PI / 2) * j / 6.5;
                        w.spawnParticle(Particle.DUST_COLOR_TRANSITION,
                                c.getX() + radius * Math.cos(el) * Math.cos(phi), c.getY() + radius * Math.sin(el),
                                c.getZ() + radius * Math.cos(el) * Math.sin(phi), 1, 0, 0, 0, 0, dust);
                    }
                }
                for (int lat = 1; lat <= 2; lat++) { // two latitude rings
                    double el = Math.toRadians(25 + 30 * lat);
                    double rr = radius * Math.cos(el);
                    for (int k = 0; k < 12; k++) {
                        double a = spin * 0.6 + k * (Math.PI * 2 / 12);
                        w.spawnParticle(Particle.DUST_COLOR_TRANSITION, c.getX() + rr * Math.cos(a),
                                c.getY() + radius * Math.sin(el), c.getZ() + rr * Math.sin(a), 1, 0, 0, 0, 0, dust);
                    }
                }
            }
        }.runTaskTimer(plugin, 1L, 3L);
    }

    /** A line of dust between two points: the trace of a blink. */
    public void afterimage(int tier, Location a, Location b, Color color) {
        if (!extra(tier)) return;
        World w = a.getWorld();
        Particle.DustTransition dust = new Particle.DustTransition(color, Color.BLACK, 1.3f);
        Vector from = a.toVector().add(new Vector(0, 0.9, 0));
        Vector line = b.toVector().add(new Vector(0, 0.9, 0)).subtract(from);
        double len = line.length();
        if (len < 0.5) return;
        int points = Math.min(40, (int) (len / 0.4));
        Vector step = line.multiply(1.0 / points);
        Vector cur = from.clone();
        for (int i = 0; i <= points; i++) {
            w.spawnParticle(Particle.DUST_COLOR_TRANSITION, cur.getX(), cur.getY(), cur.getZ(), 1, 0.05, 0.1, 0.05, 0, dust);
            cur.add(step);
        }
    }

    /** An expanding sphere of dust, for a splash or a blast that is round and not a ring. */
    public void sphereBurst(int tier, Location c, double radius, Color from, Color to, int ticks) {
        if (!extra(tier)) return;
        World w = c.getWorld();
        Particle.DustTransition dust = new Particle.DustTransition(from, to, 1.2f);
        int n = 36;
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                t++;
                if (t > ticks) { cancel(); return; }
                double f = t / (double) ticks;
                double r = radius * (1 - (1 - f) * (1 - f));
                for (int i = 0; i < n; i++) { // evenly spread points on the sphere
                    double y = 1 - 2 * (i + 0.5) / n;
                    double rr = Math.sqrt(1 - y * y);
                    double a = i * 2.399963; // golden angle
                    w.spawnParticle(Particle.DUST_COLOR_TRANSITION, c.getX() + Math.cos(a) * rr * r, c.getY() + y * r,
                            c.getZ() + Math.sin(a) * rr * r, 1, 0, 0, 0, 0, dust);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Particles that drift upwards from random spots on a disc, for {@code ticks}. */
    public void rise(int tier, Location c, double radius, int ticks, Particle particle, int perPulse) {
        if (!extra(tier)) return;
        World w = c.getWorld();
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                t += 4;
                if (t > ticks) { cancel(); return; }
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                for (int i = 0; i < perPulse; i++) {
                    double a = rnd.nextDouble() * Math.PI * 2;
                    double d = Math.sqrt(rnd.nextDouble()) * radius;
                    // count 0: the offset is the direction and extra the speed, so each one floats up
                    w.spawnParticle(particle, c.getX() + Math.cos(a) * d, c.getY() + 0.1, c.getZ() + Math.sin(a) * d,
                            0, 0, 0.12, 0, 1.0);
                }
            }
        }.runTaskTimer(plugin, 1L, 4L);
    }

    /** A few coloured motes at a point: the wake of a projectile. Call every tick along its path. */
    public void trail(int tier, Location at, Color from, Color to) {
        if (!extra(tier)) return;
        Particle.DustTransition dust = new Particle.DustTransition(from, to, 1.2f);
        at.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, at, 3, 0.1, 0.1, 0.1, 0, dust);
    }

    /** A double helix twisting along a straight line (a thrown spear's path). */
    public void twist(int tier, Location from, Vector dir, double length, Color a, Color b) {
        if (!extra(tier)) return;
        World w = from.getWorld();
        Vector d = dir.clone().normalize();
        Vector up = Math.abs(d.getY()) > 0.95 ? new Vector(1, 0, 0) : new Vector(0, 1, 0);
        Vector u = d.clone().crossProduct(up).normalize();
        Vector v = d.clone().crossProduct(u).normalize();
        Particle.DustTransition dust = new Particle.DustTransition(a, b, 1.0f);
        for (double dist = 0.8; dist <= length; dist += 0.35) {
            for (int strand = 0; strand < 2; strand++) {
                double ang = dist * 2.8 + strand * Math.PI;
                Location p = from.clone().add(d.clone().multiply(dist))
                        .add(u.clone().multiply(Math.cos(ang) * 0.3)).add(v.clone().multiply(Math.sin(ang) * 0.3));
                w.spawnParticle(Particle.DUST_COLOR_TRANSITION, p, 1, 0, 0, 0, 0, dust);
            }
        }
    }

    /** Jagged lines of crumbs running outwards along the ground from a point. */
    public void cracks(int tier, Location c, double length, int lines, Material block) {
        if (!extra(tier)) return;
        World w = c.getWorld();
        BlockData data = block.createBlockData();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double base = rnd.nextDouble() * Math.PI * 2;
        for (int i = 0; i < lines; i++) {
            double a = base + i * (Math.PI * 2 / lines) + rnd.nextDouble() * 0.3;
            double len = length * (0.6 + rnd.nextDouble() * 0.4);
            double wobble = 0;
            for (double dist = 0.5; dist <= len; dist += 0.35) {
                wobble += (rnd.nextDouble() - 0.5) * 0.3;
                w.spawnParticle(Particle.BLOCK, c.getX() + Math.cos(a + wobble) * dist, c.getY() + 0.1,
                        c.getZ() + Math.sin(a + wobble) * dist, 1, 0.04, 0.02, 0.04, 0, data);
            }
        }
    }

    /** {@link #sigil} drawn every few ticks for a fixed time, for a circle that is not driven by a skill loop. */
    public void sigilFor(int tier, Location c, double radius, int ticks, Color from, Color to) {
        if (!extra(tier)) return;
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (t > ticks) { cancel(); return; }
                sigil(tier, c, radius, t, from, to);
                t += 5;
            }
        }.runTaskTimer(plugin, 0L, 5L);
    }

    /** Three parallel claw marks scratched into the ground at a random spot of a field. */
    public void claws(int tier, Location center, double radius, Color color) {
        if (!extra(tier)) return;
        World w = center.getWorld();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double ang = rnd.nextDouble() * Math.PI * 2;
        double dist = rnd.nextDouble() * radius * 0.8;
        Location o = center.clone().add(Math.cos(ang) * dist, 0.15, Math.sin(ang) * dist);
        double dir = rnd.nextDouble() * Math.PI;
        Vector along = new Vector(Math.cos(dir), 0, Math.sin(dir));
        Vector side = new Vector(-along.getZ(), 0, along.getX()).multiply(0.45);
        Particle.DustOptions opts = new Particle.DustOptions(color, 1.5f);
        for (int k = -1; k <= 1; k++) {
            for (double d = -1.2; d <= 1.2; d += 0.3) {
                w.spawnParticle(Particle.DUST, o.clone().add(along.clone().multiply(d)).add(side.clone().multiply(k)),
                        1, 0, 0, 0, 0, opts);
            }
        }
    }

    /**
     * Blocks that circle a moving entity (ice shards round a storm, blades round a whirlwind...). They follow the
     * anchor, bob and tumble, and are driven by the client between updates. Stop the handle when the skill ends;
     * they also vanish on their own if the anchor goes invalid. Returns a no-op handle when effects are off.
     * {@code speed} is radians per tick (negative turns the other way).
     */
    public Orbit orbit(int tier, LivingEntity anchor, int count, double radius, double height, double speed,
                       Material block, float size, Color glow) {
        World w = anchor.getWorld();
        if (!extra(tier)) return Orbit.NONE;
        int n = Math.max(1, Math.min(count, plugin.getConfig().getInt("effects.display.max-orbit-shards", 12)));
        BlockData data = block.createBlockData();
        List<BlockDisplay> shards = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            BlockDisplay d = w.spawn(anchor.getLocation(), BlockDisplay.class, e -> {
                e.setBlock(data);
                e.setBrightness(new Display.Brightness(15, 15));
                e.setGlowing(true);
                e.setGlowColorOverride(glow);
                e.setPersistent(false);
                e.setTeleportDuration(2);
                e.setTransformation(tumble(size, 0f));
            });
            live.add(d);
            shards.add(d);
        }
        Orbit orbit = new Orbit(this, shards);
        orbit.task = new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!anchor.isValid()) { orbit.stop(); return; }
                t += 2;
                Location base = anchor.getLocation();
                for (int i = 0; i < shards.size(); i++) {
                    BlockDisplay d = shards.get(i);
                    if (!d.isValid()) continue;
                    double a = t * speed + i * (Math.PI * 2 / shards.size());
                    double bob = 0.25 * Math.sin(t * 0.2 + i);
                    d.teleport(base.clone().add(Math.cos(a) * radius, height + bob, Math.sin(a) * radius));
                    d.setInterpolationDelay(0);
                    d.setInterpolationDuration(2);
                    d.setTransformation(tumble(size, t * 0.15f + i));
                }
            }
        }.runTaskTimer(plugin, 2L, 2L);
        return orbit;
    }

    /** Handle for {@link #orbit}: call {@link #stop()} when the skill ends. Safe to call twice. */
    public static final class Orbit {
        static final Orbit NONE = new Orbit(null, List.of());
        private final Fx fx;
        private final List<BlockDisplay> shards;
        private BukkitTask task;

        private Orbit(Fx fx, List<BlockDisplay> shards) {
            this.fx = fx;
            this.shards = shards;
        }

        public void stop() {
            if (task != null) { task.cancel(); task = null; }
            for (BlockDisplay d : shards) {
                if (fx != null) fx.live.remove(d);
                if (d.isValid()) d.remove();
            }
        }
    }

    /**
     * The destructive part of {@code very}: carves a temporary crater around {@code c} and flings debris. Does
     * nothing unless {@code effects.destructive} is on for this tier and world. Needs the casting player so protection plugins can veto each block.
     */
    public void blast(int tier, Player source, Location c, double radius) {
        if (!destructive(c.getWorld(), tier)) return;
        destruction.crater(source, c, radius);
    }

    // ------------------------------------------------------------------ internals

    /** Remembers a display entity and removes it after {@code lifeTicks}. */
    void track(Display d, long lifeTicks) {
        live.add(d);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            live.remove(d);
            if (d.isValid()) d.remove();
        }, lifeTicks);
    }

    /** A cube of the given size tumbling about its own centre ({@code angle} in radians), its centre at {@code centre}. */
    private static Transformation tumble(float size, float angle, Vector3f centre) {
        Quaternionf rot = new Quaternionf().rotateXYZ(angle, angle * 0.7f, angle * 0.3f);
        Vector3f t = new Vector3f(size / 2f, size / 2f, size / 2f);
        rot.transform(t);
        t.negate().add(centre);
        return new Transformation(t, rot, new Vector3f(size, size, size), new Quaternionf());
    }

    private static Transformation tumble(float size, float angle) { return tumble(size, angle, new Vector3f()); }

}
