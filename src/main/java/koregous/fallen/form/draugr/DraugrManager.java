package koregous.fallen.form.draugr;

import koregous.fallen.fx.Fx;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Locale;

/**
 * Everything the Draugr shares between its passive, weapon and skills: the Grudge bank (damage taken, spent by the
 * Bone Maul, Grave Slam and Reckoning), the Bonewall ward and the Reckoning window.
 */
public final class DraugrManager {
    private final FallenPlugin plugin;

    public DraugrManager(FallenPlugin plugin) { this.plugin = plugin; }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tickGrudge, 10L, 10L);
    }

    private static boolean live(Session s) {
        return s != null && s.effectsApplied && s.form == Form.DRAUGR;
    }

    // ------------------------------------------------------------------ Grudge bank

    public double cap(Session s, long now) {
        double cap = plugin.tuning().flat(Skill.GRUDGE, "cap", 20);
        if (s.reckoningUntil > now) cap *= plugin.tuning().flat(Skill.RECKONING, "grudge-cap-multiplier", 2.0);
        return cap;
    }

    public void addGrudge(Session s, double amount) {
        if (amount <= 0) return;
        long now = System.currentTimeMillis();
        s.grudge = Math.min(cap(s, now), s.grudge + amount);
        s.grudgeAt = now;
    }

    /** Grudge fades after a quiet spell. Runs twice a second. */
    private void tickGrudge() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Session s = plugin.forms().peek(p);
            if (!live(s) || s.grudge <= 0) continue;
            PlayerData d = plugin.store().get(p);
            int tier = d.tier(Skill.GRUDGE);
            if (s.reckoningUntil > now || s.braceUntil > now) continue; // the bank holds while Reckoning or a brace runs
            double delay = plugin.tuning().val(Skill.GRUDGE, "decay-delay-seconds", tier) * 1000;
            if (now - s.grudgeAt < delay) continue;
            double decay = plugin.tuning().val(Skill.GRUDGE, "decay-per-second", tier) * 0.5;
            s.grudge = Math.max(0, s.grudge - decay);
        }
    }

    /** What spending this fraction of the bank would take. Nothing is removed. */
    public double peekSpend(Session s, double fraction) {
        return Math.max(0, s.grudge * Math.min(1.0, fraction));
    }

    public void spend(Session s, double amount) {
        s.grudge = Math.max(0, s.grudge - amount);
    }

    // ------------------------------------------------------------------ damage taken

    /**
     * HIGH priority: remember the hit before Bonewall and Reckoning soften it. {@code lastRawDamage} is the base damage
     * (before armor), {@code lastArmoredDamage} what is left after armor and resistance.
     */
    public void modifyIncoming(Player p, Session s, EntityDamageEvent e) {
        if (!live(s)) return;
        long now = System.currentTimeMillis();
        s.lastRawDamage = e.getDamage();
        s.lastArmoredDamage = e.getFinalDamage();
        s.wallAbsorbed = 0;
        if (s.wallUntil > now && s.wallCenter != null && covered(p, s, e)) {
            double red = plugin.tuning().flat(Skill.BONEWALL, "damage-reduction", 0.6);
            s.wallAbsorbed = e.getDamage() * red;
            e.setDamage(e.getDamage() * (1.0 - red));
        }
        if (s.reckoningUntil > now) {
            e.setDamage(e.getDamage() * (1.0 - plugin.tuning().flat(Skill.RECKONING, "damage-reduction", 0.7)));
        }
        if (s.braceUntil > now) { // Grave Slam brace: stand and soak it
            e.setDamage(e.getDamage() * (1.0 - plugin.tuning().flat(Skill.GRAVE_SLAM, "brace-damage-reduction", 0.3)));
        }
    }

    /** A hit from the front of the ward, while you stand behind it, is softened. */
    private boolean covered(Player p, Session s, EntityDamageEvent e) {
        if (!(e instanceof EntityDamageByEntityEvent be)) return false;
        Entity src = be.getDamager();
        Location c = s.wallCenter;
        Vector n = s.wallNormal;
        if (c == null || n == null || !src.getWorld().equals(c.getWorld())) return false;
        Vector toPlayer = p.getLocation().toVector().subtract(c.toVector()).setY(0);
        if (toPlayer.lengthSquared() > 36) return false; // wandered off from behind the wall
        if (toPlayer.dot(n) > 0) return false;            // standing in front of it
        Vector toSrc = src.getLocation().toVector().subtract(c.toVector()).setY(0);
        return toSrc.dot(n) > 0;
    }

    /** MONITOR priority: bank the damage and build Frenzy. */
    public void onHurt(Player p, Session s, EntityDamageEvent e) {
        if (!live(s)) return;
        switch (e.getCause()) {
            case ENTITY_ATTACK, ENTITY_SWEEP_ATTACK, PROJECTILE, ENTITY_EXPLOSION, BLOCK_EXPLOSION, MAGIC, SONIC_BOOM -> { }
            default -> { return; } // falls, fire and the like cannot be farmed
        }
        long now = System.currentTimeMillis();
        var t = plugin.tuning();
        boolean reckoning = s.reckoningUntil > now;
        double raw = s.lastRawDamage;        // before armor
        double armored = s.lastArmoredDamage; // after armor and resistance, before Bonewall / Reckoning
        // how much Bonewall / Reckoning took off this hit on top of armor (1.0 = nothing)
        double softened = armored > 1.0E-6 ? Math.min(1.0, e.getFinalDamage() / armored) : 1.0;
        // Armor still helps, but only by (1 - armor-grudge-share) of what it blocks: an armored Draugr banks a similar
        // amount of Grudge to a bare one instead of almost none.
        double share = Math.max(0, Math.min(1, t.flat(Skill.GRUDGE, "armor-grudge-share", 0.7)));
        double weighted = armored + Math.max(0, raw - armored) * share;
        double dmg = reckoning ? weighted * t.flat(Skill.RECKONING, "grudge-ratio", 1.0) : weighted * softened;
        double gain = dmg * t.flat(Skill.GRUDGE, "grudge-per-damage", 1.0);
        if (!reckoning) gain = Math.min(gain, t.flat(Skill.GRUDGE, "per-hit-cap", 6));
        double absorbedShare = s.wallAbsorbed * t.flat(Skill.BONEWALL, "absorb-grudge-share", 0.5);
        int tier = plugin.store().get(p).tier(Skill.BONEWALL);
        if (tier >= 3) absorbedShare *= t.flat(Skill.BONEWALL, "tier3-absorb-multiplier", 1.5);
        boolean blocked = s.wallAbsorbed > 0;
        s.wallAbsorbed = 0;
        addGrudge(s, gain + absorbedShare);
        if (s.braceUntil > now) { // hits taken while bracing feed the slam on top of the bank
            double cap = t.flat(Skill.GRAVE_SLAM, "brace-bonus-cap", 12);
            s.braceBonus = Math.min(cap, s.braceBonus + (gain + absorbedShare) * t.flat(Skill.GRAVE_SLAM, "brace-hit-multiplier", 1.5));
        }

        // Frenzy comes from the hit's base damage, with the remainder carried over so small hits still add up
        double frenzyDamage = reckoning ? raw * t.flat(Skill.RECKONING, "grudge-ratio", 1.0) : raw * softened;
        s.grudgeFrenzyFraction = Math.min(3.0, s.grudgeFrenzyFraction
                + frenzyDamage / Math.max(0.5, t.flat(Skill.GRUDGE, "damage-per-frenzy", 4)));
        long cd = (long) t.flat(Skill.GRUDGE, "frenzy-cooldown-ms", 1500);
        if (now - s.grudgeFrenzyAt >= cd) {
            int earned = (int) s.grudgeFrenzyFraction;
            int n = earned + (blocked ? (int) t.flat(Skill.BONEWALL, "block-frenzy", 1) : 0);
            if (n > 0) {
                s.grudgeFrenzyAt = now;
                int given = Math.min(n, 3);
                s.grudgeFrenzyFraction = Math.max(0, s.grudgeFrenzyFraction - Math.min(earned, given)); // keep the remainder
                plugin.skills().addFrenzy(p, given);
            }
        }
        p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 1, 0), 6, 0.3, 0.5, 0.3, 0,
                new Particle.DustOptions(Color.fromRGB(70, 130, 130), 1.1f));
    }

    // ------------------------------------------------------------------ Bone Maul

    /** A full-charge Maul hit: spends a share of the bank as bonus damage. */
    public void maulHit(Player p, Session s, LivingEntity victim, EntityDamageEvent e) {
        if (!live(s)) return;
        var t = plugin.tuning();
        PlayerData d = plugin.store().get(p);
        double bankBefore = s.grudge;
        double spent = peekSpend(s, t.flat(Skill.GRUDGE, "maul-spend-fraction", 0.25));
        if (spent >= 0.5) {
            e.setDamage(e.getDamage() + spent * t.flat(Skill.GRUDGE, "maul-damage-per-grudge", 1.0));
            spend(s, spent);
            double heal = spent * t.val(Skill.GRUDGE, "maul-heal-per-grudge", d.tier(Skill.GRUDGE));
            if (heal > 0) {
                AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
                if (max != null) p.setHealth(Math.min(max.getValue(), p.getHealth() + heal));
                p.getWorld().spawnParticle(Particle.HEART, p.getLocation().add(0, 1.8, 0), 1, 0.3, 0.1, 0.3, 0);
            }
            Location at = victim.getLocation().add(0, victim.getHeight() * 0.5, 0);
            p.getWorld().spawnParticle(Particle.BLOCK, at, 14, 0.3, 0.4, 0.3, 0.1, Material.BONE_BLOCK.createBlockData());
            p.getWorld().playSound(at, Sound.ENTITY_IRON_GOLEM_DAMAGE, 0.8f, 0.7f);
        }
        maulSlam(p, s, victim, e.getDamage(), bankBefore);
        double kb = t.flat(Skill.GRUDGE, "maul-knockback", 0.6);
        if (kb > 0) {
            Vector push = victim.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
            if (push.lengthSquared() > 1.0e-4) {
                push.normalize().multiply(kb).setY(0.2);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (victim.isValid()) victim.setVelocity(victim.getVelocity().add(push));
                });
            }
        }
    }

    /**
     * Bone Maul slam: a full-charge hit while the bank is high enough also slams the ground around the target.
     * Light from {@code slam-min-grudge}, heavy from {@code slam-heavy-min-grudge}. Spends a little extra Grudge.
     */
    private void maulSlam(Player p, Session s, LivingEntity victim, double hit, double bank) {
        var t = plugin.tuning();
        long now = System.currentTimeMillis();
        double lightMin = t.flat(Skill.GRUDGE, "slam-min-grudge", 8);
        if (lightMin <= 0 || bank < lightMin || now < s.maulSlamAt) return;
        boolean heavy = bank >= t.flat(Skill.GRUDGE, "slam-heavy-min-grudge", 16);
        String k = heavy ? "slam-heavy-" : "slam-light-";
        double cost = Math.min(s.grudge, t.flat(Skill.GRUDGE, k + "cost", heavy ? 6 : 3));
        double radius = t.flat(Skill.GRUDGE, k + "radius", heavy ? 4.0 : 3.0);
        double lift = t.flat(Skill.GRUDGE, k + "lift", heavy ? 0.7 : 0.45);
        int slow = (int) (t.flat(Skill.GRUDGE, k + "slow-seconds", heavy ? 1.5 : 0) * 20);
        double dmg = hit * t.flat(Skill.GRUDGE, "slam-damage-fraction", 0.5) + cost * t.flat(Skill.GRUDGE, "slam-damage-per-grudge", 0.5);
        spend(s, cost);
        s.maulSlamAt = now + (long) (t.flat(Skill.GRUDGE, "slam-cooldown-seconds", 1.0) * 1000);

        Location at = victim.getLocation();
        World w = at.getWorld();
        w.playSound(at, heavy ? Sound.ITEM_MACE_SMASH_GROUND_HEAVY : Sound.ITEM_MACE_SMASH_GROUND, heavy ? 1.3f : 1.0f, 1.0f);
        w.spawnParticle(Particle.EXPLOSION, at.clone().add(0, 0.2, 0), heavy ? 2 : 1, 0.2, 0, 0.2, 0);
        for (double a = 0; a < Math.PI * 2; a += Math.PI / 10) {
            for (double r = radius / 2; r <= radius; r += radius / 2) {
                w.spawnParticle(Particle.BLOCK, at.clone().add(Math.cos(a) * r, 0.2, Math.sin(a) * r), 1, 0.15, 0.05, 0.15, 0.04,
                        (heavy ? Material.SOUL_SOIL : Material.COARSE_DIRT).createBlockData());
            }
        }
        // the victim itself pops up a little (its damage already came from the hit)
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (victim.isValid()) victim.setVelocity(victim.getVelocity().add(new Vector(0, lift * 0.6, 0)));
        });
        for (LivingEntity o : w.getNearbyLivingEntities(at, radius, 2.5, radius)) {
            if (o.equals(victim) || !plugin.targeting().isTarget(p, o)) continue;
            double dx = o.getLocation().getX() - at.getX();
            double dz = o.getLocation().getZ() - at.getZ();
            if (dx * dx + dz * dz > radius * radius) continue;
            plugin.skills().dealQuiet(p, o, dmg);
            o.setVelocity(new Vector(o.getVelocity().getX(), lift, o.getVelocity().getZ()));
            if (slow > 0) o.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slow, 1, false, true));
        }
    }

    /** Kills heal you, and Reckoning's tier 3 stretches the window. */
    public void onKill(Player killer, Session s) {
        if (!live(s)) return;
        long now = System.currentTimeMillis();
        PlayerData d = plugin.store().get(killer);
        double heal = plugin.tuning().val(Skill.GRUDGE, "heal-on-kill", d.tier(Skill.GRUDGE));
        AttributeInstance max = killer.getAttribute(Attribute.MAX_HEALTH);
        if (heal > 0 && max != null) killer.setHealth(Math.min(max.getValue(), killer.getHealth() + heal));
        if (s.reckoningUntil > now && s.reckoningTier >= 3) {
            long add = (long) (plugin.tuning().flat(Skill.RECKONING, "kill-extend-seconds", 1.0) * 1000);
            s.reckoningUntil = Math.min(s.reckoningMaxUntil, s.reckoningUntil + add);
        }
    }

    // ------------------------------------------------------------------ Bonewall

    public void startWall(Player p, Session s, Location center, Vector normal, double halfWidth, int durationTicks,
                   boolean shards, double pushStrength) {
        long now = System.currentTimeMillis();
        s.wallCenter = center.clone();
        s.wallNormal = normal.clone();
        s.wallHalfWidth = halfWidth;
        s.wallUntil = now + durationTicks * 50L;
        final long until = s.wallUntil;
        final double height = plugin.tuning().flat(Skill.BONEWALL, "height", 3);
        final double grudgePerProjectile = plugin.tuning().flat(Skill.BONEWALL, "projectile-grudge", 2);
        World w = center.getWorld();
        Vector tangent = new Vector(-normal.getZ(), 0, normal.getX());
        w.playSound(center, Sound.BLOCK_BONE_BLOCK_PLACE, 1.2f, 0.6f);
        w.playSound(center, Sound.ENTITY_SKELETON_AMBIENT, 0.8f, 0.5f);

        new BukkitRunnable() {
            int age = 0;

            @Override
            public void run() {
                long nowMs = System.currentTimeMillis();
                if (!p.isOnline() || s.wallUntil != until || nowMs >= until) {
                    if (s.wallUntil == until) {
                        s.wallUntil = 0;
                        if (shards && p.isOnline() && !p.isDead()) burst(p, center);
                        else w.playSound(center, Sound.BLOCK_BONE_BLOCK_BREAK, 1f, 0.8f);
                    }
                    cancel();
                    return;
                }
                age += 2;
                // the wall: a row of bone every block, a few heights
                for (double x = -halfWidth; x <= halfWidth; x += 1.0) {
                    for (double y = 0; y <= height; y += 1.0) {
                        Location at = center.clone().add(tangent.clone().multiply(x)).add(0, y + 0.3, 0);
                        w.spawnParticle(Particle.BLOCK, at, 1, 0.1, 0.1, 0.1, 0, Material.BONE_BLOCK.createBlockData());
                    }
                }
                for (Entity ent : w.getNearbyEntities(center, halfWidth + 1.5, height + 1.5, halfWidth + 1.5)) {
                    Vector rel = ent.getLocation().toVector().subtract(center.toVector()).setY(0);
                    double side = rel.dot(normal);
                    double lat = rel.dot(tangent);
                    if (Math.abs(lat) > halfWidth || Math.abs(side) > 1.2) continue;
                    if (ent instanceof Projectile pr) {
                        if (pr.getShooter() instanceof Player) continue;
                        if (pr.getVelocity().dot(normal) >= 0) continue; // flying away from the front
                        pr.remove();
                        addGrudge(s, grudgePerProjectile);
                        w.spawnParticle(Particle.CRIT, pr.getLocation(), 6, 0.2, 0.2, 0.2, 0.2);
                        w.playSound(pr.getLocation(), Sound.ITEM_SHIELD_BLOCK, 0.8f, 0.7f);
                    } else if (ent instanceof LivingEntity le && plugin.targeting().isTarget(p, le)) {
                        Vector v = le.getVelocity();
                        double sign = side >= 0 ? 1 : -1;
                        v.setX(normal.getX() * sign * pushStrength);
                        v.setZ(normal.getZ() * sign * pushStrength);
                        le.setVelocity(v);
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    /** Bonewall tier 2B: the wall shatters, hurting and slowing what stands near it. */
    private void burst(Player p, Location center) {
        var t = plugin.tuning();
        double radius = t.flat(Skill.BONEWALL, "shard-radius", 4);
        double dmg = t.flat(Skill.BONEWALL, "shard-damage", 6);
        int slow = (int) (t.flat(Skill.BONEWALL, "shard-slow-seconds", 2) * 20);
        World w = center.getWorld();
        w.spawnParticle(Particle.BLOCK, center.clone().add(0, 1.2, 0), 80, radius / 2, 0.8, radius / 2, 0.2,
                Material.BONE_BLOCK.createBlockData());
        w.playSound(center, Sound.ENTITY_SKELETON_HURT, 1f, 0.6f);
        w.playSound(center, Sound.BLOCK_BONE_BLOCK_BREAK, 1.2f, 0.5f);
        for (LivingEntity e : w.getNearbyLivingEntities(center, radius)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            plugin.skills().deal(p, Skill.BONEWALL, e, dmg);
            e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slow, 1, false, true));
        }
    }

    // ------------------------------------------------------------------ Grave Slam patch

    /** Tier 2B: grave soil that slows enemies standing in it. */
    public void slowPatch(Player p, Location center, double radius, int ticks) {
        World w = center.getWorld();
        new BukkitRunnable() {
            int left = ticks;

            @Override
            public void run() {
                if (left <= 0 || !p.isOnline()) { cancel(); return; }
                left -= 10;
                w.spawnParticle(Particle.BLOCK, center.clone().add(0, 0.2, 0), 14, radius / 2, 0.05, radius / 2, 0,
                        Material.SOUL_SOIL.createBlockData());
                for (LivingEntity e : w.getNearbyLivingEntities(center, radius, 2, radius)) {
                    if (!plugin.targeting().isTarget(p, e)) continue;
                    e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 1, false, false));
                }
            }
        }.runTaskTimer(plugin, 0L, 10L);
    }

    // ------------------------------------------------------------------ Reckoning

    public void startReckoning(Player p, Session s, int durationTicks, int tier, int choice, int stacks) {
        long now = System.currentTimeMillis();
        s.reckoningUntil = now + durationTicks * 50L;
        s.reckoningMaxUntil = s.reckoningUntil + (long) (plugin.tuning().flat(Skill.RECKONING, "max-extend-seconds", 5) * 1000);
        s.reckoningStacks = stacks;
        s.reckoningTier = tier;
        s.reckoningChoice = choice;
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.ENTITY_WITHER_SKELETON_AMBIENT, 1.2f, 0.5f);
        w.playSound(p.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 1.5f, 0.8f);
        new BukkitRunnable() {
            Fx.Orbit orbit;
            int shown = -1;

            private void stopOrbit() {
                if (orbit != null) { orbit.stop(); orbit = null; }
            }

            @Override
            public void run() {
                long nowMs = System.currentTimeMillis();
                if (!p.isOnline() || p.isDead() || s.reckoningUntil == 0) { stopOrbit(); cancel(); return; }
                if (nowMs >= s.reckoningUntil) {
                    stopOrbit();
                    endReckoning(p, s, true);
                    cancel();
                    return;
                }
                // effects.enhanced: bone shards circle you, more of them as the Grudge bank fills
                int want = Math.min(10, 3 + (int) (s.grudge / 5.0));
                if (want != shown) {
                    stopOrbit();
                    orbit = plugin.fx().orbit(tier, p, want, 1.4, 1.2, 0.12, Material.BONE_BLOCK, 0.28f, Color.fromRGB(60, 150, 150));
                    shown = want;
                }
                Location chest = p.getLocation().add(0, 1, 0);
                p.getWorld().spawnParticle(Particle.DUST, chest, 10, 0.5, 0.8, 0.5, 0,
                        new Particle.DustOptions(Color.fromRGB(40, 110, 115), 1.4f));
                p.getWorld().spawnParticle(Particle.SOUL, chest, 2, 0.4, 0.6, 0.4, 0.02);
            }
        }.runTaskTimer(plugin, 0L, 4L);
    }

    /** Releases the bank in a shockwave (natural end) or just drops it (death, form change). */
    public void endReckoning(Player p, Session s, boolean shockwave) {
        if (s.reckoningUntil == 0) return;
        s.reckoningUntil = 0;
        double bank = s.grudge;
        s.grudge = 0;
        if (!shockwave) return;
        var t = plugin.tuning();
        int tier = s.reckoningTier;
        int choice = s.reckoningChoice;
        double radius = t.val(Skill.RECKONING, "radius", tier);
        if (tier >= 2 && choice == 2) radius += t.flat(Skill.RECKONING, "branch-b-radius-add", 3);
        double dmg = t.flat(Skill.RECKONING, "base-damage", 8)
                + bank * t.flat(Skill.RECKONING, "damage-per-grudge", 1.0)
                + s.reckoningStacks * t.flat(Skill.RECKONING, "frenzy-damage", 1.0);
        if (tier >= 2 && choice == 1) dmg *= t.flat(Skill.RECKONING, "branch-a-damage-mult", 1.5);
        int slow = (int) (t.flat(Skill.RECKONING, "branch-b-slow-seconds", 3) * 20);

        Location at = p.getLocation();
        World w = at.getWorld();
        w.playSound(at, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.4f, 0.7f);
        w.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.6f);
        w.spawnParticle(Particle.EXPLOSION, at.clone().add(0, 1, 0), 3, 0.5, 0.3, 0.5, 0);
        w.spawnParticle(Particle.SOUL_FIRE_FLAME, at.clone().add(0, 0.5, 0), 80, radius / 3, 0.4, radius / 3, 0.12);
        // effects.enhanced: the whole bank flies outwards as bone. effects.destructive: a crater
        plugin.fx().shards(tier, at.clone().add(0, 0.4, 0), Material.BONE_BLOCK, 12, 1.6);
        plugin.fx().pillar(tier, at, 2.0, 14, 10, Color.fromRGB(60, 150, 150), Color.fromRGB(230, 225, 200));
        plugin.fx().blast(tier, p, at, radius * 0.6);
        for (double a = 0; a < Math.PI * 2; a += Math.PI / 16) {
            w.spawnParticle(Particle.DUST, at.clone().add(Math.cos(a) * radius, 0.4, Math.sin(a) * radius), 2, 0.1, 0.1, 0.1, 0,
                    new Particle.DustOptions(Color.fromRGB(60, 150, 150), 1.6f));
        }
        for (LivingEntity e : w.getNearbyLivingEntities(at, radius)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            plugin.skills().deal(p, Skill.RECKONING, e, dmg);
            Vector push = e.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (push.lengthSquared() > 1.0e-4) e.setVelocity(push.normalize().multiply(1.1).setY(0.45));
            if (tier >= 2 && choice == 2) e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slow, 1, false, true));
        }
        plugin.skills().grantFullCharge(p);
    }

    // ------------------------------------------------------------------ state

    /** Transformation ends or the player dies: everything stops, with no shockwave. */
    public void abort(Player p, Session s) {
        if (s == null) return;
        s.wallUntil = 0;
        s.wallCenter = null;
        s.wallNormal = null;
        s.wallAbsorbed = 0;
        s.reckoningUntil = 0;
        s.braceUntil = 0;
        s.braceStage = 0;
        s.braceBonus = 0;
        s.maulSlamAt = 0;
        s.grudge = 0;
        s.grudgeFrenzyFraction = 0;
    }

    /** Action bar line while nothing else is being said: the Grudge bar, or the Reckoning timer. */
    public Component hudLine(Session s, long now) {
        if (!live(s)) return null;
        if (s.reckoningUntil > now) {
            double left = Math.max(0, (s.reckoningUntil - now) / 1000.0);
            return Component.text("RECKONING ", TextColor.color(0x4F8A8B))
                    .append(Component.text(String.format(Locale.ROOT, "%.1fs", left), NamedTextColor.WHITE))
                    .append(Component.text("  Grudge " + Math.round(s.grudge), NamedTextColor.GRAY));
        }
        if (s.braceUntil > now) {
            List<Double> stageList = plugin.getConfig().getDoubleList("skills.grave_slam.stage-seconds");
            int max = stageList.isEmpty() ? 3 : stageList.size();
            return Component.text("BRACE ", TextColor.color(0x4F8A8B))
                    .append(Component.text("\u25AE".repeat(Math.min(max, s.braceStage)), NamedTextColor.AQUA))
                    .append(Component.text("\u25AF".repeat(Math.max(0, max - s.braceStage)), NamedTextColor.DARK_GRAY))
                    .append(Component.text("  +" + Math.round(s.braceBonus) + " from hits", NamedTextColor.GRAY))
                    .append(Component.text("  press again to slam", NamedTextColor.GOLD));
        }
        double cap = cap(s, now);
        int cells = 10;
        int filled = (int) Math.round(Math.min(1.0, s.grudge / cap) * cells);
        return Component.text("Grudge ", TextColor.color(0x4F8A8B))
                .append(Component.text("\u2588".repeat(filled), NamedTextColor.AQUA))
                .append(Component.text("\u2588".repeat(cells - filled), NamedTextColor.DARK_GRAY))
                .append(Component.text(" " + Math.round(s.grudge) + "/" + Math.round(cap), NamedTextColor.GRAY))
                .append(maulSlamCue(s));
    }

    /** " HEAVY SLAM" / " SLAM" while the Maul's next full-charge hit will slam. */
    private Component maulSlamCue(Session s) {
        var t = plugin.tuning();
        double min = t.flat(Skill.GRUDGE, "slam-min-grudge", 8);
        if (min <= 0 || s.grudge < min) return Component.empty();
        boolean heavy = s.grudge >= t.flat(Skill.GRUDGE, "slam-heavy-min-grudge", 16);
        return Component.text(heavy ? "  HEAVY SLAM" : "  SLAM", heavy ? NamedTextColor.GOLD : NamedTextColor.YELLOW);
    }

    /** Players currently in range of a Grave Slam style effect, for helpers that need a list of targets. */
    public List<LivingEntity> targetsAround(Player p, Location at, double radius) {
        return at.getWorld().getNearbyLivingEntities(at, radius).stream()
                .filter(e -> plugin.targeting().isTarget(p, e)).toList();
    }
}
