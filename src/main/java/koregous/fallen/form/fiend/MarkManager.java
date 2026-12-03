package koregous.fallen.form.fiend;

import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Skill;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Hexbolt marks: marked entities take bonus damage. */
public final class MarkManager {
    private record Mark(long expiresAt, double bonus, boolean spread, long durationMs) { }

    private final FallenPlugin plugin;
    private final Map<UUID, Mark> marks = new HashMap<>();

    public MarkManager(FallenPlugin plugin) { this.plugin = plugin; }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 10L);
    }

    public void mark(LivingEntity e, long durationMs, double bonus, boolean spread) {
        marks.put(e.getUniqueId(), new Mark(System.currentTimeMillis() + durationMs, bonus, spread, durationMs));
    }

    public double bonus(Entity e) {
        Mark m = marks.get(e.getUniqueId());
        if (m == null || System.currentTimeMillis() > m.expiresAt) return 0;
        return m.bonus;
    }

    /** Marked living entities inside a horizontal circle (a few blocks of vertical tolerance). */
    public List<LivingEntity> markedIn(World w, Location c, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : w.getNearbyLivingEntities(c, radius, 4.0, radius)) {
            double dx = e.getLocation().getX() - c.getX();
            double dz = e.getLocation().getZ() - c.getZ();
            if (dx * dx + dz * dz > radius * radius) continue;
            if (bonus(e) > 0) out.add(e);
        }
        return out;
    }

    public void onDeath(LivingEntity victim, Player killer) {
        Mark m = marks.remove(victim.getUniqueId());
        if (m == null || !m.spread || System.currentTimeMillis() > m.expiresAt) return;
        double r = plugin.tuning().flat(Skill.HEXBOLT, "spread-radius", 6);
        for (LivingEntity e : victim.getWorld().getNearbyLivingEntities(victim.getLocation(), r)) {
            if (e.equals(victim) || !plugin.targeting().isTarget(killer, e)) continue;
            if (bonus(e) > 0) continue;
            mark(e, m.durationMs, m.bonus, true);
            e.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, e.getLocation().add(0, 1, 0), 12, 0.3, 0.5, 0.3, 0.02);
        }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Mark>> it = marks.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Mark> en = it.next();
            Entity e = Bukkit.getEntity(en.getKey());
            if (e == null || !e.isValid() || now > en.getValue().expiresAt) {
                it.remove();
                continue;
            }
            e.getWorld().spawnParticle(Particle.ANGRY_VILLAGER, e.getLocation().add(0, e.getHeight() + 0.4, 0), 1, 0.1, 0.1, 0.1, 0);
        }
    }
}
