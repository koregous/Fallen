package koregous.fallen.form.ghoul;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/**
 * Skill 2: copy half of a poisoned enemy's Venom stacks to everything around it. Aim at an enemy with 2+ stacks, or
 * it picks the nearest poisoned one. Refused with no cost when nothing is poisoned (or nobody is near enough to
 * catch it); Frenzy is only spent when it actually infects someone.
 */
public final class PestilenceSkill implements ActiveSkill {
    private static final Skill SK = Skill.PESTILENCE;
    private final FallenPlugin plugin;
    private final VenomManager venom;

    public PestilenceSkill(FallenPlugin plugin, VenomManager venom) {
        this.plugin = plugin;
        this.venom = venom;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        var t = plugin.tuning();
        double range = t.flat(SK, "cast-range", 20);
        LivingEntity origin = pick(p, range);
        if (origin == null) {
            refuse(p, "ghoul-nothing-poisoned");
            return;
        }
        double radius = t.val(SK, "radius", tier);
        boolean all = tier >= 2 && choice == 1;      // Epidemic
        boolean carrier = tier >= 2 && choice == 2;  // Carrier
        int pass = tier >= 3 ? (int) Math.round(t.flat(SK, "pass-seconds", 6) * 20) : 0;
        int bonus = ticket.stacks() * (int) t.flat(SK, "frenzy-stacks", 1);

        int reached = venom.pestilence(p, origin, radius, all, bonus, carrier, pass);
        if (reached <= 0) {
            refuse(p, "ghoul-no-neighbors");
            return;
        }
        ticket.commit(); // it landed: the Frenzy is spent
        plugin.skills().grantFullCharge(p);
        Location at = origin.getLocation().add(0, origin.getHeight() * 0.5, 0);
        at.getWorld().playSound(at, Sound.ENTITY_ZOMBIE_INFECT, 1f, 0.7f);
        at.getWorld().spawnParticle(Particle.DUST, at, 30, radius * 0.25, 0.5, radius * 0.25, 0, VenomManager.VENOM_DUST);
        if (reached >= plugin.getConfig().getInt("frenzy.ghoul-sources.pestilence-min-targets", 3)) {
            int gain = plugin.getConfig().getInt("frenzy.ghoul-sources.pestilence-spread", 1);
            if (gain > 0) plugin.skills().addFrenzy(p, gain);
        }
    }

    /** A refused cast costs nothing: the charge goes back. */
    private void refuse(Player p, String key) {
        plugin.skills().refundCharge(p, SK);
        p.sendActionBar(plugin.msg().raw(key));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.7f);
    }

    /** The aimed enemy with 2+ stacks, else the nearest poisoned enemy in range. */
    private LivingEntity pick(Player p, double range) {
        Entity aimed = p.getTargetEntity((int) range);
        if (aimed instanceof LivingEntity le && plugin.targeting().isTarget(p, le) && venom.stacksOf(le) >= 2) return le;
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        Location from = p.getLocation();
        for (LivingEntity e : p.getWorld().getNearbyLivingEntities(from, range)) {
            if (!plugin.targeting().isTarget(p, e) || !venom.isPoisoned(e)) continue;
            double dist = e.getLocation().distanceSquared(from);
            if (dist < bestD) { bestD = dist; best = e; }
        }
        return best;
    }
}
