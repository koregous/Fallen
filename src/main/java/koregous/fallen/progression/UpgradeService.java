package koregous.fallen.progression;

import koregous.fallen.core.Session;
import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.entity.Player;

import java.util.List;

public final class UpgradeService {
    public enum Result { OK, ALREADY_OWNED, NEED_PREVIOUS, NEED_CHOICE, NOT_ENOUGH, INVALID }

    private final FallenPlugin plugin;

    public UpgradeService(FallenPlugin plugin) { this.plugin = plugin; }

    public int cost(Skill s, int tier) {
        List<Integer> list = plugin.getConfig().getIntegerList(s.isPassive() ? "upgrades.passive-costs" : "upgrades.costs");
        if (list.isEmpty()) return 10 * tier;
        return list.get(Math.min(Math.max(tier - 1, 0), list.size() - 1));
    }

    /** choice: 1 = A, 2 = B (only meaningful for active skills at tier 2). */
    public Result buy(Player p, Skill s, int tier, int choice) {
        if (tier < 1 || tier > 3) return Result.INVALID;
        PlayerData d = plugin.store().get(p);
        int cur = d.tier(s);
        if (cur >= tier) return Result.ALREADY_OWNED;
        if (cur != tier - 1) return Result.NEED_PREVIOUS;
        if (tier == 2 && s.isActive() && choice != 1 && choice != 2) return Result.NEED_CHOICE;
        Form f = s.form();
        int cost = cost(s, tier);
        if (d.essence(f) < cost) return Result.NOT_ENOUGH;

        d.addEssence(f, -cost);
        d.setTier(s, tier);
        if (tier == 2 && s.isActive()) d.setChoice(s, choice);

        Session sess = plugin.forms().peek(p);
        if (sess != null && !sess.cd(s).held) sess.resetCd(s); // a running Hunting Ground keeps its paused cooldown
        plugin.forms().refreshPassives(p);
        plugin.store().save(p);
        plugin.milestones().grant(p, "tier_1");
        return Result.OK;
    }

    /** Admin: reset all upgrades and refund Essence spent. */
    public void respec(Player p) {
        PlayerData d = plugin.store().get(p);
        for (Skill s : Skill.values()) {
            int t = d.tier(s);
            for (int i = 1; i <= t; i++) d.addEssence(s.form(), cost(s, i));
        }
        d.tiers.clear();
        d.choices.clear();
        Session sess = plugin.forms().peek(p);
        if (sess != null) for (Skill s : Skill.values()) sess.resetCd(s);
        plugin.forms().refreshPassives(p);
        plugin.store().save(p);
    }
}
