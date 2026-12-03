package koregous.fallen.form.draugr;

import koregous.fallen.skill.ActiveSkill;
import koregous.fallen.skill.FrenzyTicket;
import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.entity.Player;

/**
 * Skill 3, the Draugr ultimate. For a few seconds you take far less damage and every blow is banked as Grudge, then
 * the whole bank is released in a shockwave. Needs full Frenzy and spends all of it.
 */
public final class ReckoningSkill implements ActiveSkill {
    private static final Skill SK = Skill.RECKONING;
    private final FallenPlugin plugin;
    private final DraugrManager draugr;

    public ReckoningSkill(FallenPlugin plugin, DraugrManager draugr) {
        this.plugin = plugin;
        this.draugr = draugr;
    }

    @Override
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket) {
        Session s = plugin.forms().peek(p);
        if (s == null) return;
        ticket.commit(); // Reckoning always resolves: the Frenzy is spent now
        int ticks = (int) (plugin.tuning().val(SK, "duration-seconds", tier) * 20);
        draugr.startReckoning(p, s, ticks, tier, choice, ticket.stacks());
        plugin.skills().grantFullCharge(p);
    }
}
