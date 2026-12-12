package koregous.fallen.form.frostling;

import org.bukkit.Material;
import org.bukkit.Color;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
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
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Skill 2, Cold Snap (the shatter): a short wind-up, then a pulse of frost around the caster. While you gather the cold
 * you are slowed (Slowness III: the FOV pinch is the "zoom in" feel), a ring closes in on you and enemies inside it
 * are slowed harder the closer the pulse gets. Too much damage taken fizzles it (half the cooldown back). In snow the
 * ring is bigger. The pulse itself: frozen enemies shatter for big burst damage; everything else is chilled and slowed.
 */
public final class ColdSnapSkill implements ActiveSkill {
    private static final Skill SK = Skill.COLD_SNAP;
    private static final Color ICE = Color.fromRGB(150, 220, 255);
    private static final Color SNOW = Color.WHITE;
    private final FallenPlugin plugin;
    private final FrostEffects frost;
    private final Map<UUID, Charge> charges = new HashMap<>();

    public ColdSnapSkill(FallenPlugin plugin, FrostEffects frost) {
        this.plugin = plugin;
        this.frost = frost;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();
        boolean snow = plugin.passives().snowProtected(p);
        double radius = t.val(SK, "radius", tier) * (snow ? t.flat(SK, "snow-radius-mult", 1.25) : 1.0);
        int bonusStacks = snow ? (int) t.flat(SK, "snow-bonus-stacks", 0) : 0;
        int chargeTicks = Math.max(1, (int) Math.round(t.val(SK, "charge-seconds", tier) * 20));

        Charge old = charges.remove(p.getUniqueId());
        if (old != null) old.discard();
        long until = System.currentTimeMillis() + chargeTicks * 50L;
        s.snapChargeUntil = until;
        s.snapChargeDamage = 0;
        s.rootUntil = until + 250; // Frostborn's cleanse leaves our own Slowness alone while this runs
        plugin.skills().holdCooldown(p, SK); // the cooldown starts at the pulse

        int amp = (int) t.flat(SK, "charge-slow-amplifier", 2);
        if (amp >= 0) {
            plugin.passives().bypassCleanse(() ->
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, chargeTicks + 10, amp, false, false, false)));
        }
        p.setVelocity(new Vector(0, Math.min(0, p.getVelocity().getY()), 0));
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_POWDER_SNOW_STEP, 1f, 0.5f);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_HURT_FREEZE, 0.6f, 0.6f);

        Charge c = new Charge(p, s, chargeTicks, tier, choice, ticket, radius, bonusStacks);
        charges.put(p.getUniqueId(), c);
        c.runTaskTimer(plugin, 1L, 1L);
    }

    // ------------------------------------------------------------------ the wind-up

    private final class Charge extends BukkitRunnable {
        private final Player p;
        private final Session s;
        private final int chargeTicks;
        private final int tier;
        private final int choice;
        private final FrenzyTicket ticket;
        private final double radius;
        private final int bonusStacks;
        private int ticks;

        Charge(Player p, Session s, int chargeTicks, int tier, int choice, FrenzyTicket ticket, double radius, int bonusStacks) {
            this.p = p;
            this.s = s;
            this.chargeTicks = chargeTicks;
            this.tier = tier;
            this.choice = choice;
            this.ticket = ticket;
            this.radius = radius;
            this.bonusStacks = bonusStacks;
        }

        @Override
        public void run() {
            ticks++;
            Session cur = plugin.forms().peek(p);
            if (cur != s || !p.isOnline() || p.isDead() || !cur.effectsApplied || cur.form != Form.FROSTLING) {
                stop(p, cur == s ? s : null);
                return;
            }
            if (cur.snapChargeUntil == 0) { // fizzled or cleared elsewhere
                stop(p, null);
                return;
            }

            double prog = Math.min(1.0, ticks / (double) chargeTicks);
            Location c = p.getLocation();
            World w = c.getWorld();

            // the ring closes in on you; a faint edge marks how far the pulse will reach
            if (ticks % 2 == 0) {
                double r = Math.max(1.0, radius * (1 - prog));
                FrostEffects.ring(c, r, (int) (14 + r * 5), 0.15);
            }
            if (ticks % 4 == 1) {
                for (int i = 0; i < (int) (10 + radius * 3); i++) {
                    double a = Math.PI * 2 * i / (10 + radius * 3);
                    w.spawnParticle(Particle.SNOWFLAKE, c.clone().add(Math.cos(a) * radius, 0.1, Math.sin(a) * radius), 1, 0, 0, 0, 0);
                }
            }

            // effects.enhanced: little ice spikes grow along the outline as the cold closes in
            if (ticks % 6 == 0) plugin.fx().spikes(tier, c, radius, 10, 0.4 + prog * 1.0, ICE, SNOW, false);
            // the cold closes in: enemies inside are slowed harder as the pulse gets closer
            if (ticks % 4 == 0) {
                int slowMax = (int) plugin.tuning().flat(SK, "charge-enemy-slow-max-amplifier", 2);
                int amp = Math.min(slowMax, (int) Math.floor(prog * (slowMax + 1)));
                for (LivingEntity e : w.getNearbyLivingEntities(c, radius)) {
                    if (!plugin.targeting().isTarget(p, e)) continue;
                    frost.slow(e, 14, amp);
                    if (ticks % 8 == 0) {
                        w.spawnParticle(Particle.SNOWFLAKE, e.getLocation().add(0, e.getHeight() * 0.6, 0), 3, 0.2, 0.3, 0.2, 0.01);
                    }
                }
            }
            if (ticks % 6 == 0) {
                w.playSound(c, Sound.BLOCK_POWDER_SNOW_STEP, 0.8f, (float) (0.5 + prog));
            }
            if (ticks >= chargeTicks) release();
        }

        private void release() {
            s.snapChargeUntil = 0;
            s.snapChargeDamage = 0;
            s.rootUntil = 0;
            unroot(p);
            charges.remove(p.getUniqueId());
            cancel();
            plugin.skills().releaseHold(p, s, SK); // the cooldown starts now
            pulse(p, tier, choice, ticket, radius, bonusStacks);
        }

        void discard() {
            try {
                cancel();
            } catch (IllegalStateException ignored) {
                // never scheduled
            }
        }
    }

    // ------------------------------------------------------------------ counterplay

    /** Called with the final damage the Frostling takes. Too much during the wind-up fizzles it. */
    public void onDamaged(Player p, double amount) {
        Session s = plugin.forms().peek(p);
        if (s == null || s.snapChargeUntil <= System.currentTimeMillis()) return;
        s.snapChargeDamage += amount;
        if (s.snapChargeDamage <= plugin.tuning().flat(SK, "fizzle-damage-threshold", 6)) return;

        PlayerData d = plugin.store().get(p);
        stop(p, s); // starts the cooldown
        double cd = plugin.tuning().val(SK, "cooldown", d.tier(SK));
        plugin.skills().reduceCooldown(p, SK, cd * plugin.tuning().flat(SK, "fizzle-refund", 0.5));
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 1f, 0.6f);
        w.spawnParticle(Particle.SNOWFLAKE, p.getLocation().add(0, 1, 0), 25, 0.5, 0.5, 0.5, 0.03);
        p.sendActionBar(plugin.msg().raw("cold-snap-fizzle"));
    }

    /** Stops a wind-up with no reward (death, quit, form change). A fizzle is handled by {@link #onDamaged}. */
    public void abort(Player p, Session s) { stop(p, s); }

    private void stop(Player p, Session s) {
        Charge c = charges.remove(p.getUniqueId());
        if (c != null) c.discard();
        if (s == null || s.snapChargeUntil == 0) return;
        s.snapChargeUntil = 0;
        s.snapChargeDamage = 0;
        s.rootUntil = 0;
        if (p.isOnline()) {
            unroot(p);
            plugin.skills().releaseHold(p, s, SK);
        } else {
            s.cd(SK).held = false;
        }
    }

    /** Removes the wind-up's Slowness, but only if it is ours (a mob's Slowness is left alone). */
    private void unroot(Player p) {
        int amp = (int) plugin.tuning().flat(SK, "charge-slow-amplifier", 2);
        if (amp < 0) return;
        PotionEffect pe = p.getPotionEffect(PotionEffectType.SLOWNESS);
        if (pe != null && pe.getAmplifier() == amp) p.removePotionEffect(PotionEffectType.SLOWNESS);
    }

    private void pulse(Player p, int tier, int choice, FrenzyTicket ticket, double radius, int bonusStacks) {
        var t = plugin.tuning();
        ChillManager chill = plugin.skills().chill();
        double shatter = t.val(SK, "damage", tier) + ticket.stacks() * t.flat(SK, "frenzy-damage", 1.5);
        if (tier >= 2 && choice == 1) shatter *= t.flat(SK, "burst-branch-a-mult", 1.5);
        double chilledDamage = t.flat(SK, "chilled-damage", 3);
        int stacks = (int) t.flat(SK, "chill-stacks", 1);
        boolean spread = tier >= 2 && choice == 2;
        int spreadStacks = (int) t.flat(SK, "spread-stacks", 2);
        double spreadRadius = t.flat(SK, "spread-radius", 4);
        int slowTicks = (int) (t.flat(SK, "slow-seconds", 3) * 20);
        int slowAmp = (int) t.flat(SK, "slow-amplifier", 0);
        double refundEach = t.val(SK, "refund-per-burst", tier);
        double refundMax = t.flat(SK, "refund-max-seconds", 9);

        Location c = p.getLocation();
        World w = c.getWorld();
        w.playSound(c, Sound.BLOCK_GLASS_BREAK, 1.2f, 0.8f);
        w.playSound(c, Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 0.9f);
        for (double r = 1; r <= radius; r += Math.max(1, radius / 4)) FrostEffects.ring(c, r, (int) (12 + r * 6), 0.3);
        w.spawnParticle(Particle.SNOWFLAKE, c.clone().add(0, 1, 0), 40, radius / 3, 0.5, radius / 3, 0.05);
        plugin.fx().spikes(tier, c, radius, Math.min(24, (int) (radius * 4) + 8), 2.6, ICE, SNOW, true); // effects.enhanced: spikes shoot up along the outline

        // who is frozen is decided before anything happens, so a Cold Snap cannot make a chain of shatters in one pulse
        List<LivingEntity> targets = new ArrayList<>();
        Set<UUID> frozenAtStart = new HashSet<>();
        for (LivingEntity e : w.getNearbyLivingEntities(c, radius)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            targets.add(e);
            if (chill.isFrozen(e)) frozenAtStart.add(e.getUniqueId());
        }

        int bursts = 0;
        List<Location> shattered = new ArrayList<>();
        for (LivingEntity e : targets) {
            e.setNoDamageTicks(0); // an instant hit must not be swallowed by a hit a moment ago
            if (frozenAtStart.contains(e.getUniqueId())) {
                Location at = e.getLocation().add(0, e.getHeight() / 2, 0);
                plugin.skills().deal(p, SK, e, shatter);
                chill.shatter(e);
                w.spawnParticle(Particle.SNOWFLAKE, at, 30, 0.3, 0.4, 0.3, 0.12);
                w.spawnParticle(Particle.ITEM_SNOWBALL, at, 16, 0.3, 0.4, 0.3, 0.06);
                w.playSound(at, Sound.BLOCK_GLASS_BREAK, 1f, 1.3f);
                shattered.add(at);
                bursts++;
            } else {
                plugin.skills().deal(p, SK, e, chilledDamage);
                chill.addStacks(p, e, stacks + bonusStacks);
                frost.slow(e, slowTicks, slowAmp);
            }
        }

        if (spread && !shattered.isEmpty()) {
            Set<UUID> seen = new HashSet<>(frozenAtStart);
            for (Location at : shattered) {
                for (LivingEntity e : w.getNearbyLivingEntities(at, spreadRadius)) {
                    if (!plugin.targeting().isTarget(p, e) || !seen.add(e.getUniqueId())) continue;
                    chill.addStacks(p, e, spreadStacks);
                }
            }
        }

        if (bursts > 0) {
            ticket.commit(); // Frenzy is spent on a shatter
            plugin.skills().grantFullCharge(p);
            plugin.skills().addFrenzy(p, plugin.getConfig().getInt("frenzy.frostling-sources.pulse-burst", 1));
            if (refundEach > 0) plugin.skills().reduceCooldown(p, SK, Math.min(refundMax, refundEach * bursts));
        }
    }
}
