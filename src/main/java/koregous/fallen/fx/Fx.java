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
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shared spectacle for skills. Every method checks {@code effects.performative} itself and does nothing when it is
 * off, so a skill just calls what it wants and the config decides. Display entities are never persistent and are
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

    // ------------------------------------------------------------------ mode

    public FxMode configured() {
        return FxMode.parse(plugin.getConfig().getString("effects.performative", "off"));
    }

    /** The mode in effect in this world: {@code very} falls back to {@code on} outside {@code effects.very-worlds}. */
    public FxMode mode(World w) {
        FxMode m = configured();
        if (m == FxMode.VERY && !veryWorld(w)) return FxMode.ON;
        return m;
    }

    public boolean on(World w) { return mode(w) != FxMode.OFF; }

    public boolean very(World w) { return mode(w) == FxMode.VERY; }

    private boolean veryWorld(World w) {
        List<String> list = plugin.getConfig().getStringList("effects.very-worlds");
        return list.contains("*") || list.contains(w.getName());
    }

    Destruction destruction() { return destruction; }

    // ------------------------------------------------------------------ effects

    /**
     * A funnel of spiral arms that curls inwards while a skill channels. Call once per tick.
     * {@code prog} is 0..1 through the channel, {@code tick} counts up from 0 and spins the arms.
     */
    public void vortex(Location c, double radius, double prog, int tick, Color from, Color to) {
        World w = c.getWorld();
        if (!on(w)) return;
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

    /**
     * A wall of blocks that races outwards from the centre, flattening as it goes. Made of display entities, so the
     * client animates it: one update per segment, not one per tick.
     */
    public void shockwave(Location c, double radius, Material block, Color glow, int ticks) {
        World w = c.getWorld();
        if (!on(w)) return;
        int cap = plugin.getConfig().getInt("effects.display.max-ring-segments", 36);
        int n = Math.max(12, Math.min(cap, (int) (radius * 4)));
        BlockData data = block.createBlockData();
        float chord = (float) (Math.PI * 2 * radius / n * 1.35);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            Transformation start = ringSegment(a, 0.6, 0.35f, 0.9f, 0.35f);
            Transformation end = ringSegment(a, radius, chord, 0.12f, 0.35f);
            BlockDisplay d = w.spawn(c, BlockDisplay.class, e -> {
                e.setBlock(data);
                e.setTransformation(start);
                e.setBrightness(new Display.Brightness(15, 15));
                e.setGlowing(true);
                e.setGlowColorOverride(glow);
                e.setPersistent(false);
            });
            track(d, ticks + 4L);
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (!d.isValid()) return;
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(ticks);
                d.setTransformation(end);
            }, 2L);
        }
    }

    /** A rising double helix of fire, for impacts. */
    public void pillar(Location c, double radius, double height, int ticks, Color from, Color to) {
        World w = c.getWorld();
        if (!on(w)) return;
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
    public void sigil(Location c, double radius, int tick, Color from, Color to) {
        World w = c.getWorld();
        if (!on(w)) return;
        int posts = Math.max(8, (int) (radius * 2.5));
        for (int i = 0; i < posts; i++) {
            double a = Math.PI * 2 * i / posts - tick * 0.03;
            double rise = 0.15 + 0.12 * (1 + Math.sin(tick * 0.25 + i * 1.3)); // flames breathe at different heights
            // count 0: the offset is the direction and extra the speed, so the flame streaks upwards
            w.spawnParticle(Particle.SOUL_FIRE_FLAME, c.getX() + Math.cos(a) * radius, c.getY(),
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

    /**
     * Blocks that circle a moving entity (ice shards round a storm, blades round a whirlwind...). They follow the
     * anchor, bob and tumble, and are driven by the client between updates. Stop the handle when the skill ends;
     * they also vanish on their own if the anchor goes invalid. Returns a no-op handle when effects are off.
     * {@code speed} is radians per tick (negative turns the other way).
     */
    public Orbit orbit(LivingEntity anchor, int count, double radius, double height, double speed,
                       Material block, float size, Color glow) {
        World w = anchor.getWorld();
        if (!on(w)) return Orbit.NONE;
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
     * nothing in any other mode. Needs the casting player so protection plugins can veto each block.
     */
    public void blast(Player source, Location c, double radius) {
        if (!very(c.getWorld())) return;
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

    /** A cube of the given size tumbling about its own centre ({@code angle} in radians). */
    private static Transformation tumble(float size, float angle) {
        Quaternionf rot = new Quaternionf().rotateXYZ(angle, angle * 0.7f, angle * 0.3f);
        Vector3f t = new Vector3f(size / 2f, size / 2f, size / 2f);
        rot.transform(t);
        t.negate();
        return new Transformation(t, rot, new Vector3f(size, size, size), new Quaternionf());
    }

    /**
     * A box of size (sx, sy, sz) standing on the ground at angle {@code a} and distance {@code r} from the
     * centre, its long side along the tangent. The translation is corrected for the display scaling around its
     * corner, so the box is centred on the point and its bottom stays on the ground whatever sy is.
     */
    private static Transformation ringSegment(double a, double r, float sx, float sy, float sz) {
        Quaternionf rot = new Quaternionf().rotateY((float) -(a + Math.PI / 2));
        Vector3f half = new Vector3f(sx / 2f, 0f, sz / 2f);
        rot.transform(half);
        Vector3f t = new Vector3f((float) (Math.cos(a) * r) - half.x, 0.05f, (float) (Math.sin(a) * r) - half.z);
        return new Transformation(t, rot, new Vector3f(sx, sy, sz), new Quaternionf());
    }
}
