package koregous.fallen.form.frostling;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import org.bukkit.Bukkit;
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

import java.util.concurrent.ThreadLocalRandom;

/**
 * Skill 1, Icedust: a cone of frost dust with a short plant-and-exhale wind-up (at tier 3 you skate forward through it
 * instead of planting). It damages, slows, pushes back a little and builds Chill, and it hits enemies that are already
 * slowed much harder: slow is what makes the Frostling dangerous. A heavier hit on a longer cooldown, not a spam button.
 */
public final class IcedustSkill implements ActiveSkill {
    private static final Skill SK = Skill.ICEDUST;
    private static final Particle.DustOptions PALE = new Particle.DustOptions(Color.fromRGB(235, 245, 255), 1.3f);
    private static final Particle.DustOptions ICE = new Particle.DustOptions(Color.fromRGB(120, 180, 255), 1.3f);

    private final FallenPlugin plugin;
    private final FrostEffects frost;

    public IcedustSkill(FallenPlugin plugin, FrostEffects frost) {
        this.plugin = plugin;
        this.frost = frost;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        int windup = (int) Math.round(t.flat(SK, "windup-seconds", 0.3) * 20);
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.BLOCK_POWDER_SNOW_STEP, 1f, 0.6f);
        w.playSound(p.getLocation(), Sound.ENTITY_PLAYER_BREATH, 0.8f, 0.7f);
        if (windup <= 0) {
            burst(p, tier, choice, ticket);
            return;
        }

        Session s = plugin.forms().peek(p);
        final int plantAmp = (int) t.flat(SK, "plant-slow-amplifier", 3);
        final boolean slide = tier >= 3 && t.flat(SK, "slide-power", 1.4) > 0;
        Vector look = p.getEyeLocation().getDirection();
        if (slide) {
            // tier 3: skate forward while you cast (ice carries you further)
            Vector dir = look.clone().setY(0);
            if (dir.lengthSquared() < 1.0e-4) dir = new Vector(0, 0, 1);
            p.setVelocity(dir.normalize().multiply(t.flat(SK, "slide-power", 1.4)).setY(0.1));
        } else if (plantAmp >= 0 && s != null) {
            // plant your feet: our own Slowness, so Frostborn's cleanse has to let it through
            s.rootUntil = System.currentTimeMillis() + windup * 50L + 250;
            plugin.passives().bypassCleanse(() ->
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, windup + 4, plantAmp, false, false, false)));
            p.setVelocity(new Vector(0, Math.min(0, p.getVelocity().getY()), 0));
        }

        // the inhale: flakes drawn in toward the caster's mouth
        new BukkitRunnable() {
            int n = 0;
            @Override public void run() {
                if (++n > windup || !p.isOnline() || p.isDead()) { cancel(); return; }
                Location eye = p.getEyeLocation();
                Vector dir = eye.getDirection().normalize();
                ThreadLocalRandom rnd = ThreadLocalRandom.current();
                for (int i = 0; i < 6; i++) {
                    Location at = eye.clone().add(dir.clone().multiply(1.6)).add(
                            rnd.nextDouble(-0.7, 0.7), rnd.nextDouble(-0.6, 0.6), rnd.nextDouble(-0.7, 0.7));
                    Vector to = eye.toVector().subtract(at.toVector()).normalize();
                    p.getWorld().spawnParticle(Particle.SNOWFLAKE, at, 0, to.getX(), to.getY(), to.getZ(), 0.25);
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || p.isDead()) return;
            Session cur = plugin.forms().peek(p);
            if (cur == null || !cur.effectsApplied || cur.form != Form.FROSTLING) return;
            if (!slide && plantAmp >= 0) {
                if (cur.snapChargeUntil == 0) cur.rootUntil = 0;
                PotionEffect pe = p.getPotionEffect(PotionEffectType.SLOWNESS);
                if (pe != null && pe.getAmplifier() == plantAmp) p.removePotionEffect(PotionEffectType.SLOWNESS);
            }
            burst(p, tier, choice, ticket);
        }, windup);
    }

    private void burst(Player p, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        double range = t.val(SK, "range", tier);
        if (tier >= 2 && choice == 1) range *= t.flat(SK, "range-branch-a-mult", 1.5);
        double half = Math.toRadians(t.flat(SK, "cone-half-angle-degrees", 50));
        double damage = t.val(SK, "damage", tier) + ticket.stacks() * t.flat(SK, "frenzy-damage", 1.0);
        double slowedMult = t.flat(SK, "slowed-damage-mult", 1.5);
        int stacks = (int) t.val(SK, "chill-stacks", tier);
        int hoarfrost = tier >= 2 && choice == 2 ? (int) t.flat(SK, "hoarfrost-extra-stacks", 1) : 0;
        double push = t.flat(SK, "push", 0.6);
        int slowTicks = (int) (t.flat(SK, "slow-seconds", 3) * 20);
        int slowAmp = (int) t.flat(SK, "slow-amplifier", 1);

        Location eye = p.getEyeLocation();
        Vector look = eye.getDirection().normalize();
        World w = eye.getWorld();
        spray(eye, look, range, half);
        w.playSound(eye, Sound.ENTITY_PLAYER_HURT_FREEZE, 0.9f, 1.3f);
        w.playSound(eye, Sound.BLOCK_POWDER_SNOW_STEP, 1f, 1.2f);
        w.playSound(eye, Sound.BLOCK_GLASS_BREAK, 0.5f, 1.6f);

        Vector flat = look.clone().setY(0);
        if (flat.lengthSquared() < 1.0e-4) flat = new Vector(0, 0, 1);
        flat.normalize();
        double cosHalf = Math.cos(half);
        ChillManager chill = plugin.skills().chill();

        for (LivingEntity e : w.getNearbyLivingEntities(eye, range + 1, range + 1, range + 1)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            Vector to = e.getLocation().add(0, e.getHeight() * 0.5, 0).toVector().subtract(eye.toVector());
            double dist = to.length();
            if (dist - e.getWidth() * 0.5 > range) continue;
            // very close enemies are always in: standing at your feet should not dodge the cone
            if (dist > 1.6 && to.clone().normalize().dot(look) < cosHalf) continue;
            if (!p.hasLineOfSight(e)) continue;

            ticket.commit(); // the burst landed: Frenzy is spent
            boolean wasChilled = chill.stacksOf(e) > 0;
            boolean wasSlowed = e.hasPotionEffect(PotionEffectType.SLOWNESS); // read BEFORE this burst slows it
            double dealt = wasSlowed ? damage * slowedMult : damage;
            plugin.skills().deal(p, SK, e, dealt);
            if (wasSlowed) {
                w.spawnParticle(Particle.SNOWFLAKE, e.getLocation().add(0, e.getHeight() * 0.6, 0), 14, 0.3, 0.4, 0.3, 0.06);
            }
            chill.addStacks(p, e, stacks + (wasChilled ? hoarfrost : 0));
            frost.slow(e, slowTicks, slowAmp);
            e.setVelocity(flat.clone().multiply(push).setY(0.2));
            plugin.skills().grantFullCharge(p);
        }
    }

    /** The visual: dust and snow flung out of the caster in a cone, instantly. */
    private void spray(Location eye, Vector look, double range, double half) {
        World w = eye.getWorld();
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Vector helper = Math.abs(look.getY()) > 0.95 ? new Vector(1, 0, 0) : new Vector(0, 1, 0);
        Vector right = look.clone().crossProduct(helper).normalize();
        Vector up = right.clone().crossProduct(look).normalize();
        Location origin = eye.clone().add(look.clone().multiply(0.5)).subtract(0, 0.25, 0);
        double tan = Math.tan(half);
        int bits = 30 + (int) (range * 8);
        for (int i = 0; i < bits; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            double r = Math.sqrt(rnd.nextDouble()) * tan;
            Vector dir = look.clone()
                    .add(right.clone().multiply(Math.cos(a) * r))
                    .add(up.clone().multiply(Math.sin(a) * r))
                    .normalize();
            // count 0 turns the offset into a direction and the last number into a speed: the flakes fly outward
            w.spawnParticle(Particle.SNOWFLAKE, origin, 0, dir.getX(), dir.getY(), dir.getZ(), 0.3 + rnd.nextDouble() * 0.4);
            if (i % 2 == 0) {
                Location at = origin.clone().add(dir.multiply(rnd.nextDouble() * range));
                w.spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0, i % 4 == 0 ? PALE : ICE);
            }
        }
    }
}
