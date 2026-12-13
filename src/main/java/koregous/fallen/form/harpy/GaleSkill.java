package koregous.fallen.form.harpy;

import koregous.fallen.FallenPlugin;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Skill 2: a cone of wind that throws enemies up, holds them for a moment, then drops them. The fall adds
 * armor-ignoring damage per block. Bosses and fliers only take the gust itself.
 */
public final class GaleSkill implements ActiveSkill {
    private static final Skill SK = Skill.GALE;

    private final FallenPlugin plugin;
    private final HarpyManager harpy;
    private final Map<UUID, Aloft> aloft = new HashMap<>();

    private static final class Aloft {
        Player owner;
        LivingEntity target;
        int age;
        int hangTicks;
        double peakY;
        double perBlock;
        double cap;
        boolean downdraft;
        double staggerSeconds;
        Location pull; // Cyclone centre, or null
    }

    public GaleSkill(FallenPlugin plugin, HarpyManager harpy) {
        this.plugin = plugin;
        this.harpy = harpy;
    }

    public void start() { Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L); }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        double range = t.flat(SK, "range", 10);
        double endWidth = t.val(SK, "width", tier);
        double damage = t.flat(SK, "damage", 4) + ticket.stacks() * t.flat(SK, "frenzy-damage", 0.5);
        Location origin = p.getLocation();
        World w = origin.getWorld();
        Vector f = origin.getDirection().setY(0);
        if (f.lengthSquared() < 1.0e-4) f = new Vector(0, 0, 1);
        f.normalize();
        Location centre = origin.clone().add(f.clone().multiply(range * 0.6));

        int hit = 0, lifted = 0;
        for (LivingEntity e : w.getNearbyLivingEntities(origin, range, 12, range)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            Vector to = e.getLocation().toVector().subtract(origin.toVector());
            double along = to.getX() * f.getX() + to.getZ() * f.getZ();
            if (along < 0 || along > range) continue;
            double side = Math.abs(to.getX() * -f.getZ() + to.getZ() * f.getX());
            if (side > 1.2 + (endWidth / 2) * (along / range)) continue;
            hit++;
            plugin.skills().deal(p, SK, e, damage);
            if (e.isDead() || !liftable(e)) continue;
            lift(p, e, tier, choice, choice == 1 && tier >= 2 ? centre : null);
            lifted++;
        }
        if (hit > 0) {
            ticket.commit();
            plugin.skills().grantFullCharge(p);
        }
        if (lifted >= (int) plugin.getConfig().getInt("frenzy.harpy-sources.gale-min-targets", 3)) {
            plugin.skills().addFrenzy(p, plugin.getConfig().getInt("frenzy.harpy-sources.gale-lift", 1));
        }
        gust(p, tier, origin, f, range, endWidth);
    }

    private boolean liftable(LivingEntity e) {
        if (e instanceof Ghast || e instanceof Phantom || e instanceof Vex || e instanceof Blaze || e instanceof Bat
                || e instanceof Bee || e instanceof Wither || e instanceof EnderDragon || !e.hasGravity()) return false;
        AttributeInstance max = e.getAttribute(Attribute.MAX_HEALTH);
        return max == null || max.getValue() < plugin.getConfig().getDouble("stagger.immune-max-health", 100);
    }

    /** Also used by Skyfall (Cloudbreak). */
    void lift(Player p, LivingEntity e, int tier, int choice, Location pull) {
        if (!liftable(e)) return;
        var t = plugin.tuning();
        boolean downdraft = tier >= 2 && choice == 2;
        Aloft a = new Aloft();
        a.owner = p;
        a.target = e;
        a.peakY = e.getLocation().getY();
        a.hangTicks = (int) (t.flat(SK, "hang-seconds", 1.2) * 20);
        a.downdraft = downdraft;
        a.perBlock = t.flat(SK, "damage-per-block", 1) * (downdraft ? 2 : 1);
        a.cap = t.flat(SK, "max-fall-damage", 12) * (downdraft ? 2 : 1);
        a.staggerSeconds = downdraft ? t.flat(SK, "downdraft-stagger-seconds", 1.5) : 0;
        a.pull = pull;
        e.setVelocity(new Vector(0, t.flat(SK, "launch", 0.8), 0));
        aloft.put(e.getUniqueId(), a);
    }

    private void tick() {
        if (aloft.isEmpty()) return;
        Iterator<Aloft> it = aloft.values().iterator();
        while (it.hasNext()) {
            Aloft a = it.next();
            LivingEntity e = a.target;
            if (!e.isValid() || e.isDead() || !a.owner.isOnline()) { it.remove(); continue; }
            a.age++;
            a.peakY = Math.max(a.peakY, e.getLocation().getY());
            if (a.age == 7) { // at the top of the throw: hang there
                e.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, a.hangTicks, 0, false, false, false));
            }
            if (a.age > 7 && a.age < 7 + a.hangTicks) {
                if (a.pull != null) {
                    Vector in = a.pull.toVector().subtract(e.getLocation().toVector()).setY(0).multiply(0.15);
                    e.setVelocity(in.setY(e.getVelocity().getY()));
                }
                if (a.age % 3 == 0) HarpyEffects.column(e.getLocation().subtract(0, 1, 0), 0.7, 2, a.age);
            }
            if (a.age == 7 + a.hangTicks) { // the drop
                e.setVelocity(new Vector(0, a.downdraft ? -1.4 : -0.5, 0));
                e.getWorld().spawnParticle(Particle.GUST, e.getLocation().add(0, e.getHeight() + 0.3, 0), 1, 0, 0, 0, 0);
            }
            boolean landed = a.age > 7 + a.hangTicks && e.isOnGround();
            if (!landed && a.age < 7 + a.hangTicks + 60) continue;
            it.remove();
            land(a, e);
        }
    }

    private void land(Aloft a, LivingEntity e) {
        Location at = e.getLocation();
        World w = at.getWorld();
        double dmg = Math.min(a.cap, Math.floor(a.peakY - at.getY()) * a.perBlock);
        w.spawnParticle(Particle.CLOUD, at, 14, 0.5, 0.05, 0.5, 0.08);
        w.playSound(at, Sound.ENTITY_GENERIC_BIG_FALL, 1f, 0.8f);
        if (dmg <= 0) return;
        plugin.stagger().damageNumber(a.owner, e, dmg, NamedTextColor.YELLOW, a.downdraft);
        plugin.skills().bleed().burst(a.owner, e, dmg); // shared armor-ignoring damage with kill credit
        if (a.staggerSeconds > 0 && !e.isDead()) plugin.stagger().force(a.owner, e, a.staggerSeconds);
    }

    /** The wind front racing down the cone. */
    private void gust(Player p, int tier, Location origin, Vector f, double range, double endWidth) {
        World w = origin.getWorld();
        Vector side = new Vector(-f.getZ(), 0, f.getX());
        HarpyEffects.wings(p, 1.4, 0.2);
        w.playSound(origin, Sound.ENTITY_BREEZE_SHOOT, 1.2f, 0.6f);
        w.playSound(origin, Sound.ENTITY_ENDER_DRAGON_FLAP, 1.2f, 0.9f);
        for (int step = 1; step <= 5; step++) {
            final double dist = range * step / 5.0;
            final boolean last = step == 5;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                double half = 0.6 + (endWidth / 2) * (dist / range);
                for (double x = -half; x <= half; x += 0.7) {
                    double curve = 0.8 * (1 - (x * x) / (half * half));
                    Location at = origin.clone().add(f.clone().multiply(dist + curve)).add(side.clone().multiply(x));
                    w.spawnParticle(Particle.CLOUD, at.clone().add(0, 0.4, 0), 2, 0.1, 0.2, 0.1, 0.02);
                    w.spawnParticle(Particle.DUST, at.clone().add(0, 1.2, 0), 2, 0.1, 0.4, 0.1, 0,
                            new Particle.DustOptions(HarpyEffects.FEATHER, 1.4f));
                }
                Location mid = origin.clone().add(f.clone().multiply(dist)).add(0, 1, 0);
                w.spawnParticle(Particle.SWEEP_ATTACK, mid, 3, half * 0.5, 0.3, half * 0.5, 0);
                plugin.fx().feathers(tier, mid, last ? 5 : 2);
                if (last) w.spawnParticle(Particle.GUST_EMITTER_SMALL, mid, 1, 0, 0, 0, 0);
            }, step);
        }
    }

    /** The caster's victims still come down by themselves (Levitation expires); the bonus damage is dropped. */
    public void abort(Player p) {
        aloft.values().removeIf(a -> a.owner.getUniqueId().equals(p.getUniqueId()));
    }
}
