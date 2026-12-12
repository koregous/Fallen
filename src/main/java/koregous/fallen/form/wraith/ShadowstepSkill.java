package koregous.fallen.form.wraith;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.Color;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Skill 1: blink forward, or behind the enemy you aim at. The next hit inside the window is a guaranteed backstab.
 * A cast with nowhere to land costs nothing.
 */
public final class ShadowstepSkill implements ActiveSkill {
    private static final Skill SK = Skill.SHADOWSTEP;
    private final FallenPlugin plugin;
    private final WraithManager wraith;

    public ShadowstepSkill(FallenPlugin plugin, WraithManager wraith) {
        this.plugin = plugin;
        this.wraith = wraith;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        double range = t.val(SK, "range", tier);

        Location from = p.getLocation();
        Location dest = null;
        boolean onTarget = false;

        Entity looked = p.getTargetEntity((int) Math.ceil(range));
        if (looked instanceof LivingEntity target && plugin.targeting().isTarget(p, target)) {
            dest = WraithManager.behindTarget(target);
            onTarget = dest != null;
            if (onTarget) plugin.skills().touch(p, SK, target); // a training dummy ticks Shadowstep off
        }
        if (dest == null) dest = blinkForward(p, range);
        if (dest == null) {
            plugin.skills().refundCharge(p, SK); // nowhere to land: no charge spent
            p.sendActionBar(plugin.msg().raw("shadowstep-blocked"));
            p.playSound(from, Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.7f);
            return;
        }

        // tier 2B: enemies where you vanished lose track of you
        if (tier >= 2 && choice == 2) vanishBurst(p, from);

        WraithManager.puff(from);
        plugin.fx().afterimage(tier, from, from.clone().add(0, 1.5, 0), Color.fromRGB(140, 60, 220)); // effects.enhanced: violet vertical streak at departure
        World w = from.getWorld();
        w.playSound(from, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.4f);

        dest.setPitch(from.getPitch());
        if (!onTarget) dest.setYaw(from.getYaw());
        p.teleport(dest);
        p.setFallDistance(0);
        WraithManager.puff(dest);
        plugin.fx().afterimage(tier, dest, dest.clone().add(0, 1.5, 0), Color.fromRGB(140, 60, 220)); // effects.enhanced: violet vertical streak at arrival
        w.playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.8f);

        long now = System.currentTimeMillis();
        double window = t.val(SK, "backstab-window-seconds", tier);
        if (tier >= 2 && choice == 1) window = Math.max(window, t.flat(SK, "backstab-window-branch-a-seconds", 5));
        s.backstabUntil = now + (long) (window * 1000);
        s.shadowstepKillUntil = now + (long) (t.flat(SK, "kill-window-seconds", 4) * 1000);
        plugin.skills().grantFullCharge(p); // the next swing counts as fully charged: do not break the rhythm

        double haste = t.val(SK, "speed-seconds", tier);
        if (haste > 0) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, (int) (haste * 20), 1, false, false, true));
        // a blink does not use Frenzy: nothing to commit
    }

    /** Straight blink along the look direction, stopping short of walls. Returns null if there is no room. */
    private Location blinkForward(Player p, double range) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        double reach = range;
        RayTraceResult hit = p.getWorld().rayTraceBlocks(eye, dir, range, FluidCollisionMode.NEVER, true);
        if (hit != null && hit.getHitPosition() != null) {
            reach = Math.max(0, hit.getHitPosition().distance(eye.toVector()) - 0.7);
        }
        // walk back from the far end until a standing spot is found
        for (double d = reach; d >= 1.5; d -= 0.5) {
            Location feet = eye.clone().add(dir.clone().multiply(d)).subtract(0, 1.62, 0);
            Location spot = WraithManager.settle(feet);
            if (spot != null) return spot;
        }
        return null;
    }

    /** Tier 2B: hostile mobs near the starting point drop their target and are slowed for a moment. */
    private void vanishBurst(Player p, Location at) {
        var t = plugin.tuning();
        double r = t.flat(SK, "vanish-radius", 4);
        int ticks = (int) (t.flat(SK, "vanish-slow-seconds", 2) * 20);
        for (LivingEntity e : at.getWorld().getNearbyLivingEntities(at, r)) {
            if (!plugin.targeting().isTarget(p, e)) continue;
            plugin.skills().touch(p, SK, e);
            if (e instanceof org.bukkit.entity.Mob m) m.setTarget(null);
            e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 1, false, true, false));
        }
    }
}
