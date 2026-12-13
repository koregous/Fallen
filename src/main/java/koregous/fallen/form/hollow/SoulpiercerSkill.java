package koregous.fallen.form.hollow;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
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
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Skill 1: a piercing spear that damages and marks every enemy on its line. Thralls go for marked enemies first.
 * The caster draws the spear back first ({@code windup-seconds}): Slowness for that moment pinches the field of view,
 * the "zoom in", and the release snaps it wide again. {@code windup-seconds: 0} makes it instant.
 */
public final class SoulpiercerSkill implements ActiveSkill {
    private static final Skill SK = Skill.SOULPIERCER;
    private static final Color SOUL = Color.fromRGB(60, 200, 255);
    private static final Color VIOLET = Color.fromRGB(150, 60, 255);
    private final FallenPlugin plugin;
    private final HollowManager hollow;

    public SoulpiercerSkill(FallenPlugin plugin, HollowManager hollow) {
        this.plugin = plugin;
        this.hollow = hollow;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        int windup = (int) Math.round(t.flat(SK, "windup-seconds", 0.4) * 20);
        int amp = (int) t.flat(SK, "windup-slow-amplifier", 1);
        Session s = plugin.forms().peek(p);
        if (windup <= 0 || s == null) {
            fire(p, tier, choice, ticket);
            return;
        }
        if (amp >= 0) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, windup + 2, amp, false, false, false));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_VEX_CHARGE, 0.8f, 0.8f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline() || p.isDead() || plugin.forms().peek(p) != s || !s.effectsApplied || s.form != Form.HOLLOW) return;
            if (amp >= 0) { // remove the draw-back's Slowness, but only if it is ours
                PotionEffect pe = p.getPotionEffect(PotionEffectType.SLOWNESS);
                if (pe != null && pe.getAmplifier() == amp) p.removePotionEffect(PotionEffectType.SLOWNESS);
            }
            fire(p, tier, choice, ticket);
        }, windup);
    }

    private void fire(Player p, int tier, int choice, FrenzyTicket ticket) {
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
        double reached = 0;
        for (double dist = 0.8; dist <= range; dist += 0.5) {
            Location at = eye.clone().add(dir.clone().multiply(dist));
            if (!pierceWalls && !at.getBlock().isPassable()) break;
            reached = dist;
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
        plugin.fx().twist(tier, eye, dir, reached, SOUL, VIOLET); // effects.enhanced: the spear's path twists
        if (landed) plugin.skills().grantFullCharge(p);
    }
}
