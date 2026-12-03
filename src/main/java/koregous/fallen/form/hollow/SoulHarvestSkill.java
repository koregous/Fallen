package koregous.fallen.form.hollow;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vex;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Skill 2: consume your nearest Thrall. You heal and it explodes, hurting nearby enemies. */
public final class SoulHarvestSkill implements ActiveSkill {
    private static final Skill SK = Skill.SOUL_HARVEST;
    private final FallenPlugin plugin;
    private final HollowManager hollow;

    public SoulHarvestSkill(FallenPlugin plugin, HollowManager hollow) {
        this.plugin = plugin;
        this.hollow = hollow;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();
        List<Vex> mine = new ArrayList<>(hollow.thrallsOf(p));
        if (mine.isEmpty()) {
            plugin.skills().refundCharge(p, SK); // refused casts cost nothing
            p.sendActionBar(plugin.msg().raw("hollow-no-thrall"));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.7f);
            return;
        }
        Location from = p.getLocation();
        mine.sort(Comparator.comparingDouble(v -> v.getLocation().distanceSquared(from)));
        List<Vex> use = tier >= 2 && choice == 1 ? mine : mine.subList(0, 1);

        double radius = t.val(SK, "radius", tier);
        double dmg = t.val(SK, "damage", tier) + ticket.stacks() * t.flat(SK, "frenzy-damage", 1.0);
        double heal = t.val(SK, "heal", tier);
        boolean leave = tier >= 2 && choice == 2;
        boolean hitAny = false;
        double totalHeal = 0;

        for (Vex v : new ArrayList<>(use)) {
            Location at = v.getLocation();
            World w = at.getWorld();
            hollow.consume(v);
            w.spawnParticle(Particle.SOUL_FIRE_FLAME, at, 40, radius / 3, 0.5, radius / 3, 0.08);
            w.spawnParticle(Particle.EXPLOSION, at, 1, 0, 0, 0, 0);
            w.playSound(at, Sound.ENTITY_VEX_DEATH, 1.2f, 0.5f);
            w.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.4f);
            for (LivingEntity e : w.getNearbyLivingEntities(at, radius)) {
                if (!plugin.targeting().isTarget(p, e)) continue;
                plugin.skills().deal(p, SK, e, dmg);
                hitAny = true;
            }
            totalHeal += heal;
            if (leave) hollow.summon(p, at, false, t.flat(SK, "leftover-seconds", 8));
        }
        if (hitAny) { ticket.commit(); plugin.skills().grantFullCharge(p); }
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max != null && totalHeal > 0) {
            p.setHealth(Math.min(max.getValue(), p.getHealth() + totalHeal));
            p.getWorld().spawnParticle(Particle.HEART, p.getLocation().add(0, 1.8, 0), 3, 0.3, 0.1, 0.3, 0);
        }
    }
}
