package koregous.fallen.fx;

import koregous.fallen.FallenPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Temporary terrain damage for {@code effects.destructive: true}.
 * <ul>
 *   <li>Every block is offered to protection plugins as a {@link BlockBreakEvent} by the casting player. If
 *       anything cancels it, the block stays. Without a casting player nothing is destroyed.</li>
 *   <li>Blocks with block-entity data (chests, spawners, signs...), unbreakable blocks and anything harder than
 *       {@code effects.destruction.max-hardness} are never touched. Nothing drops.</li>
 *   <li>Every destroyed block is put back after {@code effects.destruction.restore-seconds}, unless something else was
 *       built there in the meantime. Pending restores are saved to {@code restore.yml}, so a crash does not leave
 *       holes: they are repaired on the next start.</li>
 *   <li>Work is spread over ticks ({@code blocks-per-tick}), so one big blast cannot stall the server.</li>
 * </ul>
 */
final class Destruction {
    private record Pending(UUID world, int x, int y, int z, String data, long at) { }

    private final FallenPlugin plugin;
    private final Fx fx;
    private final PriorityQueue<Pending> pending = new PriorityQueue<>(Comparator.comparingLong(Pending::at));
    private final File file;
    private BukkitTask task;
    private boolean dirty;
    private long lastSave;

    Destruction(FallenPlugin plugin, Fx fx) {
        this.plugin = plugin;
        this.fx = fx;
        this.file = new File(plugin.getDataFolder(), "restore.yml");
    }

    void start() {
        loadLeftovers();
        task = new BukkitRunnable() {
            @Override
            public void run() {
                restoreDue();
                if (dirty && System.currentTimeMillis() - lastSave > 2000) save();
            }
        }.runTaskTimer(plugin, 20L, 5L);
    }

    void shutdown() {
        if (task != null) task.cancel();
        restoreAll();
        save();
    }

    // ------------------------------------------------------------------ crater

    void crater(Player source, Location center, double radius) {
        var cfg = plugin.getConfig();
        boolean askProtection = cfg.getBoolean("effects.destruction.fire-break-event", true);
        if (askProtection && source == null) return; // nobody to ask for: leave the terrain alone
        int max = Math.max(1, cfg.getInt("effects.destruction.max-blocks", 150));
        int perTick = Math.max(1, cfg.getInt("effects.destruction.blocks-per-tick", 40));
        double maxHard = cfg.getDouble("effects.destruction.max-hardness", 5.0);
        int depth = Math.max(1, cfg.getInt("effects.destruction.crater-depth", 3));
        int debrisCap = Math.max(0, cfg.getInt("effects.destruction.debris", 20));
        long restoreMs = (long) (cfg.getDouble("effects.destruction.restore-seconds", 30) * 1000);

        List<Block> candidates = collect(center, radius, depth, max);
        if (candidates.isEmpty()) return;

        new BukkitRunnable() {
            int i = 0;
            int debris = 0;

            @Override
            public void run() {
                long now = System.currentTimeMillis();
                int done = 0;
                while (i < candidates.size() && done < perTick) {
                    Block b = candidates.get(i);
                    int order = i++;
                    done++;
                    if (!breakable(b, maxHard)) continue;
                    if (askProtection) {
                        BlockBreakEvent ev = new BlockBreakEvent(b, source);
                        ev.setDropItems(false);
                        ev.setExpToDrop(0);
                        Bukkit.getPluginManager().callEvent(ev);
                        if (ev.isCancelled()) continue;
                    }
                    BlockData old = b.getBlockData();
                    pending.add(new Pending(b.getWorld().getUID(), b.getX(), b.getY(), b.getZ(),
                            old.getAsString(), now + restoreMs + order * 15L));
                    dirty = true;
                    b.setType(Material.AIR, false);
                    if (debris < debrisCap && ThreadLocalRandom.current().nextDouble() < 0.3) {
                        debris++;
                        debris(b.getLocation(), old, center);
                    }
                }
                if (i >= candidates.size()) cancel();
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** Blocks to carve: deepest at the centre, shallower and ragged towards the rim, nearest the centre first. */
    private List<Block> collect(Location c, double radius, int depth, int max) {
        World w = c.getWorld();
        int cx = c.getBlockX(), cy = c.getBlockY(), cz = c.getBlockZ();
        int r = (int) Math.ceil(radius);
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        List<Block> out = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double hd = Math.sqrt(dx * dx + dz * dz);
                if (hd > radius) continue;
                double edge = hd / radius;
                if (edge > 0.6 && rnd.nextDouble() < (edge - 0.6) * 1.2) continue; // ragged rim
                int layers = 1 + (int) Math.round((depth - 1) * (1.0 - edge));
                int surface = Integer.MIN_VALUE;
                for (int dy = 2; dy >= -3; dy--) {
                    Block b = w.getBlockAt(cx + dx, cy + dy, cz + dz);
                    if (!b.isPassable() && !b.isLiquid()) { surface = cy + dy; break; }
                }
                if (surface == Integer.MIN_VALUE) continue;
                for (int k = 0; k < layers; k++) out.add(w.getBlockAt(cx + dx, surface - k, cz + dz));
            }
        }
        out.sort(Comparator.comparingDouble(b -> b.getLocation().add(0.5, 0.5, 0.5).distanceSquared(c)));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    private static boolean breakable(Block b, double maxHardness) {
        Material m = b.getType();
        if (m.isAir() || b.isLiquid()) return false;
        float hard = m.getHardness();
        if (hard < 0 || hard > maxHardness) return false; // bedrock and friends, obsidian and harder
        return !(b.getState(false) instanceof TileState); // chests, spawners, signs, banners...
    }

    /** One block flung up and out and let fall again, animated by the client. */
    private void debris(Location at, BlockData data, Location center) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        World w = at.getWorld();
        Vector out = at.toVector().subtract(center.toVector()).setY(0);
        if (out.lengthSquared() < 1.0e-4) out = new Vector(rnd.nextDouble(-1, 1), 0, rnd.nextDouble(-1, 1));
        if (out.lengthSquared() < 1.0e-4) out = new Vector(0, 0, 1);
        out.normalize();
        double dist = 2 + rnd.nextDouble() * 4;
        float height = (float) (3 + rnd.nextDouble() * 4);
        Vector3f apex = new Vector3f((float) (out.getX() * dist * 0.6), height, (float) (out.getZ() * dist * 0.6));
        Vector3f land = new Vector3f((float) (out.getX() * dist), 0f, (float) (out.getZ() * dist));
        Quaternionf spin1 = new Quaternionf().rotateXYZ(rnd.nextFloat() * 3f, rnd.nextFloat() * 3f, rnd.nextFloat() * 3f);
        Quaternionf spin2 = new Quaternionf().rotateXYZ(rnd.nextFloat() * 6f, rnd.nextFloat() * 6f, rnd.nextFloat() * 6f);
        Vector3f one = new Vector3f(1, 1, 1);

        BlockDisplay d = w.spawn(at, BlockDisplay.class, e -> {
            e.setBlock(data);
            e.setPersistent(false);
            e.setTransformation(new Transformation(new Vector3f(), new Quaternionf(), one, new Quaternionf()));
        });
        fx.track(d, 22L);
        var sched = plugin.getServer().getScheduler();
        sched.runTaskLater(plugin, () -> {
            if (!d.isValid()) return;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(8);
            d.setTransformation(new Transformation(apex, spin1, one, new Quaternionf()));
        }, 2L);
        sched.runTaskLater(plugin, () -> {
            if (!d.isValid()) return;
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(8);
            d.setTransformation(new Transformation(land, spin2, one, new Quaternionf()));
        }, 11L);
    }

    // ------------------------------------------------------------------ restoring

    private void restoreDue() {
        long now = System.currentTimeMillis();
        int budget = Math.max(1, plugin.getConfig().getInt("effects.destruction.blocks-per-tick", 40)) * 5;
        while (budget-- > 0 && !pending.isEmpty() && pending.peek().at() <= now) {
            Pending p = pending.poll();
            if (!apply(p, false)) { // chunk or world not loaded: try again later
                pending.add(new Pending(p.world(), p.x(), p.y(), p.z(), p.data(), now + 10_000L));
            }
            dirty = true;
        }
    }

    private void restoreAll() {
        List<Pending> all = new ArrayList<>(pending);
        pending.clear();
        for (Pending p : all) {
            if (!apply(p, true)) pending.add(p); // world gone: keep it for the next start
        }
        dirty = true;
    }

    /** Puts one block back. Returns false only when it could not be tried (world or chunk not loaded). */
    private boolean apply(Pending p, boolean loadChunk) {
        World w = Bukkit.getWorld(p.world());
        if (w == null) return false;
        if (!loadChunk && !w.isChunkLoaded(p.x() >> 4, p.z() >> 4)) return false;
        Block b = w.getBlockAt(p.x(), p.y(), p.z());
        Material cur = b.getType();
        // only into the hole: anything a player built there since is theirs
        if (cur.isAir() || cur == Material.FIRE || cur == Material.SOUL_FIRE || cur == Material.LIGHT) {
            try {
                b.setBlockData(Bukkit.createBlockData(p.data()), false);
            } catch (IllegalArgumentException ignored) { /* unknown block data from another version: drop it */ }
        }
        return true;
    }

    // ------------------------------------------------------------------ crash safety

    private void save() {
        dirty = false;
        lastSave = System.currentTimeMillis();
        if (pending.isEmpty()) {
            if (file.exists() && !file.delete()) plugin.getLogger().warning("Could not delete restore.yml");
            return;
        }
        List<String> lines = new ArrayList<>(pending.size());
        for (Pending p : pending) lines.add(p.world() + "|" + p.x() + "|" + p.y() + "|" + p.z() + "|" + p.data());
        YamlConfiguration y = new YamlConfiguration();
        y.set("pending", lines);
        try {
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not save restore.yml: " + ex.getMessage());
        }
    }

    /** Blocks that were still missing when the server stopped or crashed: put them back right away. */
    private void loadLeftovers() {
        if (!file.exists()) return;
        for (String line : YamlConfiguration.loadConfiguration(file).getStringList("pending")) {
            String[] f = line.split("\\|", 5);
            if (f.length < 5) continue;
            try {
                pending.add(new Pending(UUID.fromString(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]),
                        Integer.parseInt(f[3]), f[4], 0L));
            } catch (IllegalArgumentException ignored) { /* corrupt line */ }
        }
        if (!pending.isEmpty()) {
            plugin.getLogger().info("Restoring " + pending.size() + " blocks left over from a Fallen blast.");
            dirty = true;
        }
    }
}
