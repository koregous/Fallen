package koregous.fallen.form.hollow;

import org.bukkit.Color;
import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.entity.Vex;

/**
 * Skill 3, the Hollow ultimate. A horde of empowered Thralls that ignores your Thrall limit. Needs full Frenzy and
 * spends all of it; every stack adds time.
 */
public final class LegionSkill implements ActiveSkill {
    private static final Skill SK = Skill.LEGION;
    private static final Color SOUL = Color.fromRGB(60, 200, 255);
    private static final Color VIOLET = Color.fromRGB(150, 60, 255);
    private final FallenPlugin plugin;
    private final HollowManager hollow;

    public LegionSkill(FallenPlugin plugin, HollowManager hollow) {
        this.plugin = plugin;
        this.hollow = hollow;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();
        ticket.commit(); // Legion always resolves: the Frenzy is spent now
        int count = (int) t.val(SK, "thralls", tier);
        if (tier >= 2 && choice == 1) count += (int) t.flat(SK, "branch-a-extra-thralls", 2);
        double life = t.val(SK, "duration-seconds", tier) + ticket.stacks() * t.flat(SK, "frenzy-seconds", 0.5);
        s.legionUntil = System.currentTimeMillis() + (long) (life * 1000);
        boolean burst = tier >= 2 && choice == 2;

        Location at = p.getLocation();
        at.getWorld().playSound(at, Sound.ENTITY_EVOKER_PREPARE_SUMMON, 1.4f, 0.6f);
        at.getWorld().playSound(at, Sound.ENTITY_VEX_AMBIENT, 1.2f, 0.5f);
        at.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, at.clone().add(0, 0.5, 0), 60, 1.5, 0.4, 1.5, 0.06);
        plugin.fx().sigilFor(tier, at, 2.6, 40, SOUL, VIOLET); // effects.enhanced: a summoning circle
        for (int i = 0; i < count; i++) {
            double a = Math.PI * 2 * i / Math.max(1, count);
            Location spot = at.clone().add(Math.cos(a) * 2.2, 0, Math.sin(a) * 2.2);
            Vex v = hollow.summon(p, spot, true, life);
            if (i < 8) plugin.fx().pillar(tier, spot, 0.35, 3.0, 10, SOUL, Color.WHITE); // effects.enhanced: a soul rises at each spawn
            if (v != null && burst) hollow.markBurst(v);
        }
        plugin.skills().grantFullCharge(p);
    }
}
