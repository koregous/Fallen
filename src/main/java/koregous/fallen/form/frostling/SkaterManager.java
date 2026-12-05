package koregous.fallen.form.frostling;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Frostborn's Skater: a Frostling is faster on snow, ice and its own frost trail. Sprinting on the ground lays that
 * trail (server-side cells, shown with particles, no blocks are touched). Enemies standing on it are slowed and
 * chilled, so skating circles around a mob builds Chill for the shatter.
 *
 * <p>The speed boost is read before the trail is laid, so a straight sprint over bare ground is not boosted by its own
 * trail; doubling back over it is.
 */
public final class SkaterManager {
    private static final Set<Material> COLD = EnumSet.of(Material.SNOW, Material.SNOW_BLOCK, Material.POWDER_SNOW,
            Material.ICE, Material.PACKED_ICE, Material.BLUE_ICE, Material.FROSTED_ICE);

    private static final class Cell {
        final World world;
        final double x, y, z;
        final long expires;
        Cell(World world, double x, double y, double z, long expires) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.expires = expires;
        }
    }

    private final FallenPlugin plugin;
    private final FrostEffects frost;
    private final ChillManager chill;
    private final NamespacedKey key;
    private final Map<UUID, Deque<Cell>> trails = new HashMap<>();
    private final Map<UUID, Location> lastCell = new HashMap<>();
    private final Map<UUID, Double> boost = new HashMap<>();
    private int beat;

    public SkaterManager(FallenPlugin plugin, FrostEffects frost, ChillManager chill) {
        this.plugin = plugin;
        this.frost = frost;
        this.chill = chill;
        this.key = new NamespacedKey(plugin, "skater_speed");
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L);
    }

    private void tick() {
        beat++;
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Session s = plugin.forms().peek(p);
            if (s == null || !s.effectsApplied || s.form != Form.FROSTLING || p.isDead()) {
                clear(p);
                continue;
            }
            PlayerData d = plugin.store().get(p);
            int tier = d.tier(Skill.FROSTBORN);
            setBoost(p, onCold(p, now) ? plugin.tuning().val(Skill.FROSTBORN, "skater-speed", tier) : 0);
            if (p.isSprinting() && p.isOnGround()) lay(p, now);
            if (beat % 5 == 0) trailTick(p, now, beat % 10 == 0);
        }
    }

    // ------------------------------------------------------------------ speed

    private boolean onCold(Player p, long now) {
        Location at = p.getLocation();
        if (COLD.contains(at.getBlock().getType())) return true; // a snow layer, or powder snow, around the feet
        Block under = at.clone().subtract(0, 0.1, 0).getBlock();
        if (COLD.contains(under.getType())) return true;
        Deque<Cell> q = trails.get(p.getUniqueId());
        if (q == null) return false;
        for (Cell c : q) {
            if (c.expires <= now || c.world != at.getWorld()) continue;
            double dx = c.x - at.getX(), dz = c.z - at.getZ();
            if (dx * dx + dz * dz < 1.44 && Math.abs(c.y - at.getY()) < 1.5) return true;
        }
        return false;
    }

    private void setBoost(Player p, double amount) {
        UUID id = p.getUniqueId();
        Double cur = boost.get(id);
        AttributeInstance inst = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (inst == null) return;
        if (amount <= 0) {
            if (cur != null) { removeMod(inst); boost.remove(id); }
            return;
        }
        if (cur != null && cur.doubleValue() == amount) return;
        removeMod(inst);
        inst.addTransientModifier(new AttributeModifier(key, amount, AttributeModifier.Operation.ADD_SCALAR));
        boost.put(id, amount);
    }

    private void removeMod(AttributeInstance inst) {
        for (AttributeModifier m : new HashSet<>(inst.getModifiers())) {
            if (m.getKey().equals(key)) inst.removeModifier(m);
        }
    }

    // ------------------------------------------------------------------ trail

    private void lay(Player p, long now) {
        UUID id = p.getUniqueId();
        Location here = p.getLocation();
        Location last = lastCell.get(id);
        if (last != null && last.getWorld() == here.getWorld() && last.distanceSquared(here) < 1.0) return;
        lastCell.put(id, here.clone());
        Deque<Cell> q = trails.computeIfAbsent(id, k -> new ArrayDeque<>());
        long life = (long) (plugin.tuning().flat(Skill.FROSTBORN, "trail-seconds", 4) * 1000);
        q.addLast(new Cell(here.getWorld(), here.getX(), here.getY(), here.getZ(), now + life));
        int max = Math.max(1, (int) plugin.tuning().flat(Skill.FROSTBORN, "trail-max-cells", 40));
        while (q.size() > max) q.removeFirst();
    }

    /** Draws the trail; once a second it also slows and chills the enemies standing on it. */
    private void trailTick(Player p, long now, boolean effects) {
        Deque<Cell> q = trails.get(p.getUniqueId());
        if (q == null) return;
        while (!q.isEmpty() && q.peekFirst().expires <= now) q.removeFirst();
        if (q.isEmpty()) { trails.remove(p.getUniqueId()); return; }

        int stacks = (int) plugin.tuning().flat(Skill.FROSTBORN, "trail-chill-stacks", 1);
        int slowAmp = (int) plugin.tuning().flat(Skill.FROSTBORN, "trail-slow-amplifier", 0);
        Set<UUID> done = new HashSet<>();
        for (Cell c : q) {
            c.world.spawnParticle(Particle.SNOWFLAKE, c.x, c.y + 0.1, c.z, 2, 0.35, 0.05, 0.35, 0.0);
            if (!effects) continue;
            Location mid = new Location(c.world, c.x, c.y + 0.5, c.z);
            for (LivingEntity e : c.world.getNearbyLivingEntities(mid, 1.0, 1.5, 1.0)) {
                if (!plugin.targeting().isTarget(p, e) || !done.add(e.getUniqueId())) continue;
                frost.slow(e, 30, slowAmp);
                chill.addStacks(p, e, stacks);
            }
        }
    }

    /** The form ended, or the player is no longer a Frostling: boost and trail go. */
    public void clear(Player p) {
        UUID id = p.getUniqueId();
        trails.remove(id);
        lastCell.remove(id);
        if (boost.remove(id) != null) {
            AttributeInstance inst = p.getAttribute(Attribute.MOVEMENT_SPEED);
            if (inst != null) removeMod(inst);
        }
    }
}
