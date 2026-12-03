package koregous.fallen.form.frostling;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Skill 1: fangs of frost run along the ground in the cast direction. */
public final class IcedustSkill implements ActiveSkill {
    private static final Skill SK = Skill.ICEDUST;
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
        int lines = tier >= 2 && choice == 2 ? 3 : 1;
        double spread = Math.toRadians(t.flat(SK, "fan-angle-degrees", 20));
        double damage = t.val(SK, "damage", tier) + ticket.stacks() * t.flat(SK, "frenzy-damage", 1.5);
        int freezeTicks = (int) (t.val(SK, "freeze-seconds", tier) * 20);
        int slowTicks = (int) (t.flat(SK, "slow-seconds", 3) * 20);
        int slowAmp = (int) t.flat(SK, "slow-amplifier", 0);

        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1.0e-4) dir = new Vector(0, 0, 1);
        dir.normalize();
        Location origin = p.getLocation();
        World w = origin.getWorld();
        w.playSound(origin, Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 1.4f);
        w.playSound(origin, Sound.ENTITY_EVOKER_FANGS_ATTACK, 0.8f, 1.6f);

        Set<UUID> hit = new HashSet<>(); // one target is hit once per cast, even by a fan
        for (int i = 0; i < lines; i++) {
            double angle = lines == 1 ? 0 : (i - (lines - 1) / 2.0) * spread;
            Vector lineDir = dir.clone().rotateAroundY(angle);
            run(p, origin, lineDir, range, damage, freezeTicks, slowTicks, slowAmp, hit, ticket);
        }
    }

    private void run(Player p, Location origin, Vector dir, double range, double damage, int freezeTicks,
                     int slowTicks, int slowAmp, Set<UUID> hit, FrenzyTicket ticket) {
        final double step = 1.5;
        new BukkitRunnable() {
            double dist = 1.0;

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead() || dist > range) { cancel(); return; }
                Location at = FrostEffects.ground(origin.clone().add(dir.clone().multiply(dist)));
                FrostEffects.fang(at);
                at.getWorld().playSound(at, Sound.BLOCK_GLASS_BREAK, 0.25f, 1.8f);
                Location mid = at.clone().add(0, 1, 0);
                for (LivingEntity e : at.getWorld().getNearbyLivingEntities(mid, 1.0, 1.4, 1.0)) {
                    if (!plugin.targeting().isTarget(p, e) || !hit.add(e.getUniqueId())) continue;
                    ticket.commit(); // a fang landed: Frenzy is spent
                    plugin.skills().deal(p, SK, e, damage);
                    frost.slow(e, slowTicks, slowAmp);
                    frost.freeze(e, freezeTicks);
                    plugin.skills().grantFullCharge(p);
                }
                dist += step;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }
}
