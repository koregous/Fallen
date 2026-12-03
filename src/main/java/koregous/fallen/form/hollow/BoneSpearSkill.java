package koregous.fallen.form.hollow;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Skill 1: a piercing spear that damages and marks every enemy on its line. Thralls go for marked enemies first. */
public final class BoneSpearSkill implements ActiveSkill {
    private static final Skill SK = Skill.BONE_SPEAR;
    private final FallenPlugin plugin;
    private final HollowManager hollow;

    public BoneSpearSkill(FallenPlugin plugin, HollowManager hollow) {
        this.plugin = plugin;
        this.hollow = hollow;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        double range = t.val(SK, "range", tier);
        boolean pierceWalls = tier >= 2 && choice == 1;
        double dmg = t.val(SK, "damage", tier) + ticket.stacks() * t.flat(SK, "frenzy-damage", 1.5);
        double markSecs = t.val(SK, "mark-seconds", tier);

        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        World w = eye.getWorld();
        w.playSound(eye, Sound.ENTITY_SKELETON_SHOOT, 1.2f, 0.6f);
        w.playSound(eye, Sound.ENTITY_VEX_CHARGE, 0.8f, 0.8f);

        Set<UUID> hit = new HashSet<>();
        boolean landed = false;
        for (double dist = 0.8; dist <= range; dist += 0.5) {
            Location at = eye.clone().add(dir.clone().multiply(dist));
            if (!pierceWalls && !at.getBlock().isPassable()) break;
            w.spawnParticle(Particle.SOUL_FIRE_FLAME, at, 1, 0, 0, 0, 0);
            if (((int) (dist * 2)) % 2 == 0) w.spawnParticle(Particle.CRIT, at, 1, 0.05, 0.05, 0.05, 0);
            for (LivingEntity e : w.getNearbyLivingEntities(at, 0.8)) {
                if (!plugin.targeting().isTarget(p, e) || !hit.add(e.getUniqueId())) continue;
                if (!landed) { landed = true; ticket.commit(); } // a spear landed: Frenzy is spent
                plugin.skills().deal(p, SK, e, dmg);
                hollow.mark(e, markSecs);
                w.playSound(e.getLocation(), Sound.ENTITY_SKELETON_HURT, 0.8f, 0.6f);
            }
        }
        if (landed) plugin.skills().grantFullCharge(p);
    }
}
