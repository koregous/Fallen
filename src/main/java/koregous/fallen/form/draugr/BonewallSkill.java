package koregous.fallen.form.draugr;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * Skill 1: a ward of bone a couple of blocks in front of you. It blocks projectiles, shoves enemies away from its
 * plane and softens blows that come from its front while you stand behind it. Half of what it absorbs becomes Grudge.
 */
public final class BonewallSkill implements ActiveSkill {
    private static final Skill SK = Skill.BONEWALL;
    private final FallenPlugin plugin;
    private final DraugrManager draugr;

    public BonewallSkill(FallenPlugin plugin, DraugrManager draugr) {
        this.plugin = plugin;
        this.draugr = draugr;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();
        boolean wide = tier >= 2 && choice == 1;
        boolean shards = tier >= 2 && choice == 2;
        double half = t.val(SK, "width", tier) / 2.0;
        double push = t.flat(SK, "push-strength", 0.35);
        if (wide) {
            half *= t.flat(SK, "branch-a-width-mult", 1.5);
            push = t.flat(SK, "branch-a-push-strength", 0.8);
        }
        int ticks = (int) (t.val(SK, "duration-seconds", tier) * 20);

        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1.0e-4) dir = new Vector(0, 0, 1);
        dir.normalize();
        Location center = p.getLocation().add(dir.clone().multiply(t.flat(SK, "distance", 2.5)));
        draugr.startWall(p, s, center, dir, half, ticks, shards, push);
        plugin.skills().grantFullCharge(p);
    }
}
