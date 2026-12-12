package koregous.fallen.form.wraith;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.entity.Player;
import org.bukkit.Color;

/**
 * Skill 2: a few seconds of invisibility. Mobs lose track of you (see {@link WraithManager}). Attacking breaks it,
 * and the hit that breaks it is a guaranteed backstab. Taking damage breaks it too, unless tier 3.
 */
public final class HollowCloakSkill implements ActiveSkill {
    private static final Skill SK = Skill.HOLLOW_CLOAK;
    private final FallenPlugin plugin;
    private final WraithManager wraith;

    public HollowCloakSkill(FallenPlugin plugin, WraithManager wraith) {
        this.plugin = plugin;
        this.wraith = wraith;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        var t = plugin.tuning();
        int ticks = (int) (t.val(SK, "duration-seconds", tier) * 20);
        boolean survives = tier >= 3;
        // tier 2A: faster while cloaked (as long as the cloak lasts)
        int speed = tier >= 2 && choice == 1 ? ticks : 0;
        wraith.startCloak(p, s, ticks, survives, speed);
        plugin.fx().trail(tier, p.getLocation(), Color.fromRGB(140, 60, 220), Color.fromRGB(25, 5, 45)); // effects.enhanced: violet to dark purple fading trail on cast
        plugin.skills().grantFullCharge(p);
    }
}
