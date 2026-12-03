package koregous.fallen.form.draugr;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * Skill 2: slam the ground around you. Enemies are thrown up. Spends up to half the Grudge bank for extra damage
 * and Frenzy for more; hitting three or more builds Frenzy.
 */
public final class GraveSlamSkill implements ActiveSkill {
    private static final Skill SK = Skill.GRAVE_SLAM;
    private final FallenPlugin plugin;
    private final DraugrManager draugr;

    public GraveSlamSkill(FallenPlugin plugin, DraugrManager draugr) {
        this.plugin = plugin;
        this.draugr = draugr;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();
        double radius = t.val(SK, "radius", tier);
        if (tier >= 2 && choice == 1) radius += t.flat(SK, "branch-a-radius-add", 2);
        double base = t.val(SK, "damage", tier);
        double spendable = draugr.peekSpend(s, t.flat(SK, "grudge-spend-fraction", 0.5));
        double dmg = base + spendable * t.flat(SK, "damage-per-grudge", 0.6) + ticket.stacks() * t.flat(SK, "frenzy-damage", 1.0);

        Location at = p.getLocation();
        int hits = slam(p, at, radius, dmg);
        if (hits > 0) {
            ticket.commit();
            draugr.spend(s, spendable);
            plugin.skills().grantFullCharge(p);
            if (hits >= 3) plugin.skills().addFrenzy(p, (int) t.flat(SK, "multi-hit-frenzy", 1));
        }
        if (tier >= 2 && choice == 2) {
            draugr.slowPatch(p, at, radius * 0.8, (int) (t.flat(SK, "patch-seconds", 4) * 20));
        }
        if (tier >= 3) {
            final double r2 = radius * t.flat(SK, "aftershock-radius-mult", 0.7);
            final double d2 = base * t.flat(SK, "aftershock-damage-mult", 0.6);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && !p.isDead()) slam(p, p.getLocation(), r2, d2);
            }, (long) t.flat(SK, "aftershock-delay-ticks", 16));
        }
    }

    /** One slam. Returns how many enemies it hit. */
    private int slam(Player p, Location at, double radius, double damage) {
        World w = at.getWorld();
        w.playSound(at, Sound.ENTITY_IRON_GOLEM_ATTACK, 1.2f, 0.5f);
        w.playSound(at, Sound.BLOCK_ANVIL_LAND, 0.7f, 0.6f);
        w.spawnParticle(Particle.EXPLOSION, at.clone().add(0, 0.3, 0), 1, 0, 0, 0, 0);
        for (double a = 0; a < Math.PI * 2; a += Math.PI / 12) {
            for (double r = radius / 2; r <= radius; r += radius / 2) {
                w.spawnParticle(Particle.BLOCK, at.clone().add(Math.cos(a) * r, 0.2, Math.sin(a) * r), 2, 0.2, 0.1, 0.2, 0.05,
                        Material.COARSE_DIRT.createBlockData());
            }
        }
        int hits = 0;
        for (LivingEntity e : w.getNearbyLivingEntities(at, radius, 2.5, radius)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            double dx = e.getLocation().getX() - at.getX();
            double dz = e.getLocation().getZ() - at.getZ();
            if (dx * dx + dz * dz > radius * radius) continue;
            plugin.skills().deal(p, SK, e, damage);
            Vector v = e.getVelocity();
            e.setVelocity(new Vector(v.getX(), 0.6, v.getZ()));
            hits++;
        }
        return hits;
    }
}
