package dev.fallen.form.lycan;

import dev.fallen.skill.ActiveSkill;
import dev.fallen.skill.FrenzyTicket;
import dev.fallen.FallenPlugin;
import dev.fallen.model.PlayerData;
import dev.fallen.model.Skill;
import org.bukkit.Color;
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
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class PounceSkill implements ActiveSkill {
    private final FallenPlugin plugin;

    public PounceSkill(FallenPlugin plugin) { this.plugin = plugin; }

    /** Everything a leap needs to know about the cast it belongs to. */
    private record Ctx(int tier, boolean bleed, boolean shock, FrenzyTicket ticket) { }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Ctx ctx = new Ctx(tier, tier >= 2 && choice == 1, tier >= 2 && choice == 2, ticket);
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1.0e-4) dir = new Vector(0, 0, 1);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WOLF_GROWL, 1f, 1.2f);
        leap(p, dir.normalize(), 1.0, 30, 0, new HashSet<>(), ctx);
    }

    /**
     * One leap: launch, then watch for the first valid target. hop 0 is the Pounce itself; hops 1.. are the Hunt
     * chain (Pounce tier 3). A whiff on the first leap keeps the Frenzy (the ticket is only committed on a hit).
     */
    private void leap(Player p, Vector dir, double powerScale, int maxTicks, int hop, Set<UUID> hitSet, Ctx ctx) {
        var t = plugin.tuning();
        Vector v = dir.clone().multiply(t.flat(Skill.POUNCE, "power", 1.2) * powerScale)
                .setY(t.flat(Skill.POUNCE, "lift", 0.38));
        p.setVelocity(v);

        new BukkitRunnable() {
            int ticks = 0;
            boolean hit = false;

            @Override
            public void run() {
                ticks++;
                if (!p.isOnline() || p.isDead() || ticks > maxTicks) { cancel(); return; }
                World w = p.getWorld();
                w.spawnParticle(Particle.CLOUD, p.getLocation(), 2, 0.2, 0.1, 0.2, 0.01);

                if (!hit) {
                    Location c = p.getLocation().add(0, 1, 0);
                    for (LivingEntity e : w.getNearbyLivingEntities(c, 1.4)) {
                        if (hitSet.contains(e.getUniqueId()) || !plugin.targeting().isTarget(p, e)) continue;
                        hit = true;
                        hitSet.add(e.getUniqueId());
                        if (hop == 0) firstHit(p, e, ctx);
                        else hopHit(p, e, ctx, hop);

                        // Hunt (tier 3): chain straight into the next nearest enemy
                        LivingEntity next = ctx.tier() >= 3 && hop < (int) t.flat(Skill.POUNCE, "hunt-hops", 2)
                                ? nextTarget(p, hitSet) : null;
                        if (next != null) {
                            cancel();
                            chainTo(p, next, hop + 1, hitSet, ctx);
                            return;
                        }
                        p.setVelocity(p.getVelocity().multiply(0.35));
                        break;
                    }
                }
                if (ticks >= 4 && p.isOnGround()) {
                    if (ctx.shock()) shockwave(p);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Nearest valid target within hunt range of the player that has not been hit by this chain yet. */
    private LivingEntity nextTarget(Player p, Set<UUID> hitSet) {
        double range = plugin.tuning().flat(Skill.POUNCE, "hunt-range", 8);
        Location from = p.getLocation();
        List<LivingEntity> near = new ArrayList<>();
        for (LivingEntity e : p.getWorld().getNearbyLivingEntities(from, range)) {
            if (hitSet.contains(e.getUniqueId()) || !plugin.targeting().isTarget(p, e)) continue;
            if (e.getLocation().distanceSquared(from) > range * range) continue;
            near.add(e);
        }
        near.sort(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(from)));
        return near.isEmpty() ? null : near.get(0);
    }

    private void chainTo(Player p, LivingEntity target, int hop, Set<UUID> hitSet, Ctx ctx) {
        double range = Math.max(1, plugin.tuning().flat(Skill.POUNCE, "hunt-range", 8));
        Vector to = target.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
        double dist = to.length();
        Vector dir = dist < 1.0e-4 ? p.getLocation().getDirection().setY(0) : to.normalize();
        if (dir.lengthSquared() < 1.0e-4) dir = new Vector(0, 0, 1);
        // shorter hops for close targets so the wolf does not fly past them
        double scale = Math.max(0.45, Math.min(1.0, dist / (range * 0.75)));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WOLF_GROWL, 1f, 1.2f + 0.2f * hop);
        leap(p, dir.normalize(), scale, 20, hop, hitSet, ctx);
    }

    private void firstHit(Player p, LivingEntity target, Ctx ctx) {
        var t = plugin.tuning();
        double dmg = t.flat(Skill.POUNCE, "damage", 6) + ctx.ticket().stacks() * t.flat(Skill.POUNCE, "frenzy-damage", 1.5);
        ctx.ticket().commit(); // the Pounce landed: now the Frenzy is spent
        plugin.skills().grantFullCharge(p);
        strike(p, target, dmg, ctx);
        // tier 1+: landing the leap feeds the next hit-hit-skill round
        int gain = (int) t.val(Skill.POUNCE, "frenzy-on-hit", ctx.tier());
        if (gain > 0) plugin.skills().addFrenzy(p, gain);
        double haste = t.val(Skill.POUNCE, "speed-seconds", ctx.tier());
        if (haste > 0) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, (int) (haste * 20), 1, false, false, true));
    }

    /** A Hunt hop: reduced damage, +1 Frenzy. */
    private void hopHit(Player p, LivingEntity target, Ctx ctx, int hop) {
        var t = plugin.tuning();
        double dmg = t.flat(Skill.POUNCE, "damage", 6) * t.flat(Skill.POUNCE, "hunt-damage-mult", 0.6);
        plugin.skills().grantFullCharge(p);
        strike(p, target, dmg, ctx);
        int gain = (int) t.flat(Skill.POUNCE, "hunt-frenzy-per-hop", 1);
        if (gain > 0) plugin.skills().addFrenzy(p, gain);
        p.getWorld().playSound(target.getLocation(), Sound.ENTITY_WOLF_GROWL, 0.8f, 1.0f + 0.15f * hop);
    }

    private void strike(Player p, LivingEntity target, double dmg, Ctx ctx) {
        var t = plugin.tuning();
        plugin.skills().deal(p, Skill.POUNCE, target, dmg);
        int ticks = (int) (t.flat(Skill.POUNCE, "knockdown-seconds", 1.5) * 20);
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 5, false, true, false));
        target.setVelocity(new Vector(0, -0.3, 0));
        target.getWorld().spawnParticle(Particle.SWEEP_ATTACK, target.getLocation().add(0, 1, 0), 3, 0.3, 0.3, 0.3, 0);
        target.getWorld().playSound(target.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 1f, 0.8f);
        if (ctx.bleed()) startBleed(p, target);
    }

    private void startBleed(Player p, LivingEntity target) {
        var t = plugin.tuning();
        double dmg = t.flat(Skill.POUNCE, "bleed-damage", 1.0);
        int pulses = (int) t.flat(Skill.POUNCE, "bleed-pulses", 4);
        new BukkitRunnable() {
            int n = 0;

            @Override
            public void run() {
                if (!target.isValid() || target.isDead() || !p.isOnline() || n >= pulses) { cancel(); return; }
                n++;
                plugin.skills().deal(p, Skill.POUNCE, target, dmg);
                target.getWorld().spawnParticle(Particle.DUST, target.getLocation().add(0, 1, 0), 8, 0.2, 0.4, 0.2, 0,
                        new Particle.DustOptions(Color.fromRGB(150, 0, 0), 1.2f));
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void shockwave(Player p) {
        var t = plugin.tuning();
        double r = t.flat(Skill.POUNCE, "shock-radius", 3.5);
        double dmg = t.flat(Skill.POUNCE, "shock-damage", 3);
        Location c = p.getLocation();
        World w = p.getWorld();
        w.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.4f);
        w.spawnParticle(Particle.CLOUD, c, 40, r / 2, 0.2, r / 2, 0.05);
        w.spawnParticle(Particle.CRIT, c.clone().add(0, 0.5, 0), 25, r / 2, 0.3, r / 2, 0.2);
        for (LivingEntity e : w.getNearbyLivingEntities(c, r)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            plugin.skills().deal(p, Skill.POUNCE, e, dmg);
            Vector push = e.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (push.lengthSquared() < 1.0e-4) push = new Vector(0, 0, 0.1);
            e.setVelocity(push.normalize().multiply(0.7).setY(0.35));
        }
    }
}
