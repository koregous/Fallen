package koregous.fallen.form.fiend;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Fiend skill 1. Casting starts a short, slowed charge: a Fire Charge forms and orbits the Fiend about every
 * quarter of the charge (three by default), spinning faster until it releases a volley in a tight fan. The cooldown
 * starts at the release, not the cast. Taking too much damage while charging fizzles it (part of the cooldown comes back).
 *
 * <p>Each Fire Charge is an ItemDisplay moved by this code, never a real Fireball: it can never burn or break a block.
 * The volley is one cast: the Frenzy is spent once (on the first bolt that lands), the Frenzy a Fiend builds off
 * burning/marked targets is paid once, and a chain fires once, so three bolts do not triple those.
 */
public final class HexboltSkill implements ActiveSkill {
    private static final Skill SK = Skill.HEXBOLT;

    private final FallenPlugin plugin;
    private final Map<UUID, Charge> charges = new HashMap<>();

    public HexboltSkill(FallenPlugin plugin) { this.plugin = plugin; }

    /** Numbers for one volley, read once at cast so a reload mid-charge cannot change it. */
    private record Params(double speed, double range, double damage, int igniteTicks, int slowTicks, long markMs,
                          double bonus, boolean chain, boolean spread, int pierceMax,
                          int bolts, int gapTicks, double fanDegrees) { }

    /** What one volley shares between its bolts. */
    private static final class Volley {
        final FrenzyTicket ticket;
        boolean landed;   // some bolt has hit: Frenzy is spent and the once-per-volley payoffs are used
        boolean chained;  // the chain (tier 2 B) has fired

        Volley(FrenzyTicket ticket) { this.ticket = ticket; }
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();

        Charge old = charges.remove(p.getUniqueId());
        if (old != null) old.discard(); // never two charges at once

        final int frenzy = ticket.stacks();
        // Frenzy threshold: spending enough stacks makes the marks last longer
        final boolean longMark = frenzy >= plugin.getConfig().getInt("frenzy.thresholds.fiend-mark-bonus.stacks", 3);
        final long markMs = (long) ((t.flat(SK, "mark-seconds", 8)
                + (longMark ? plugin.getConfig().getDouble("frenzy.thresholds.fiend-mark-bonus.seconds", 2) : 0)) * 1000);
        final boolean pierce = tier >= 2 && choice == 1;
        final Params q = new Params(
                t.val(SK, "speed", tier),
                t.flat(SK, "range", 32),
                t.flat(SK, "damage", 3.5) + frenzy * t.flat(SK, "frenzy-damage", 0.3), // per bolt
                (int) t.val(SK, "ignite-ticks", tier),
                (int) t.val(SK, "slow-ticks", tier),
                markMs,
                t.val(SK, "mark-bonus", tier),
                tier >= 2 && choice == 2,
                tier >= 3,
                pierce ? Math.max(1, (int) t.flat(SK, "pierce-max", 2)) : 1,
                Math.max(1, (int) t.flat(SK, "bolts", 3)),
                Math.max(0, (int) t.flat(SK, "bolt-gap-ticks", 2)),
                t.flat(SK, "fan-degrees", 3));
        final int chargeTicks = Math.max(1, (int) Math.round(t.val(SK, "charge-seconds", tier) * 20));

        s.hexChargeUntil = System.currentTimeMillis() + chargeTicks * 50L;
        s.hexChargeDamage = 0;
        plugin.skills().holdCooldown(p, SK); // the cooldown starts when the volley is released
        int slow = (int) t.flat(SK, "charge-slow-amplifier", 2);
        if (slow >= 0) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, chargeTicks + 10, slow, false, false, false));
        }
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BLAZE_AMBIENT, 1f, 0.7f);

        Charge c = new Charge(p, s, chargeTicks, q, new Volley(ticket));
        charges.put(p.getUniqueId(), c);
        c.runTaskTimer(plugin, 1L, 1L);
    }

    // ------------------------------------------------------------------ the charge

    private final class Charge extends BukkitRunnable {
        private final Player p;
        private final Session s;
        private final int chargeTicks;
        private final Params q;
        private final Volley volley;
        private final ItemDisplay[] orbs;
        private int formed;
        private int ticks;
        private double angle;
        private boolean done;

        Charge(Player p, Session s, int chargeTicks, Params q, Volley volley) {
            this.p = p;
            this.s = s;
            this.chargeTicks = chargeTicks;
            this.q = q;
            this.volley = volley;
            this.orbs = new ItemDisplay[q.bolts()];
        }

        @Override
        public void run() {
            ticks++;
            Session cur = plugin.forms().peek(p);
            if (cur != s || !p.isOnline() || p.isDead() || !cur.effectsApplied || cur.form != Form.FIEND) {
                stop(p, cur == s ? s : null);
                return;
            }
            if (cur.hexChargeUntil == 0) { // fizzled or cleared elsewhere
                stop(p, null);
                return;
            }

            // a charge forms at 1/(n+1), 2/(n+1) ... of the time, so the last one orbits briefly before the volley
            int ready = Math.min(q.bolts(), ticks * (q.bolts() + 1) / chargeTicks);
            while (formed < ready) {
                orbs[formed] = FireChargeVisual.spawn(orbPos(formed), 0.6f);
                Location at = orbPos(formed);
                p.getWorld().playSound(at, Sound.ITEM_FIRECHARGE_USE, 0.8f, 0.8f + 0.2f * formed);
                p.getWorld().spawnParticle(Particle.FLAME, at, 8, 0.15, 0.15, 0.15, 0.02);
                formed++;
            }

            double prog = Math.min(1.0, ticks / (double) chargeTicks);
            angle += 0.22 + 0.35 * prog; // spins faster as it nears the volley
            for (int i = 0; i < formed; i++) {
                Location at = orbPos(i);
                FireChargeVisual.move(orbs[i], at);
                p.getWorld().spawnParticle(Particle.FLAME, at, 1, 0.05, 0.05, 0.05, 0.005);
            }
            if (ticks % 8 == 0) {
                p.getWorld().playSound(p.getLocation(), Sound.BLOCK_FIRE_AMBIENT, 0.8f, (float) (0.6 + prog));
            }
            if (ticks >= chargeTicks) release();
        }

        private Location orbPos(int i) {
            double a = angle + i * (Math.PI * 2 / q.bolts());
            return p.getLocation().add(Math.cos(a) * 1.1, 1.3 + Math.sin(ticks * 0.25 + i) * 0.12, Math.sin(a) * 1.1);
        }

        private void release() {
            s.hexChargeUntil = 0;
            s.hexChargeDamage = 0;
            unroot(p);
            charges.remove(p.getUniqueId());
            done = true; // the orbs are the bolts' now
            cancel();
            plugin.skills().releaseHold(p, s, SK); // the cooldown starts now

            for (int i = 0; i < q.bolts(); i++) {
                final int idx = i;
                final ItemDisplay orb = orbs[i];
                final double offset = (i - (q.bolts() - 1) / 2.0) * q.fanDegrees();
                final long delay = (long) i * q.gapTicks();
                if (delay <= 0) {
                    launch(p, orb, volley, q, offset, idx);
                } else {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> launch(p, orb, volley, q, offset, idx), delay);
                }
            }
        }

        /** Stops the task and removes the orbs that were never launched. */
        void discard() {
            if (!done) {
                for (ItemDisplay o : orbs) FireChargeVisual.remove(o);
            }
            done = true;
            try {
                cancel();
            } catch (IllegalStateException ignored) {
                // never scheduled
            }
        }
    }

    // ------------------------------------------------------------------ counterplay

    /** Called with the final damage the Fiend takes. Too much during the charge fizzles it. */
    public void onDamaged(Player p, double amount) {
        Session s = plugin.forms().peek(p);
        if (s == null || s.hexChargeUntil <= System.currentTimeMillis()) return;
        s.hexChargeDamage += amount;
        if (s.hexChargeDamage <= plugin.tuning().flat(SK, "fizzle-damage-threshold", 6)) return;

        PlayerData d = plugin.store().get(p);
        stop(p, s); // starts the cooldown
        double cd = plugin.tuning().val(SK, "cooldown", d.tier(SK));
        plugin.skills().reduceCooldown(p, SK, cd * plugin.tuning().flat(SK, "fizzle-refund", 0.5));
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 1.2f, 0.7f);
        w.spawnParticle(Particle.SMOKE, p.getLocation().add(0, 1.3, 0), 25, 0.5, 0.5, 0.5, 0.03);
        p.sendActionBar(plugin.msg().raw("hexbolt-fizzle"));
    }

    /** Stops a charge with no reward (death, quit, form change, dawn). A fizzle is handled by {@link #onDamaged}. */
    public void abort(Player p, Session s) { stop(p, s); }

    private void stop(Player p, Session s) {
        Charge c = charges.remove(p.getUniqueId());
        if (c != null) c.discard();
        if (s == null || s.hexChargeUntil == 0) return;
        s.hexChargeUntil = 0;
        s.hexChargeDamage = 0;
        if (p.isOnline()) {
            unroot(p);
            plugin.skills().releaseHold(p, s, SK);
        } else {
            s.cd(SK).held = false;
        }
    }

    /** Removes the charge's Slowness, but only if it is ours (a mob's Slowness is left alone). */
    private void unroot(Player p) {
        int amp = (int) plugin.tuning().flat(SK, "charge-slow-amplifier", 2);
        if (amp < 0) return;
        PotionEffect pe = p.getPotionEffect(PotionEffectType.SLOWNESS);
        if (pe != null && pe.getAmplifier() == amp) p.removePotionEffect(PotionEffectType.SLOWNESS);
    }

    // ------------------------------------------------------------------ one bolt

    private void launch(Player p, ItemDisplay visual, Volley volley, Params q, double offsetDegrees, int index) {
        if (!p.isOnline() || p.isDead() || visual == null || !visual.isValid()) {
            FireChargeVisual.remove(visual);
            return;
        }
        final var t = plugin.tuning();
        final Vector dir = p.getEyeLocation().getDirection().normalize().rotateAroundY(Math.toRadians(offsetDegrees));
        final Location cur = p.getEyeLocation().add(dir.clone().multiply(0.8));
        FireChargeVisual.move(visual, cur);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1f, 0.8f + 0.1f * index);

        new BukkitRunnable() {
            double travelled = 0;
            int hits = 0;
            final Set<UUID> hitSet = new HashSet<>();

            @Override
            public void cancel() throws IllegalStateException {
                FireChargeVisual.remove(visual);
                super.cancel();
            }

            @Override
            public void run() {
                if (!p.isOnline() || !visual.isValid()) { cancel(); return; }
                World w = cur.getWorld();
                for (int sub = 0; sub < 2; sub++) {
                    double step = q.speed() / 2.0;
                    cur.add(dir.clone().multiply(step));
                    travelled += step;
                    w.spawnParticle(Particle.FLAME, cur, 3, 0.06, 0.06, 0.06, 0.005);
                    w.spawnParticle(Particle.SMOKE, cur, 1, 0.02, 0.02, 0.02, 0);

                    if (cur.getBlock().getType().isSolid()) {
                        impact(w);
                        cancel();
                        return;
                    }
                    for (LivingEntity e : w.getNearbyLivingEntities(cur, 0.9)) {
                        if (hitSet.contains(e.getUniqueId()) || !plugin.targeting().isTarget(p, e)) continue;
                        hitSet.add(e.getUniqueId());
                        hit(e);
                        hits++;
                        if (hits >= q.pierceMax()) {
                            impact(w);
                            cancel();
                            return;
                        }
                    }
                    if (travelled >= q.range()) { cancel(); return; }
                }
                FireChargeVisual.move(visual, cur);
            }

            private void impact(World w) {
                w.spawnParticle(Particle.FLAME, cur, 18, 0.3, 0.3, 0.3, 0.05);
                w.spawnParticle(Particle.LAVA, cur, 3, 0.2, 0.2, 0.2, 0);
                w.playSound(cur, Sound.ENTITY_GENERIC_BURN, 0.8f, 0.9f);
            }

            private void hit(LivingEntity e) {
                // the first bolt that lands spends the Frenzy and pays the once-per-volley Frenzy; read before the bolt
                // changes the target: a Fiend builds Frenzy from range off burning/marked targets
                final boolean first = !volley.landed;
                boolean wasMarked = false;
                boolean wasBurning = false;
                if (first) {
                    volley.landed = true;
                    wasMarked = plugin.marks().bonus(e) > 0;
                    wasBurning = e.getFireTicks() > 0;
                }
                volley.ticket.commit(); // a volley that hits only walls or air keeps the Frenzy
                e.setNoDamageTicks(0);  // the bolts of one volley land a few ticks apart: invulnerability frames must not eat them
                plugin.skills().deal(p, SK, e, q.damage());
                plugin.marks().mark(e, q.markMs(), q.bonus(), q.spread());
                plugin.skills().grantFullCharge(p);
                if (first) {
                    int gain = 0;
                    if (wasBurning) gain += plugin.getConfig().getInt("frenzy.fiend-sources.hexbolt-burning-target", 1);
                    if (wasMarked) gain += plugin.getConfig().getInt("frenzy.fiend-sources.hexbolt-marked-target", 1);
                    if (gain > 0) plugin.skills().addFrenzy(p, gain);
                }
                // tier 1+: the bolt sears and slows what it hits
                if (e.isValid() && !e.isDead()) {
                    if (q.igniteTicks() > 0) e.setFireTicks(Math.max(e.getFireTicks(), q.igniteTicks()));
                    if (q.slowTicks() > 0) {
                        e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, q.slowTicks(), 1, false, true, false));
                    }
                }
                if (q.chain() && !volley.chained) {
                    volley.chained = true;
                    chainFrom(e);
                }
            }

            private void chainFrom(LivingEntity origin) {
                int count = (int) t.flat(SK, "chain-count", 2);
                double radius = t.flat(SK, "chain-radius", 6);
                double chainDmg = t.flat(SK, "chain-damage", 3);
                List<LivingEntity> near = new ArrayList<>();
                for (LivingEntity e : origin.getWorld().getNearbyLivingEntities(origin.getLocation(), radius)) {
                    if (!e.equals(origin) && plugin.targeting().isTarget(p, e)) near.add(e);
                }
                near.sort(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(origin.getLocation())));
                for (int i = 0; i < Math.min(count, near.size()); i++) {
                    LivingEntity e = near.get(i);
                    line(origin.getEyeLocation(), e.getEyeLocation());
                    plugin.skills().deal(p, SK, e, chainDmg);
                    plugin.marks().mark(e, q.markMs(), q.bonus(), q.spread());
                }
            }

            private void line(Location a, Location b) {
                Vector v = b.toVector().subtract(a.toVector());
                double len = v.length();
                if (len < 0.1) return;
                v.normalize();
                for (double s = 0; s < len; s += 0.4) {
                    a.getWorld().spawnParticle(Particle.FLAME, a.clone().add(v.clone().multiply(s)), 1, 0, 0, 0, 0);
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }
}
