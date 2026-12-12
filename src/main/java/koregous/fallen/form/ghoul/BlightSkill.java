package koregous.fallen.form.ghoul;

import org.bukkit.Material;
import org.bukkit.Color;
import koregous.fallen.fx.Fx;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Skill 3, the Ghoul ultimate. A zone of rot follows you: enemies inside gain a Venom stack every half second, their
 * Venom pulses twice as fast and Virulence builds twice as fast. It speeds the poison up and adds no burst of its
 * own. Needs full Frenzy and spends all of it (each stack adds time).
 */
public final class BlightSkill implements ActiveSkill {
    private static final Skill SK = Skill.BLIGHT;
    private final FallenPlugin plugin;
    private final VenomManager venom;
    private final Map<UUID, BukkitTask> running = new HashMap<>();
    private final Map<UUID, Fx.Orbit> orbits = new HashMap<>();
    private static final Color VENOM = Color.fromRGB(110, 190, 60);
    private static final Color ROT = Color.fromRGB(78, 105, 24);

    public BlightSkill(FallenPlugin plugin, VenomManager venom) {
        this.plugin = plugin;
        this.venom = venom;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();
        ticket.commit(); // ultimate: always resolves, spends all Frenzy on cast
        final double radius = t.val(SK, "radius", tier);
        final long ms = (long) ((t.val(SK, "duration-seconds", tier) + ticket.stacks() * t.flat(SK, "frenzy-seconds", 0.5)) * 1000);
        final boolean miasma = tier >= 2 && choice == 2;
        final int slowAmp = (int) t.flat(SK, "slow-amplifier", 0);

        BukkitTask old = running.remove(p.getUniqueId());
        if (old != null) old.cancel();
        stopOrbit(p);
        final long end = System.currentTimeMillis() + ms;
        s.blightUntil = end;
        s.blightTier = tier;
        s.blightChoice = choice;
        s.blightRadius = radius;
        World pw = p.getWorld();
        pw.playSound(p.getLocation(), Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 1.2f, 0.5f);
        pw.playSound(p.getLocation(), Sound.ENTITY_WITCH_AMBIENT, 1f, 0.6f);
        plugin.skills().grantFullCharge(p);
        // effects.enhanced: spores circle the caster for the whole cloud
        orbits.put(p.getUniqueId(), plugin.fx().orbit(tier, p, 6, radius * 0.6, 1.0, 0.07, Material.MOSS_BLOCK, 0.22f, VENOM));

        BukkitTask task = new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                long now = System.currentTimeMillis();
                Session cur = plugin.forms().peek(p);
                if (!p.isOnline() || p.isDead() || cur == null || !cur.effectsApplied || cur.blightUntil != end || now >= end) {
                    stop(p, end);
                    return;
                }
                ticks += 5;
                Location c = p.getLocation(); // follows the caster
                World w = c.getWorld();
                cur.blightRadius = radius;
                // the cloud: spores drifting down, a ring marking the edge
                w.spawnParticle(Particle.DUST, c.clone().add(0, 2.5, 0), 20, radius * 0.5, 0.8, radius * 0.5, 0, VenomManager.VENOM_DUST);
                w.spawnParticle(Particle.DUST, c.clone().add(0, 0.3, 0), 10, radius * 0.5, 0.2, radius * 0.5, 0, VenomManager.ROT_DUST);
                int n = Math.max(24, (int) (radius * 5));
                for (int i = 0; i < n; i++) {
                    double a = Math.PI * 2 * i / n + ticks * 0.02;
                    w.spawnParticle(Particle.DUST, c.clone().add(Math.cos(a) * radius, 0.2, Math.sin(a) * radius), 1, 0, 0, 0, 0,
                            VenomManager.VENOM_DUST);
                }

                plugin.fx().sigil(tier, c, radius, ticks, VENOM, ROT, Particle.HAPPY_VILLAGER); // effects.enhanced
                boolean stack = ticks % 10 == 0; // one stack per half second
                double r2 = radius * radius;
                for (LivingEntity e : w.getNearbyLivingEntities(c, radius)) {
                    if (e.getLocation().distanceSquared(c) > r2) continue;
                    if (!plugin.targeting().isTarget(p, e)) continue;
                    venom.blightTouch(p, e, stack, 8);
                    if (miasma) VenomManager.slow(e, 30, slowAmp);
                }
            }
        }.runTaskTimer(plugin, 0L, 5L);
        running.put(p.getUniqueId(), task);
    }

    private void stopOrbit(Player p) {
        Fx.Orbit o = orbits.remove(p.getUniqueId());
        if (o != null) o.stop();
    }

    private void stop(Player p, long end) {
        BukkitTask task = running.remove(p.getUniqueId());
        if (task != null) task.cancel();
        stopOrbit(p);
        Session s = plugin.forms().peek(p);
        if (s != null && s.blightUntil == end) {
            s.blightUntil = 0;
            s.blightRadius = 0;
            if (p.isOnline()) p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 0.6f, 1.2f);
        }
    }

    /** Transformation ended or the player died. */
    public void abort(Player p) {
        BukkitTask task = running.remove(p.getUniqueId());
        if (task != null) task.cancel();
        Session s = plugin.forms().peek(p);
        if (s != null) {
            s.blightUntil = 0;
            s.blightRadius = 0;
        }
    }
}
