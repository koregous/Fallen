package koregous.fallen.form.draugr;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import org.bukkit.Bukkit;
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
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Skill 2: brace and slam. Casting starts a charge: you are slowed and take less damage, the slam gains a stage at
 * each of {@code stage-seconds}, and every hit you take while bracing feeds it extra Grudge. Press the skill again to
 * release early; at the last stage it releases by itself after {@code max-hold-seconds}. The cooldown starts at the
 * release. Hitting nothing keeps your Frenzy and Grudge (like every skill that commits on hit).
 *
 * <p>Unlike Hexfire, damage never fizzles the charge: a tank is supposed to stand there and soak it.
 */
public final class GraveSlamSkill implements ActiveSkill {
    private static final Skill SK = Skill.GRAVE_SLAM;
    private static final List<Double> DEFAULT_STAGE_SECONDS = List.of(0.6, 1.2, 2.0);

    private final FallenPlugin plugin;
    private final DraugrManager draugr;
    private final Map<UUID, Brace> braces = new HashMap<>();

    public GraveSlamSkill(FallenPlugin plugin, DraugrManager draugr) {
        this.plugin = plugin;
        this.draugr = draugr;
    }

    // ------------------------------------------------------------------ config helpers

    private List<Double> stageSeconds() {
        List<Double> l = plugin.getConfig().getDoubleList("skills.grave_slam.stage-seconds");
        return l.isEmpty() ? DEFAULT_STAGE_SECONDS : l;
    }

    /** Per-stage value from a list key (index 0 = released before the first stage). */
    private double stageVal(String key, int stage, double... defaults) {
        List<Double> l = plugin.getConfig().getDoubleList("skills.grave_slam." + key);
        if (l.isEmpty()) {
            return defaults[Math.min(stage, defaults.length - 1)];
        }
        return l.get(Math.min(stage, l.size() - 1));
    }

    // ------------------------------------------------------------------ cast

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();

        Brace old = braces.remove(p.getUniqueId());
        if (old != null) old.discard();

        double speed = Math.max(0.1, t.val(SK, "charge-speed", tier));
        List<Double> stages = stageSeconds();
        double maxSeconds = (stages.get(stages.size() - 1) + t.flat(SK, "max-hold-seconds", 0.5)) / speed;
        long now = System.currentTimeMillis();
        s.braceUntil = now + (long) (maxSeconds * 1000) + 250L;
        s.braceStage = 0;
        s.braceBonus = 0;
        plugin.skills().holdCooldown(p, SK); // the cooldown starts at the release

        int amp = (int) t.flat(SK, "brace-slow-amplifier", 1);
        if (amp >= 0) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, (int) (maxSeconds * 20) + 15, amp, false, false, false));
        }
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.BLOCK_ANVIL_PLACE, 0.8f, 0.5f);
        w.playSound(p.getLocation(), Sound.ENTITY_IRON_GOLEM_REPAIR, 0.8f, 0.6f);

        Brace b = new Brace(p, s, tier, choice, ticket, speed, stages);
        braces.put(p.getUniqueId(), b);
        b.runTaskTimer(plugin, 1L, 2L);
    }

    /** Pressing the skill again while bracing. Returns true if there was a brace to release. */
    public boolean release(Player p) {
        Brace b = braces.get(p.getUniqueId());
        if (b == null) return false;
        b.release();
        return true;
    }

    /** Transformation ends or the player dies: stop with no slam and no reward. */
    public void abort(Player p, Session s) { stop(p, s); }

    private void stop(Player p, Session s) {
        Brace b = braces.remove(p.getUniqueId());
        if (b != null) b.discard();
        if (s == null || s.braceUntil == 0) return;
        s.braceUntil = 0;
        s.braceStage = 0;
        s.braceBonus = 0;
        if (p.isOnline()) {
            unslow(p);
            plugin.skills().releaseHold(p, s, SK);
        } else {
            s.cd(SK).held = false;
        }
    }

    /** Removes the brace's Slowness, but only if it is ours (a mob's Slowness is left alone). */
    private void unslow(Player p) {
        int amp = (int) plugin.tuning().flat(SK, "brace-slow-amplifier", 1);
        if (amp < 0) return;
        PotionEffect pe = p.getPotionEffect(PotionEffectType.SLOWNESS);
        if (pe != null && pe.getAmplifier() == amp) p.removePotionEffect(PotionEffectType.SLOWNESS);
    }

    // ------------------------------------------------------------------ the charge

    private final class Brace extends BukkitRunnable {
        private final Player p;
        private final Session s;
        private final int tier;
        private final int choice;
        private final FrenzyTicket ticket;
        private final double speed;
        private final List<Double> stages;
        private final long start = System.currentTimeMillis();
        private int ticks;

        Brace(Player p, Session s, int tier, int choice, FrenzyTicket ticket, double speed, List<Double> stages) {
            this.p = p;
            this.s = s;
            this.tier = tier;
            this.choice = choice;
            this.ticket = ticket;
            this.speed = speed;
            this.stages = stages;
        }

        private double elapsed() { return (System.currentTimeMillis() - start) / 1000.0 * speed; }

        @Override
        public void run() {
            ticks++;
            Session cur = plugin.forms().peek(p);
            if (cur != s || !p.isOnline() || p.isDead() || !cur.effectsApplied || cur.form != Form.DRAUGR) {
                stop(p, s);
                return;
            }
            if (s.braceUntil == 0) { // cleared elsewhere
                stop(p, null);
                return;
            }
            double el = elapsed();
            int stage = 0;
            for (double sec : stages) if (el >= sec) stage++;
            if (stage > s.braceStage) {
                s.braceStage = stage;
                stageCue(stage);
            }
            visuals(stage, el);
            if (el >= stages.get(stages.size() - 1) + plugin.tuning().flat(SK, "max-hold-seconds", 0.5)) release();
        }

        private void stageCue(int stage) {
            World w = p.getWorld();
            Location at = p.getLocation();
            float pitch = 0.6f + 0.25f * stage;
            w.playSound(at, Sound.BLOCK_ANVIL_LAND, 0.7f, pitch);
            w.playSound(at, Sound.BLOCK_BONE_BLOCK_PLACE, 1.0f, pitch);
            w.spawnParticle(Particle.CRIT, at.clone().add(0, 1, 0), 10 + 6 * stage, 0.5, 0.6, 0.5, 0.2);
            plugin.fx().cracks(tier, at, 1.5 + 1.2 * stage, 4 + 2 * stage, // effects.enhanced: the ground splits as it charges
                    stage >= 3 ? Material.SOUL_SOIL : Material.COARSE_DIRT);
            p.sendActionBar(plugin.msg().raw("grave-slam-stage", koregous.fallen.core.Msg.t("stage", String.valueOf(stage)),
                    koregous.fallen.core.Msg.t("max", String.valueOf(stages.size()))));
        }

        private void visuals(int stage, double el) {
            World w = p.getWorld();
            Location at = p.getLocation();
            double r = 0.9 + 0.7 * stage + 0.4 * Math.min(1.0, el / stages.get(stages.size() - 1));
            int points = 10 + 4 * stage;
            double spin = ticks * 0.35;
            for (int i = 0; i < points; i++) {
                double a = spin + i * (Math.PI * 2 / points);
                w.spawnParticle(Particle.BLOCK, at.clone().add(Math.cos(a) * r, 0.15, Math.sin(a) * r), 1, 0.02, 0.02, 0.02, 0,
                        (stage >= 3 ? Material.SOUL_SOIL : Material.COARSE_DIRT).createBlockData());
            }
            if (stage >= 2 && ticks % 4 == 0) {
                w.spawnParticle(Particle.SOUL_FIRE_FLAME, at.clone().add(0, 0.2, 0), 3, 0.3, 0.1, 0.3, 0.01);
            }
        }

        void release() {
            double chargeSeconds = elapsed();
            int stage = s.braceStage;
            double bonus = s.braceBonus;
            stop(p, s); // clears the brace, removes the slow, starts the cooldown now
            fire(p, s, tier, choice, ticket, stage, chargeSeconds, bonus);
        }

        void discard() {
            try {
                cancel();
            } catch (IllegalStateException ignored) {
                // never scheduled
            }
        }
    }

    // ------------------------------------------------------------------ the slam

    private void fire(Player p, Session s, int tier, int choice, FrenzyTicket ticket, int stage, double chargeSeconds, double bonus) {
        var t = plugin.tuning();
        double radius = t.val(SK, "radius", tier) + stageVal("stage-radius-add", stage, 0, 0, 1, 2);
        if (tier >= 2 && choice == 1) radius += t.flat(SK, "branch-a-radius-add", 2);
        double base = t.val(SK, "damage", tier);

        // Grudge it may spend: up to a share of the bank, but only as much as the charge "drained" so far
        double bankShare = draugr.peekSpend(s, t.flat(SK, "grudge-spend-fraction", 0.5));
        double committed = Math.min(bankShare, t.flat(SK, "brace-grudge-per-second", 6) * chargeSeconds);
        double pool = committed + Math.min(bonus, t.flat(SK, "brace-bonus-cap", 12));
        double dmg = (base + pool * t.flat(SK, "damage-per-grudge", 0.6) + ticket.stacks() * t.flat(SK, "frenzy-damage", 1.0))
                * stageVal("stage-damage-mult", stage, 0.6, 1.0, 1.3, 1.7);
        double lift = stageVal("stage-lift", stage, 0.4, 0.6, 0.8, 1.0);
        int slowTicks = (int) (stageVal("stage-slow-seconds", stage, 0, 0, 0, 2) * 20);

        Location at = p.getLocation();
        int hits = slam(p, at, radius, dmg, lift, slowTicks, stage, tier);
        if (hits > 0) {
            ticket.commit();
            draugr.spend(s, committed);
            plugin.skills().grantFullCharge(p);
            if (hits >= 3) plugin.skills().addFrenzy(p, (int) t.flat(SK, "multi-hit-frenzy", 1));
        }
        if (tier >= 2 && choice == 2) {
            draugr.slowPatch(p, at, radius * 0.8, (int) (t.flat(SK, "patch-seconds", 4) * 20));
        }
        if (tier >= 3) {
            final double r2 = radius * t.flat(SK, "aftershock-radius-mult", 0.7);
            final double d2 = base * t.flat(SK, "aftershock-damage-mult", 0.6);
            final double lift2 = t.flat(SK, "aftershock-lift", lift);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && !p.isDead()) slam(p, p.getLocation(), r2, d2, lift2, 0, 1, tier);
            }, (long) t.flat(SK, "aftershock-delay-ticks", 16));
        }
    }

    /** One slam. Returns how many enemies it hit. */
    private int slam(Player p, Location at, double radius, double damage, double lift, int slowTicks, int stage, int tier) {
        World w = at.getWorld();
        boolean heavy = stage >= 2;
        w.playSound(at, heavy ? Sound.ITEM_MACE_SMASH_GROUND_HEAVY : Sound.ITEM_MACE_SMASH_GROUND, 1.4f, heavy ? 0.7f : 0.9f);
        w.playSound(at, Sound.ENTITY_IRON_GOLEM_ATTACK, 1.2f, 0.5f);
        w.playSound(at, Sound.BLOCK_ANVIL_LAND, 0.7f, 0.6f);
        w.spawnParticle(Particle.EXPLOSION, at.clone().add(0, 0.3, 0), 1 + stage, 0.2 * stage, 0, 0.2 * stage, 0);
        // effects.enhanced: chunks of the ground you stand on fly up and cracks run outwards. effects.destructive: a crater
        Material ground = at.clone().subtract(0, 0.5, 0).getBlock().getType();
        if (!ground.isSolid()) ground = Material.COARSE_DIRT;
        plugin.fx().shards(tier, at.clone().add(0, 0.3, 0), ground, 4 + 3 * stage, 0.8 + 0.2 * stage);
        plugin.fx().cracks(tier, at, radius, 8, ground);
        plugin.fx().blast(tier, p, at, radius);
        // expanding shock rings: the further out, the later it is drawn
        for (int ring = 1; ring <= 3; ring++) {
            final double rr = radius * ring / 3.0;
            final long delay = (ring - 1) * 2L;
            Runnable draw = () -> {
                for (double a = 0; a < Math.PI * 2; a += Math.PI / 14) {
                    w.spawnParticle(Particle.BLOCK, at.clone().add(Math.cos(a) * rr, 0.2, Math.sin(a) * rr), 2, 0.2, 0.1, 0.2, 0.05,
                            Material.COARSE_DIRT.createBlockData());
                }
            };
            if (delay == 0) draw.run();
            else Bukkit.getScheduler().runTaskLater(plugin, draw, delay);
        }
        int hits = 0;
        for (LivingEntity e : w.getNearbyLivingEntities(at, radius, 2.5, radius)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            double dx = e.getLocation().getX() - at.getX();
            double dz = e.getLocation().getZ() - at.getZ();
            if (dx * dx + dz * dz > radius * radius) continue;
            plugin.skills().deal(p, SK, e, damage);
            Vector v = e.getVelocity();
            e.setVelocity(new Vector(v.getX(), lift, v.getZ()));
            if (slowTicks > 0) e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slowTicks, 1, false, true));
            hits++;
        }
        return hits;
    }
}
