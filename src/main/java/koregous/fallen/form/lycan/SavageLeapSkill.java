package koregous.fallen.form.lycan;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Material;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.UUID;

/**
 * Crouch (slowed, a crack spreads on the ground), then leap at the first enemy in the way. Only a landed leap counts:
 * it slams the main target and knocks down everyone close to it. A leap that hits nothing costs the cooldown but
 * keeps the Frenzy. Tier 3 (Hunt) chains straight into up to two more enemies with no crouch.
 */
public final class SavageLeapSkill implements ActiveSkill {
    private static final Skill SK = Skill.SAVAGE_LEAP;

    private final FallenPlugin plugin;
    /** Wolves that are crouching right now, so a recast cannot stack a second leap on top. */
    private final Set<UUID> crouching = new HashSet<>();
    /** Active charge tasks, one per player. */
    private final Map<UUID, BukkitTask> chargeTasks = new HashMap<>();

    public SavageLeapSkill(FallenPlugin plugin) { this.plugin = plugin; }

    /** Everything a leap needs to know about the cast it belongs to. */
    private record Ctx(int tier, boolean bleed, boolean quake, FrenzyTicket ticket) { }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        
        UUID id = p.getUniqueId();
        
        // If already charging, this shouldn't be reached (preCast intercepts)
        // But if it does, don't start a new charge on top of an existing one
        if (crouching.contains(id)) return;
        
        var t = plugin.tuning();
        Ctx ctx = new Ctx(tier, tier >= 2 && choice == 1, tier >= 2 && choice == 2, ticket);
        double crouch = plugin.skills().huntingGround().leapCrouchSeconds(s, t.val(SK, "crouch-seconds", tier));
        int crouchTicks = Math.max(1, (int) Math.round(crouch * 20));
        
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WOLF_GROWL, 1f, 1.2f);
        double reach = slamRadius(ctx, 1.0) * plugin.skills().huntingGround().leapRadiusMultiplier(s);
        
        // Track charge stage in session (like Grave Slam) to suppress normal item display
        long now = System.currentTimeMillis();
        s.braceUntil = now + (long) (crouch * 1000) + 100L;
        s.braceStage = 0;
        
        crouching.add(id);
        plugin.skills().holdCooldown(p, SK); // cooldown starts when you leap, not when you start crouching

        BukkitTask task = new BukkitRunnable() {
            int ticks = 0;
            int lastStage = -1;

            @Override
            public void run() {
                ticks++;
                Session cur = plugin.forms().peek(p);
                boolean released = !crouching.contains(id); // early release check
                
                if (!p.isOnline() || p.isDead() || cur != s || cur == null || !cur.effectsApplied || cur.form != Form.LYCAN) {
                    crouching.remove(id);
                    chargeTasks.remove(id);
                    plugin.skills().releaseHold(p, cur, SK);
                    if (s != null) {
                        s.braceUntil = 0;
                        s.braceStage = 0;
                    }
                    p.removePotionEffect(PotionEffectType.SLOWNESS);
                    cancel();
                    return;
                }
                
                // Immobilize by zeroing velocity each tick
                if (p.isOnGround()) {
                    p.setVelocity(new Vector(0, p.getVelocity().getY(), 0));
                }
                
                double progress = Math.min(1.0, ticks / (double) crouchTicks);
                int currentStage = (int) (progress * 3);  // 0, 1, or 2
                
                // Update session stage for HUD
                s.braceStage = currentStage;
                
                // Show wave when entering a new stage
                if (currentStage != lastStage) {
                    crack(p, currentStage + 1, reach);
                    lastStage = currentStage;
                    
                    // Apply progressive Slowness for FOV zoom: stage 1 = Slowness III, stage 2 = VI, stage 3 = X
                    int slowLevel = currentStage == 0 ? 2 : (currentStage == 1 ? 5 : 9);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, crouchTicks - ticks + 10, slowLevel, false, false, false));
                }
                
                if (ticks >= crouchTicks || released) {
                    crouching.remove(id);
                    chargeTasks.remove(id);
                    plugin.skills().releaseHold(p, cur, SK);
                    s.braceUntil = 0;
                    s.braceStage = 0;
                    p.removePotionEffect(PotionEffectType.SLOWNESS);
                    cancel();
                    
                    // Power scales with charge time: early release = short hop, full charge = max leap
                    double chargeFraction = released ? (double) ticks / crouchTicks : 1.0;
                    double minPower = t.flat(SK, "power-min", 0.5);
                    double powerScale = minPower + (1.0 - minPower) * chargeFraction;
                    
                    Vector dir = p.getLocation().getDirection().setY(0);
                    if (dir.lengthSquared() < 1.0e-4) dir = new Vector(0, 0, 1);
                    float pitch = (float) (1.0f + 0.4f * chargeFraction);
                    p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WOLF_GROWL, 1f, pitch);
                    leap(p, dir.normalize(), powerScale, 30, 0, new HashSet<>(), ctx);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
        
        chargeTasks.put(id, task);
    }

    /** Pressing the skill again while crouching. Returns true if there was a crouch to release. */
    public boolean release(Player p) {
        UUID id = p.getUniqueId();
        // Only release if actively crouching (the task has started)
        if (!crouching.contains(id)) return false;
        crouching.remove(id);
        return true;
    }

    /** Clean up charge state when transformation ends or player dies. */
    public void abort(Player p, Session s) {
        UUID id = p.getUniqueId();
        BukkitTask task = chargeTasks.remove(id);
        if (task != null) {
            task.cancel();
        }
        crouching.remove(id);
        if (s != null) {
            s.braceUntil = 0;
            s.braceStage = 0;
        }
        p.removePotionEffect(PotionEffectType.SLOWNESS);
    }

    /** Three discrete shockwaves that pulse inward: stage 1 at 33%, stage 2 at 66%, stage 3 at 100%. */
    private void crack(Player p, int stage, double reach) {
        World w = p.getWorld();
        Location base = p.getLocation();
        BlockData ground = base.clone().subtract(0, 0.2, 0).getBlock().getBlockData();
        if (ground.getMaterial().isAir()) ground = Material.STONE.createBlockData();
        
        // Each stage shrinks significantly: Stage 1 = max, Stage 2 = 60%, Stage 3 = 20%
        double radiusScale;
        if (stage == 1) radiusScale = 1.0;      // Full reach (outer ring)
        else if (stage == 2) radiusScale = 0.6;  // 60% (middle ring)
        else radiusScale = 0.2;                   // 20% (inner ring, close to player)
        
        double radius = reach * radiusScale;
        
        int points = 32;
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2 * i / points;
            Location at = base.clone().add(Math.cos(angle) * radius, 0.1, Math.sin(angle) * radius);
            w.spawnParticle(Particle.BLOCK, at, 3, 0.05, 0.02, 0.05, 0, ground);
            w.spawnParticle(Particle.CRIT, at, 2, 0.05, 0.05, 0.05, 0);
            w.spawnParticle(Particle.SMOKE, at, 1, 0.05, 0.05, 0.05, 0.01);
        }
        
        // Sound cue for each stage
        float pitch = 0.5f + 0.25f * stage;
        w.playSound(base, Sound.BLOCK_STONE_BREAK, 1.0f, pitch);
        if (stage == 3) {
            w.playSound(base, Sound.ENTITY_WOLF_GROWL, 0.6f, 0.8f);
        }
    }

    /**
     * One leap: launch, then watch for the first valid target to collide with. hop 0 is the Savage Leap itself; hops 1.. are the Hunt
     * chain (tier 3). A whiff on the first leap keeps the Frenzy (the ticket is only committed on a hit).
     */
    private void leap(Player p, Vector dir, double powerScale, int maxTicks, int hop, Set<UUID> hitSet, Ctx ctx) {
        var t = plugin.tuning();
        Vector v = dir.clone().multiply(t.flat(SK, "power", 1.2) * powerScale)
                .setY(t.flat(SK, "lift", 0.38));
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
                    Location c = p.getLocation();
                    double hitRadius = t.flat(SK, "hit-radius", 2.0);
                    
                    // Find nearest valid target within radius
                    LivingEntity nearest = null;
                    double nearestDist = hitRadius * hitRadius;
                    
                    for (LivingEntity e : w.getNearbyLivingEntities(c, hitRadius)) {
                        if (hitSet.contains(e.getUniqueId()) || !plugin.targeting().isTarget(p, e)) continue;
                        double dist = e.getLocation().distanceSquared(c);
                        if (dist < nearestDist) {
                            nearest = e;
                            nearestDist = dist;
                        }
                    }
                    
                    if (nearest != null) {
                        hit = true;
                        hitSet.add(nearest.getUniqueId());
                        if (hop == 0) firstHit(p, nearest, ctx);
                        else hopHit(p, nearest, ctx, hop);

                        // Hunt (tier 3): chain straight into the next nearest enemy, no crouch
                        LivingEntity next = ctx.tier() >= 3 && hop < (int) t.flat(SK, "hunt-hops", 2)
                                ? nextTarget(p, hitSet) : null;
                        if (next != null) {
                            cancel();
                            chainTo(p, next, hop + 1, hitSet, ctx);
                            return;
                        }
                        // Stop the leap momentum when hitting
                        p.setVelocity(p.getVelocity().multiply(0.2).setY(Math.min(0, p.getVelocity().getY())));
                        cancel();
                        return;
                    }
                }
                if (ticks >= 4 && p.isOnGround()) {
                    // Tier 2B Quake: ground tremor even when missing (like old Pounce)
                    if (ctx.quake() && hop == 0 && !hit) groundTremor(p, ctx);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Nearest valid target within hunt range of the player that has not been hit by this chain yet. */
    private LivingEntity nextTarget(Player p, Set<UUID> hitSet) {
        double range = plugin.tuning().flat(SK, "hunt-range", 8);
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
        double range = Math.max(1, plugin.tuning().flat(SK, "hunt-range", 8));
        Vector to = target.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
        double dist = to.length();
        Vector dir = dist < 1.0e-4 ? p.getLocation().getDirection().setY(0) : to.normalize();
        if (dir.lengthSquared() < 1.0e-4) dir = new Vector(0, 0, 1);
        // shorter hops for close targets so the wolf does not fly past them
        double scale = Math.max(0.45, Math.min(1.0, dist / (range * 0.75)));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WOLF_GROWL, 1f, 1.2f + 0.2f * hop);
        leap(p, dir.normalize(), scale, 20, hop, hitSet, ctx);
    }

    // ------------------------------------------------------------------ damage

    /** Slam radius before Hunting Ground: 3.5 normally, 5 with Quake. */
    private double slamRadius(Ctx ctx, double mult) {
        var t = plugin.tuning();
        return (ctx.quake() ? t.flat(SK, "quake-radius", 5) : t.flat(SK, "slam-radius", 3.5)) * mult;
    }

    private double slamDamage(Ctx ctx) {
        var t = plugin.tuning();
        return ctx.quake() ? t.flat(SK, "quake-damage", 6) : t.flat(SK, "slam-damage", 4);
    }

    /** The landed leap: the main target takes the full hit, then the tremor knocks back everyone near it. */
    private void firstHit(Player p, LivingEntity target, Ctx ctx) {
        var t = plugin.tuning();
        Session s = plugin.forms().peek(p);
        var hg = plugin.skills().huntingGround();
        double dmg = (t.flat(SK, "damage", 8) + ctx.ticket().stacks() * t.flat(SK, "frenzy-damage", 1.5))
                * hg.leapDamageMultiplier(s);
        ctx.ticket().commit(); // the leap landed: now the Frenzy is spent
        plugin.skills().grantFullCharge(p);
        strike(p, target, dmg, ctx);
        tremor(p, target.getLocation(), slamRadius(ctx, hg.leapRadiusMultiplier(s)), slamDamage(ctx) * hg.leapDamageMultiplier(s));
        // tier 1+: landing the leap feeds the next hit-hit-skill round
        int gain = (int) t.val(SK, "frenzy-on-hit", ctx.tier());
        if (gain > 0) plugin.skills().addFrenzy(p, gain);
        double haste = t.val(SK, "speed-seconds", ctx.tier());
        if (haste > 0) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, (int) (haste * 20), 1, false, false, true));
    }

    /** A Hunt hop: reduced damage and a mini-tremor, +1 Frenzy. */
    private void hopHit(Player p, LivingEntity target, Ctx ctx, int hop) {
        var t = plugin.tuning();
        Session s = plugin.forms().peek(p);
        var hg = plugin.skills().huntingGround();
        double share = t.flat(SK, "hunt-damage-mult", 0.6);
        plugin.skills().grantFullCharge(p);
        strike(p, target, t.flat(SK, "damage", 8) * share * hg.leapDamageMultiplier(s), ctx);
        tremor(p, target.getLocation(), t.flat(SK, "hunt-slam-radius", 2.5) * hg.leapRadiusMultiplier(s),
                slamDamage(ctx) * share * hg.leapDamageMultiplier(s));
        int gain = (int) t.flat(SK, "hunt-frenzy-per-hop", 1);
        if (gain > 0) plugin.skills().addFrenzy(p, gain);
        p.getWorld().playSound(target.getLocation(), Sound.ENTITY_WOLF_GROWL, 0.8f, 1.0f + 0.15f * hop);
    }

    /** Damage and a knockdown on the main target; Rend (tier 2A) also makes it bleed. */
    private void strike(Player p, LivingEntity target, double dmg, Ctx ctx) {
        var t = plugin.tuning();
        plugin.skills().deal(p, SK, target, dmg);
        int ticks = (int) (t.flat(SK, "knockdown-seconds", 1.5) * 20);
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 5, false, true, false));
        target.setVelocity(new Vector(0, -0.3, 0));
        target.getWorld().spawnParticle(Particle.SWEEP_ATTACK, target.getLocation().add(0, 1, 0), 3, 0.3, 0.3, 0.3, 0);
        target.getWorld().playSound(target.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 1f, 0.8f);
        if (ctx.bleed()) startBleed(p, target);
    }

    /** Tier 2A (Rend): the struck enemy bleeds harder. Runs in the BleedManager so Ferocity and Rend can see it (it ignores armor like every bleed). */
    private void startBleed(Player p, LivingEntity target) {
        var t = plugin.tuning();
        double dmg = t.flat(SK, "bleed-damage", 1.5);
        int pulses = (int) t.flat(SK, "bleed-pulses", 4);
        plugin.skills().bleed().apply(p, target, pulses * 20, dmg, 20);
    }

    /** Tier 2B (Quake): when landing on the ground without hitting anything, tremor centered on player. */
    private void groundTremor(Player p, Ctx ctx) {
        Session s = plugin.forms().peek(p);
        var hg = plugin.skills().huntingGround();
        tremor(p, p.getLocation(), slamRadius(ctx, hg.leapRadiusMultiplier(s)), slamDamage(ctx) * hg.leapDamageMultiplier(s));
    }

    /** Ground-shaking tremor: enemies near the impact point take damage and are knocked back with earth effects. */
    private void tremor(Player p, Location center, double radius, double dmg) {
        var t = plugin.tuning();
        World w = center.getWorld();
        
        // Impact sound and explosion effect
        w.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.6f);
        w.playSound(center, Sound.BLOCK_STONE_BREAK, 1.0f, 0.5f);
        w.spawnParticle(Particle.EXPLOSION, center.clone().add(0, 0.1, 0), 1);
        
        // Ground debris bursting outward
        w.spawnParticle(Particle.BLOCK, center.clone().add(0, 0.1, 0), 60, radius / 2, 0.1, radius / 2, 0.5,
                org.bukkit.Material.DIRT.createBlockData());
        w.spawnParticle(Particle.BLOCK, center.clone().add(0, 0.1, 0), 40, radius / 2, 0.1, radius / 2, 0.4,
                org.bukkit.Material.STONE.createBlockData());
        
        // Dust cloud from impact
        w.spawnParticle(Particle.CLOUD, center, 40, radius / 2, 0.2, radius / 2, 0.05);
        
        // Expanding ring of cracks/dust
        for (int ring = 1; ring <= 3; ring++) {
            final double r = radius * ring / 3.0;
            final long delay = (ring - 1) * 1L;
            Runnable drawRing = () -> {
                for (double a = 0; a < Math.PI * 2; a += Math.PI / 12) {
                    Location point = center.clone().add(Math.cos(a) * r, 0.1, Math.sin(a) * r);
                    w.spawnParticle(Particle.CRIT, point, 2, 0.1, 0.05, 0.1, 0.05);
                }
            };
            if (delay == 0) drawRing.run();
            else org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, drawRing, delay);
        }
        
        // Damage and knockback
        for (LivingEntity e : w.getNearbyLivingEntities(center, radius)) {
            if (e.equals(p) || !plugin.targeting().isTarget(p, e)) continue;
            if (e.getLocation().distanceSquared(center) > radius * radius) continue;
            plugin.skills().deal(p, SK, e, dmg);
            
            // Knockback: push away from impact point
            Vector push = e.getLocation().toVector().subtract(center.toVector()).setY(0);
            if (push.lengthSquared() < 1.0e-4) push = new Vector(0, 0, 0.1);
            e.setVelocity(push.normalize().multiply(t.flat(SK, "tremor-knockback", 0.7)).setY(t.flat(SK, "tremor-lift", 0.35)));
        }
    }
}
