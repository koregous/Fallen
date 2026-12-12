package koregous.fallen.form.fiend;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.skill.Telegraph;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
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
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Fiend ultimate. Needs full Frenzy and spends all of it. The Fiend stands rooted for a short channel while a
 * telegraph shrinks over the target area, then the area is hit hard. Marked enemies take extra damage and
 * detonate, hurting their neighbours: the payoff for the Hexfire mark. Taking too much damage during the channel
 * fizzles it.
 */
public final class CataclysmSkill implements ActiveSkill {
    private static final Skill SK = Skill.CATACLYSM;
    private static final Color RING_OUTER = Color.fromRGB(220, 30, 30);
    private static final Color RING_INNER = Color.fromRGB(255, 150, 0);
    private static final Color EMBER = Color.fromRGB(255, 90, 0);

    private final FallenPlugin plugin;
    private final Map<UUID, BukkitTask> channels = new HashMap<>();

    public CataclysmSkill(FallenPlugin plugin) { this.plugin = plugin; }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();
        ticket.commit(); // ultimates always spend on cast, even if the channel later fizzles
        plugin.skills().grantFullCharge(p);

        final boolean wide = tier >= 2 && choice == 1;
        final boolean heavy = tier >= 2 && choice == 2;
        final double radius = wide ? t.flat(SK, "radius-branch-a", 10) : t.flat(SK, "radius", 8);
        final double damage = t.flat(SK, "damage", 20) * (heavy ? t.flat(SK, "damage-branch-b-mult", 1.4) : 1.0);
        final double groundSeconds = heavy ? t.flat(SK, "burn-ground-branch-b-seconds", 10) : t.flat(SK, "burn-ground-seconds", 5);
        final int channelTicks = Math.max(1, (int) Math.round(t.val(SK, "channel-seconds", tier) * 20));
        final Location center = Telegraph.aimPoint(p, t.flat(SK, "cast-range", 24), t.flat(SK, "aim-fallback-distance", 12));
        center.add(0, 0.1, 0);
        final World w = center.getWorld();

        s.channelUntil = System.currentTimeMillis() + channelTicks * 50L;
        s.channelDamageTaken = 0;
        s.channelKilled = false;
        // rooted: heavy Slowness for the whole channel
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, channelTicks + 10,
                (int) t.flat(SK, "root-amplifier", 5), false, false, false));

        w.playSound(center, Sound.ENTITY_WARDEN_SONIC_CHARGE, 2.5f, 0.8f);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1.5f, 0.5f);
        p.showTitle(Title.title(Component.text("CATACLYSM", NamedTextColor.DARK_RED),
                Component.text("Hold still...", NamedTextColor.GRAY),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(700), Duration.ofMillis(300))));

        BukkitTask task = new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks++;
                Session cur = plugin.forms().peek(p);
                if (cur != s || !p.isOnline() || p.isDead() || !cur.effectsApplied || cur.form != Form.FIEND) {
                    abort(p, cur == s ? s : null);
                    cancel();
                    return;
                }
                if (cur.channelUntil == 0) { // fizzled elsewhere
                    channels.remove(p.getUniqueId());
                    cancel();
                    return;
                }
                double prog = Math.min(1.0, ticks / (double) channelTicks);

                // outer ring = the impact zone, inner ring = the countdown shrinking onto the center
                if (ticks % 2 == 0) Telegraph.ring(center, radius, RING_OUTER, 1.4f);
                Telegraph.ring(center, Math.max(0.5, radius * (1.0 - prog)), RING_INNER, 1.8f);
                plugin.fx().vortex(center, radius, prog, ticks, RING_OUTER, RING_INNER); // performative on/very

                // embers falling onto the zone, lower and denser as the channel completes
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                double height = 2 + 12 * (1.0 - prog);
                for (int i = 0; i < 6; i++) {
                    double a = rnd.nextDouble(Math.PI * 2);
                    double r = Math.sqrt(rnd.nextDouble()) * radius;
                    Location pt = center.clone().add(Math.cos(a) * r, height, Math.sin(a) * r);
                    w.spawnParticle(Particle.FLAME, pt, 1, 0.1, 0.1, 0.1, 0.01);
                    w.spawnParticle(Particle.SMOKE, pt, 1, 0.1, 0.1, 0.1, 0.01);
                }
                if (ticks % 10 == 0) w.playSound(center, Sound.BLOCK_FIRE_AMBIENT, 2f, (float) (0.5 + prog));

                if (ticks >= channelTicks) {
                    channels.remove(p.getUniqueId());
                    cancel();
                    boolean killedDuring = cur.channelKilled;
                    cur.channelUntil = 0;
                    cur.channelDamageTaken = 0;
                    cur.channelKilled = false;
                    p.removePotionEffect(PotionEffectType.SLOWNESS);
                    impact(p, center, radius, damage, tier, groundSeconds, killedDuring);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);

        BukkitTask old = channels.put(p.getUniqueId(), task);
        if (old != null) old.cancel();
    }

    // ------------------------------------------------------------------ counterplay

    /** Called with the final damage the Fiend takes. Too much during the channel breaks it. */
    public void onDamaged(Player p, double amount) {
        Session s = plugin.forms().peek(p);
        if (s == null || s.channelUntil <= System.currentTimeMillis()) return;
        s.channelDamageTaken += amount;
        if (s.channelDamageTaken <= plugin.tuning().flat(SK, "fizzle-damage-threshold", 6)) return;

        abort(p, s);
        PlayerData d = plugin.store().get(p);
        double cd = plugin.tuning().val(SK, "cooldown", d.tier(SK));
        double refund = plugin.tuning().flat(SK, "fizzle-refund", 0.5);
        plugin.skills().reduceCooldown(p, SK, cd * refund);
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 1.5f, 0.6f);
        w.spawnParticle(Particle.SMOKE, p.getLocation().add(0, 1, 0), 30, 0.5, 0.8, 0.5, 0.03);
        p.sendActionBar(plugin.msg().raw("cataclysm-fizzle"));
    }

    /** Stops the channel without any refund (death, quit, form change, dawn, or after a fizzle was handled). */
    public void abort(Player p, Session s) {
        BukkitTask task = channels.remove(p.getUniqueId());
        if (task != null) task.cancel();
        if (s != null && s.channelUntil != 0) {
            s.channelUntil = 0;
            s.channelDamageTaken = 0;
            s.channelKilled = false;
            if (p.isOnline()) p.removePotionEffect(PotionEffectType.SLOWNESS);
        }
    }

    // ------------------------------------------------------------------ impact

    private void impact(Player p, Location center, double radius, double damage, int tier,
                        double groundSeconds, boolean killedDuringChannel) {
        var t = plugin.tuning();
        final World w = center.getWorld();

        // the blast: big flash, expanding ring, explosion with a delayed rumble
        w.spawnParticle(Particle.EXPLOSION_EMITTER, center, 3, radius / 4, 0.5, radius / 4, 0);
        w.spawnParticle(Particle.FLAME, center, 120, radius / 2, 0.6, radius / 2, 0.12);
        w.spawnParticle(Particle.LAVA, center, 40, radius / 2, 0.3, radius / 2, 0);
        for (double r = 1; r <= radius; r += 2) Telegraph.ring(center, r, EMBER, 2f);
        // performative on: shockwaves and a fire pillar. very: also a temporary crater (see fx/Destruction)
        plugin.fx().shockwave(center, radius, Material.MAGMA_BLOCK, EMBER, 12);
        Bukkit.getScheduler().runTaskLater(plugin, () -> plugin.fx().shockwave(center, radius * 0.6, Material.SHROOMLIGHT, RING_INNER, 10), 4L);
        plugin.fx().pillar(center, Math.min(3.0, radius / 3), 18, 14, RING_INNER, RING_OUTER);
        plugin.fx().blast(p, center, radius);
        w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 3f, 0.6f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> w.playSound(center, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 2f, 0.6f), 8L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 2f, 0.4f), 14L);

        final double markedMult = t.flat(SK, "marked-damage-mult", 1.5);
        final double kbOut = t.flat(SK, "knockback-outward", 1.1);
        final double kbUp = t.flat(SK, "knockback-up", 0.7);

        List<LivingEntity> victims = new ArrayList<>();
        for (LivingEntity e : w.getNearbyLivingEntities(center, radius, 6.0, radius)) {
            if (!inside(e, center, radius) || !plugin.targeting().isTarget(p, e)) continue;
            victims.add(e);
        }

        // who is marked must be read before any damage can kill (and unmark) them
        List<LivingEntity> markedList = new ArrayList<>();
        List<Location> markedSpots = new ArrayList<>();
        Set<UUID> markedIds = new HashSet<>();
        for (LivingEntity m : plugin.marks().markedIn(w, center, radius)) {
            if (!victims.contains(m)) continue;
            markedList.add(m);
            markedSpots.add(m.getLocation().clone());
            markedIds.add(m.getUniqueId());
        }

        Set<UUID> killed = new HashSet<>();
        List<LivingEntity> survivors = new ArrayList<>();
        for (LivingEntity e : victims) {
            double dmg = damage * (markedIds.contains(e.getUniqueId()) ? markedMult : 1.0);
            Vector out = e.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (out.lengthSquared() < 1.0e-4) {
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                out = new Vector(rnd.nextDouble(-1, 1), 0, rnd.nextDouble(-1, 1));
                if (out.lengthSquared() < 1.0e-4) out = new Vector(0, 0, 1);
            }
            out.normalize();
            e.setNoDamageTicks(0); // recent hits must not swallow the blast
            plugin.skills().deal(p, SK, e, dmg);
            if (e.isDead() || e.getHealth() <= 0) {
                killed.add(e.getUniqueId());
            } else {
                e.setVelocity(out.multiply(kbOut).setY(kbUp));
                survivors.add(e);
            }
        }

        // marked enemies detonate: extra damage to everything near them (each victim only so many times)
        final double detDamage = t.flat(SK, "marked-detonation-damage", 6);
        final double detRadius = t.flat(SK, "marked-detonation-radius", 3);
        final int detCap = (int) t.flat(SK, "marked-detonation-max-per-target", 3);
        Map<UUID, Integer> detCount = new HashMap<>();
        for (int i = 0; i < markedList.size(); i++) {
            LivingEntity m = markedList.get(i);
            Location spot = markedSpots.get(i);
            Location mid = spot.clone().add(0, 1, 0);
            w.spawnParticle(Particle.EXPLOSION, mid, 1, 0, 0, 0, 0);
            w.spawnParticle(Particle.FLAME, mid, 25, detRadius / 3, 0.5, detRadius / 3, 0.08);
            w.playSound(spot, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.3f);
            for (LivingEntity e : w.getNearbyLivingEntities(spot, detRadius)) {
                if (e.equals(m) || e.isDead() || !plugin.targeting().isTarget(p, e)) continue;
                if (e.getLocation().distanceSquared(spot) > detRadius * detRadius) continue;
                if (detCount.merge(e.getUniqueId(), 1, Integer::sum) > detCap) continue;
                e.setNoDamageTicks(0);
                plugin.skills().deal(p, SK, e, detDamage);
                if (e.isDead() || e.getHealth() <= 0) killed.add(e.getUniqueId());
            }
        }

        // tier 3: survivors are marked, and a kill (during the channel or by the blast) refunds cooldown
        if (tier >= 3) {
            long ms = (long) (t.flat(SK, "survivor-mark-seconds", 8) * 1000);
            double bonus = t.flat(SK, "survivor-mark-bonus", 0.25);
            for (LivingEntity e : survivors) {
                if (e.isValid() && !e.isDead()) plugin.marks().mark(e, ms, bonus, false);
            }
            if (!killed.isEmpty() || killedDuringChannel) {
                double cd = t.val(SK, "cooldown", tier);
                plugin.skills().reduceCooldown(p, SK, cd * t.flat(SK, "kill-refund", 0.25));
                p.sendActionBar(plugin.msg().raw("cataclysm-refund"));
            }
        }

        startBurningGround(p, center, radius, groundSeconds);
    }

    private void startBurningGround(Player p, Location center, double radius, double seconds) {
        if (seconds <= 0) return;
        final World w = center.getWorld();
        final int totalTicks = (int) (seconds * 20);
        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 10;
                if (ticks > totalTicks || !p.isOnline()) { cancel(); return; }
                w.spawnParticle(Particle.FLAME, center, 30, radius / 2, 0.1, radius / 2, 0.02);
                w.spawnParticle(Particle.LAVA, center, 4, radius / 2, 0.1, radius / 2, 0);
                if (ticks % 20 == 0) Telegraph.ring(center, radius, EMBER, 1.2f);
                for (LivingEntity e : w.getNearbyLivingEntities(center, radius, 3.0, radius)) {
                    if (!inside(e, center, radius) || !plugin.targeting().isTarget(p, e)) continue;
                    e.setFireTicks(Math.max(e.getFireTicks(), 40));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 1, false, true, false));
                }
            }
        }.runTaskTimer(plugin, 10L, 10L);
    }

    private static boolean inside(LivingEntity e, Location c, double radius) {
        double dx = e.getLocation().getX() - c.getX();
        double dz = e.getLocation().getZ() - c.getZ();
        return dx * dx + dz * dz <= radius * radius;
    }
}
