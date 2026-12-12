package koregous.fallen.form.fiend;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.skill.Telegraph;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vex;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class HellcircleSkill implements ActiveSkill {
    private static final Color SOUL = Color.fromRGB(60, 200, 255);
    private static final Color VIOLET = Color.fromRGB(150, 60, 255);
    private static final Color EMBER = Color.fromRGB(255, 90, 0);

    private final FallenPlugin plugin;
    private final Set<UUID> imps = new HashSet<>();
    private BukkitTask retarget;

    public HellcircleSkill(FallenPlugin plugin) { this.plugin = plugin; }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        final int frenzy = ticket.stacks();
        ticket.commit(); // the circle always resolves: spend on cast
        final double radius = t.val(Skill.HELLCIRCLE, "radius", tier);
        final double range = t.flat(Skill.HELLCIRCLE, "cast-range", 18);
        final double dmg = t.flat(Skill.HELLCIRCLE, "pulse-damage", 2) + frenzy * t.flat(Skill.HELLCIRCLE, "frenzy-damage", 0.5);
        final double eruptDmg = t.val(Skill.HELLCIRCLE, "eruption-damage", tier);
        final int slow = (int) t.flat(Skill.HELLCIRCLE, "slow-amplifier", 1);
        final double pull = t.flat(Skill.HELLCIRCLE, "pull-strength", 0.22);
        final boolean linger = tier >= 2 && choice == 1;
        final boolean imp = tier >= 2 && choice == 2;
        final boolean pulls = tier >= 3;
        final int totalTicks = (int) ((t.flat(Skill.HELLCIRCLE, "duration-seconds", 6)
                + (linger ? t.flat(Skill.HELLCIRCLE, "linger-bonus-seconds", 4) : 0)) * 20);

        World w = p.getWorld();
        final Location center = Telegraph.aimPoint(p, range, 7);
        center.add(0, 0.1, 0);

        // tier 3: the circle is also a door. Recasting inside the window teleports the Fiend to its center.
        if (tier >= 3) {
            Session sess = plugin.forms().peek(p);
            if (sess != null) {
                long window = (long) (t.flat(Skill.HELLCIRCLE, "ember-step-window-seconds", 4) * 1000);
                sess.emberStepUntil = System.currentTimeMillis() + Math.min(window, totalTicks * 50L);
                sess.emberStepCenter = center.clone();
            }
        }

        w.playSound(center, Sound.ITEM_FIRECHARGE_USE, 1.2f, 0.6f);
        if (imp) spawnImps(p, center);
        if (eruptDmg > 0) erupt(p, center, radius, eruptDmg, t.flat(Skill.HELLCIRCLE, "eruption-lift", 0.7));

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                ticks += 5;
                if (!p.isOnline() || ticks > totalTicks) { cancel(); return; }
                Telegraph.drawCircle(center, radius, ticks);
                plugin.fx().sigil(center, radius, ticks, SOUL, VIOLET); // performative on/very
                if (ticks % 15 == 0) {
                    pulse(p, center, radius, dmg, slow, pulls, pull);
                    plugin.fx().shockwave(center, radius, Material.SHROOMLIGHT, SOUL, 8);
                }
            }
        }.runTaskTimer(plugin, 0L, 5L);
    }

    /** Tier 1+: the circle detonates on cast, throwing everything inside it into the air. */
    private void erupt(Player p, Location c, double radius, double dmg, double lift) {
        World w = c.getWorld();
        w.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 0.7f);
        w.spawnParticle(Particle.LAVA, c, 25, radius / 2, 0.2, radius / 2, 0);
        w.spawnParticle(Particle.FLAME, c, 40, radius / 2, 0.3, radius / 2, 0.08);
        // performative on: a fire wall races across the circle and a pillar rises. very: also a temporary crater
        plugin.fx().shockwave(c, radius, Material.MAGMA_BLOCK, EMBER, 12);
        plugin.fx().pillar(c, Math.min(2.5, radius / 3), 12, 10, EMBER, VIOLET);
        plugin.fx().blast(p, c, radius);
        for (LivingEntity e : w.getNearbyLivingEntities(c, radius, 3.0, radius)) {
            double dx = e.getLocation().getX() - c.getX();
            double dz = e.getLocation().getZ() - c.getZ();
            if (dx * dx + dz * dz > radius * radius) continue;
            if (!plugin.targeting().isTarget(p, e)) continue;
            plugin.skills().deal(p, Skill.HELLCIRCLE, e, dmg);
            e.setFireTicks(40);
            if (e.isValid() && !e.isDead()) e.setVelocity(new Vector(0, lift, 0));
        }
    }

    private void pulse(Player p, Location c, double radius, double dmg, int slow, boolean pulls, double pull) {
        World w = c.getWorld();
        boolean hitMarked = false;
        for (LivingEntity e : w.getNearbyLivingEntities(c, radius, 3.0, radius)) {
            double dx = e.getLocation().getX() - c.getX();
            double dz = e.getLocation().getZ() - c.getZ();
            if (dx * dx + dz * dz > radius * radius) continue;
            if (!plugin.targeting().isTarget(p, e)) continue;
            if (plugin.marks().bonus(e) > 0) hitMarked = true; // read before the damage can kill and unmark it
            plugin.skills().deal(p, Skill.HELLCIRCLE, e, dmg);
            e.setFireTicks(30);
            e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, slow, false, true, false));
            if (pulls) {
                Vector v = c.toVector().subtract(e.getLocation().toVector()).setY(0);
                if (v.lengthSquared() > 1.0) {
                    v.normalize().multiply(pull).setY(0.05);
                    e.setVelocity(e.getVelocity().add(v));
                }
            }
        }
        // a Fiend builds Frenzy from range: one stack per pulse that touches a marked enemy (never more per pulse)
        if (hitMarked) {
            int gain = plugin.getConfig().getInt("frenzy.fiend-sources.hellcircle-marked-pulse", 1);
            if (gain > 0) plugin.skills().addFrenzy(p, gain);
        }
    }

    // ------------------------------------------------------------------ Ember Step

    /**
     * Teleports the Fiend to the center of their own circle. Returns false (and keeps the window open) when the
     * destination is blocked, so a failed press costs nothing.
     */
    public boolean emberStep(Player p, Session s) {
        Location c = s.emberStepCenter;
        if (c == null || c.getWorld() == null || !c.getWorld().equals(p.getWorld())) {
            s.emberStepUntil = 0;
            s.emberStepCenter = null;
            return false;
        }
        Location dest = c.clone();
        if (!clear(dest)) {
            dest.add(0, 1, 0); // the circle's center can sit on a ledge edge: allow one block of slack
            if (!clear(dest)) {
                p.sendActionBar(plugin.msg().raw("ember-blocked"));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.7f);
                return false;
            }
        }
        var t = plugin.tuning();
        Location from = p.getLocation();
        World w = from.getWorld();
        w.spawnParticle(Particle.SOUL_FIRE_FLAME, from.clone().add(0, 1, 0), 30, 0.3, 0.6, 0.3, 0.05);
        w.playSound(from, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 0.6f);

        dest.setYaw(from.getYaw());
        dest.setPitch(from.getPitch());
        p.teleport(dest);
        p.setFallDistance(0);
        s.emberStepUntil = 0;
        s.emberStepCenter = null;

        // arrival: brief haste, a fire burst that shoves adjacent enemies away, a little healing inside the circle
        int speedTicks = (int) (t.flat(Skill.HELLCIRCLE, "ember-step-speed-seconds", 2) * 20);
        if (speedTicks > 0) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, speedTicks, 1, false, false, true));
        double r = t.flat(Skill.HELLCIRCLE, "ember-step-burst-radius", 3);
        w.playSound(dest, Sound.ENTITY_BLAZE_SHOOT, 1f, 0.7f);
        w.spawnParticle(Particle.FLAME, dest.clone().add(0, 0.5, 0), 40, r / 2, 0.3, r / 2, 0.08);
        w.spawnParticle(Particle.LAVA, dest.clone().add(0, 0.5, 0), 10, r / 2, 0.2, r / 2, 0);
        plugin.fx().shockwave(dest, r, Material.MAGMA_BLOCK, EMBER, 8);
        plugin.fx().pillar(dest, 1.2, 8, 8, EMBER, VIOLET);
        for (LivingEntity e : w.getNearbyLivingEntities(dest, r)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            plugin.skills().touch(p, Skill.HELLCIRCLE, e);
            Vector push = e.getLocation().toVector().subtract(dest.toVector()).setY(0);
            if (push.lengthSquared() < 1.0e-4) push = new Vector(0, 0, 0.1);
            e.setFireTicks(40);
            e.setVelocity(push.normalize().multiply(0.9).setY(0.4));
        }
        double heal = t.flat(Skill.HELLCIRCLE, "ember-step-heal", 2);
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        if (heal > 0 && max != null) {
            p.setHealth(Math.min(max.getValue(), p.getHealth() + heal));
            w.spawnParticle(Particle.HEART, p.getLocation().add(0, 1.8, 0), 2, 0.3, 0.2, 0.3, 0);
        }
        return true;
    }

    /** The player fits at the destination: feet and head blocks are not solid. */
    private boolean clear(Location loc) {
        Block feet = loc.getBlock();
        Block head = loc.clone().add(0, 1, 0).getBlock();
        return feet.isPassable() && head.isPassable();
    }

    // ------------------------------------------------------------------ imps

    private void spawnImps(Player p, Location center) {
        var t = plugin.tuning();
        int count = Math.max(1, (int) t.flat(Skill.HELLCIRCLE, "imp-count", 1));
        long life = (long) (t.flat(Skill.HELLCIRCLE, "imp-seconds", 12) * 20);
        World w = center.getWorld();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < count; i++) {
            Location loc = center.clone().add(r.nextDouble(-1, 1), 1.5, r.nextDouble(-1, 1));
            Vex v = w.spawn(loc, Vex.class, x -> {
                x.customName(Component.text("Imp", NamedTextColor.DARK_PURPLE));
                x.setPersistent(false);
                x.getPersistentDataContainer().set(plugin.targeting().impKey(), PersistentDataType.STRING,
                        p.getUniqueId().toString());
            });
            imps.add(v.getUniqueId());
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (v.isValid()) {
                    v.getWorld().spawnParticle(Particle.SMOKE, v.getLocation(), 15, 0.3, 0.3, 0.3, 0.02);
                    v.remove();
                }
            }, life);
        }
        if (retarget == null || retarget.isCancelled()) {
            retarget = Bukkit.getScheduler().runTaskTimer(plugin, this::retargetImps, 10L, 10L);
        }
    }

    private void retargetImps() {
        Iterator<UUID> it = imps.iterator();
        while (it.hasNext()) {
            Entity e = Bukkit.getEntity(it.next());
            if (!(e instanceof Vex vex) || !vex.isValid()) { it.remove(); continue; }
            String ownerId = vex.getPersistentDataContainer().get(plugin.targeting().impKey(), PersistentDataType.STRING);
            Player owner = ownerId == null ? null : Bukkit.getPlayer(UUID.fromString(ownerId));
            if (owner == null) { vex.remove(); it.remove(); continue; }
            LivingEntity best = null;
            double bestD = Double.MAX_VALUE;
            for (LivingEntity c : vex.getWorld().getNearbyLivingEntities(vex.getLocation(), 14)) {
                if (!plugin.targeting().isAutoTarget(owner, c)) continue;
                double dist = c.getLocation().distanceSquared(vex.getLocation());
                if (dist < bestD) { bestD = dist; best = c; }
            }
            ((Mob) vex).setTarget(best);
        }
        if (imps.isEmpty() && retarget != null) {
            retarget.cancel();
            retarget = null;
        }
    }
}
