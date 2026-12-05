package koregous.fallen.form.frostling;

import koregous.fallen.FallenPlugin;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Skill 1, Dust Burst: an instant cone of frost dust in front of the caster. It damages, slows, pushes back a little
 * and builds Chill. Short range, short cooldown, no mobility: the first step of hit, freeze, shatter.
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
        double range = t.val(SK, "range", tier);
        if (tier >= 2 && choice == 1) range *= t.flat(SK, "range-branch-a-mult", 1.5);
        double half = Math.toRadians(t.flat(SK, "cone-half-angle-degrees", 40));
        double damage = t.val(SK, "damage", tier) + ticket.stacks() * t.flat(SK, "frenzy-damage", 1.5);
        int stacks = (int) t.val(SK, "chill-stacks", tier);
        int hoarfrost = tier >= 2 && choice == 2 ? (int) t.flat(SK, "hoarfrost-extra-stacks", 1) : 0;
        double push = t.flat(SK, "push", 0.6);
        int slowTicks = (int) (t.flat(SK, "slow-seconds", 2) * 20);
        int slowAmp = (int) t.flat(SK, "slow-amplifier", 0);

        Location eye = p.getEyeLocation();
        Vector look = eye.getDirection().normalize();
        World w = eye.getWorld();
        spray(eye, look, range, half);
        w.playSound(eye, Sound.ENTITY_PLAYER_HURT_FREEZE, 0.8f, 1.5f);
        w.playSound(eye, Sound.BLOCK_POWDER_SNOW_STEP, 1f, 1.2f);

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
            plugin.skills().deal(p, SK, e, damage);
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
