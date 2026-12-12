package koregous.fallen.form.frostling;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import koregous.fallen.fx.Fx;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Skill 3 (ultimate): a storm of winter that follows the caster, slows and chills every enemy inside, and counts as snow weather for Frostborn. */
public final class WinterStormSkill implements ActiveSkill {
    private static final Skill SK = Skill.WINTER_STORM;
    private final FallenPlugin plugin;
    private final FrostEffects frost;
    private static final Color ICE = Color.fromRGB(150, 220, 255);
    private static final Color SNOW = Color.WHITE;
    private final Map<UUID, BukkitTask> running = new HashMap<>();
    private final Map<UUID, List<Fx.Orbit>> orbits = new HashMap<>();

    public WinterStormSkill(FallenPlugin plugin, FrostEffects frost) {
        this.plugin = plugin;
        this.frost = frost;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        final double radius = t.val(SK, "radius", tier);
        ticket.commit(); // ultimate: always resolves, spends all Frenzy on cast
        final long ms = (long) ((t.val(SK, "duration-seconds", tier) + ticket.stacks() * t.flat(SK, "frenzy-seconds", 0.5)) * 1000);
        final int slowAmp = tier >= 2 && choice == 2 ? (int) t.flat(SK, "slow-amplifier-branch-b", 1) : (int) t.flat(SK, "slow-amplifier", 0);
        final double pulseDamage = tier >= 2 && choice == 1 ? t.flat(SK, "pulse-damage", 2) : 0;
        final boolean speed = tier >= 3;
        final int chillStacks = (int) t.flat(SK, "chill-stacks", 1);

        Session s = plugin.forms().peek(p);
        if (s == null) return;
        BukkitTask old = running.remove(p.getUniqueId());
        if (old != null) old.cancel();
        final long end = System.currentTimeMillis() + ms;
        s.stormUntil = end;
        plugin.passives().cleanseNow(p); // anything already on you comes off the moment the storm starts
        p.getWorld().playSound(p.getLocation(), Sound.WEATHER_RAIN_ABOVE, 1.2f, 0.6f);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 0.7f);
        // performative on: an ice burst on cast and shards that circle the caster for the whole storm. very: a temporary crater
        stopOrbits(p);
        plugin.fx().shockwave(p.getLocation(), radius, Material.BLUE_ICE, ICE, 12);
        plugin.fx().pillar(p.getLocation(), Math.min(2.5, radius / 3), 14, 12, SNOW, ICE);
        plugin.fx().blast(p, p.getLocation(), radius * 0.6);
        orbits.put(p.getUniqueId(), List.of(
                plugin.fx().orbit(p, 8, radius * 0.85, 1.0, 0.12, Material.BLUE_ICE, 0.35f, ICE),
                plugin.fx().orbit(p, 5, radius * 0.5, 2.2, -0.18, Material.PACKED_ICE, 0.25f, SNOW)));

        BukkitTask task = new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                long now = System.currentTimeMillis();
                Session cur = plugin.forms().peek(p);
                if (!p.isOnline() || p.isDead() || cur == null || !cur.effectsApplied || cur.stormUntil != end || now >= end) {
                    stop(p);
                    return;
                }
                ticks += 5;
                plugin.passives().cleanseNow(p); // the storm keeps you clean, whatever got through
                Location c = p.getLocation(); // follows the caster
                World w = c.getWorld();
                // the cloud: snow falling from above, a ring marking the edge
                w.spawnParticle(Particle.SNOWFLAKE, c.clone().add(0, 3, 0), 25, radius * 0.5, 0.5, radius * 0.5, 0.02);
                w.spawnParticle(Particle.CLOUD, c.clone().add(0, 3.6, 0), 4, radius * 0.4, 0.15, radius * 0.4, 0.0);
                FrostEffects.ring(c, radius, 28, 0.2);
                if (ticks % 20 == 0) plugin.fx().shockwave(c, radius, Material.PACKED_ICE, ICE, 8);

                boolean pulse = pulseDamage > 0 && ticks % 20 == 0;
                for (LivingEntity e : w.getNearbyLivingEntities(c, radius)) {
                    if (!plugin.targeting().isTarget(p, e)) continue;
                    frost.slow(e, 30, slowAmp);
                    if (ticks % 20 == 0 && chillStacks > 0) plugin.skills().chill().addStacks(p, e, chillStacks);
                    if (pulse) plugin.skills().deal(p, SK, e, pulseDamage);
                }
                if (speed) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 30, 0, true, false, false));
            }
        }.runTaskTimer(plugin, 0L, 5L);
        running.put(p.getUniqueId(), task);
    }

    private void stopOrbits(Player p) {
        List<Fx.Orbit> list = orbits.remove(p.getUniqueId());
        if (list != null) list.forEach(Fx.Orbit::stop);
    }

    private void stop(Player p) {
        BukkitTask t = running.remove(p.getUniqueId());
        if (t != null) t.cancel();
        stopOrbits(p);
        Session s = plugin.forms().peek(p);
        if (s != null) s.stormUntil = 0;
    }

    /** Transformation ended or the player died. */
    public void abort(Player p) { stop(p); }
}
