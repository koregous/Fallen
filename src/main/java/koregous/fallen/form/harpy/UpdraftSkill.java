package koregous.fallen.form.harpy;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Skill 1: launch straight up and carry nearby allies. 2A leaves a thermal, 2B blows enemies away. */
public final class UpdraftSkill implements ActiveSkill {
    private static final Skill SK = Skill.UPDRAFT;

    private final FallenPlugin plugin;
    private final HarpyManager harpy;
    private final Map<UUID, BukkitTask> thermals = new HashMap<>();

    public UpdraftSkill(FallenPlugin plugin, HarpyManager harpy) {
        this.plugin = plugin;
        this.harpy = harpy;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();
        double power = t.val(SK, "power", tier) + ticket.stacks() * t.flat(SK, "frenzy-power", 0.04);
        if (ticket.stacks() > 0) ticket.commit();
        plugin.skills().grantFullCharge(p);

        Location base = p.getLocation().clone();
        World w = base.getWorld();
        p.setVelocity(new Vector(0, power, 0));
        harpy.takeOff(s);

        double allyRadius = t.flat(SK, "ally-radius", 4);
        for (Player other : w.getNearbyPlayers(base, allyRadius)) {
            if (other.equals(p) || !plugin.targeting().isAlly(p, other)) continue;
            other.setVelocity(new Vector(0, t.flat(SK, "ally-power", 0.8), 0));
            slowFall(other, t.flat(SK, "ally-slow-fall-seconds", 4));
        }
        for (LivingEntity e : w.getNearbyLivingEntities(base, allyRadius)) {
            if (plugin.dummies().isDummy(e)) plugin.skills().touch(p, SK, e);
        }

        if (tier >= 2 && choice == 2) { // Gale Force
            double r = t.flat(SK, "force-radius", 3);
            for (LivingEntity e : w.getNearbyLivingEntities(base, r)) {
                if (!plugin.targeting().isTarget(p, e)) continue;
                Vector out = e.getLocation().toVector().subtract(base.toVector()).setY(0);
                if (out.lengthSquared() < 1.0e-4) out = new Vector(0, 0, 1);
                e.setVelocity(out.normalize().multiply(t.flat(SK, "force-knockback", 1.2)).setY(0.4));
                e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                        (int) (t.flat(SK, "force-slow-seconds", 3) * 20), 1, false, true, false));
            }
        }

        HarpyEffects.wings(p, 1.3, -0.6);
        w.spawnParticle(Particle.GUST_EMITTER_SMALL, base, 1, 0, 0, 0, 0);
        w.spawnParticle(Particle.CLOUD, base, 30, 0.8, 0.1, 0.8, 0.08);
        w.playSound(base, Sound.ENTITY_BREEZE_WIND_BURST, 1f, 0.9f);
        w.playSound(base, Sound.ENTITY_ENDER_DRAGON_FLAP, 1f, 1.2f);
        plugin.fx().feathers(tier, base.clone().add(0, 1, 0), 10);
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (++ticks > 10) { cancel(); return; }
                HarpyEffects.column(base, 1.2, 8, ticks);
            }
        }.runTaskTimer(plugin, 0L, 1L);

        if (tier >= 2 && choice == 1) thermal(p, base);
    }

    /** Thermal: a column that keeps throwing the Harpy and allies upward. */
    private void thermal(Player p, Location base) {
        var t = plugin.tuning();
        double radius = t.flat(SK, "thermal-radius", 1.8);
        double height = t.flat(SK, "thermal-height", 10);
        double lift = t.flat(SK, "thermal-lift", 0.55);
        int total = (int) (t.flat(SK, "thermal-seconds", 4) * 20);
        abort(p);
        BukkitTask task = new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 2;
                if (ticks > total || !p.isOnline()) { cancel(); thermals.remove(p.getUniqueId()); return; }
                HarpyEffects.column(base, radius, height, ticks);
                for (Player other : base.getWorld().getPlayers()) {
                    Location l = other.getLocation();
                    double dx = l.getX() - base.getX(), dz = l.getZ() - base.getZ(), dy = l.getY() - base.getY();
                    if (dx * dx + dz * dz > radius * radius || dy < -1 || dy > height) continue;
                    if (!other.equals(p) && !plugin.targeting().isAlly(p, other)) continue;
                    // the first ticks belong to the launch itself
                    if (ticks < 20 || other.isSneaking()) continue;
                    Vector v = l.getDirection().setY(0).multiply(0.15).setY(lift);
                    other.setVelocity(v);
                    if (other.equals(p)) {
                        Session s = plugin.forms().peek(p);
                        if (s != null && !s.lifted) harpy.takeOff(s);
                    }
                    slowFall(other, 2);
                }
            }
        }.runTaskTimer(plugin, 2L, 2L);
        thermals.put(p.getUniqueId(), task);
    }

    private static void slowFall(Player p, double seconds) {
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, (int) (seconds * 20), 0, true, false, true));
    }

    public void abort(Player p) {
        BukkitTask task = thermals.remove(p.getUniqueId());
        if (task != null) task.cancel();
    }
}
