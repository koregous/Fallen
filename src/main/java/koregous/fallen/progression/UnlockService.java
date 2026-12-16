package koregous.fallen.progression;

import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import koregous.fallen.model.Skill;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which forms a player may become. Free forms are always open; every other form is bought once with Essence
 * earned as any form the player already has. Players who used a form before this existed keep it.
 */
public final class UnlockService {
    public enum Result { OK, ALREADY, NOT_ENOUGH, DISABLED, NOT_A_FORM }

    public record Outcome(Result result, int cost, int have, Map<String, Integer> spent) {}

    private final FallenPlugin plugin;

    public UnlockService(FallenPlugin plugin) { this.plugin = plugin; }

    public boolean enabled() { return plugin.getConfig().getBoolean("unlock.enabled", true); }

    public boolean isFree(Form f) { return plugin.getConfig().getStringList("unlock.free").contains(f.id()); }

    public int tier(Form f) { return plugin.getConfig().getInt("unlock.tiers." + f.id(), 2); }

    public int cost(Form f) {
        List<Integer> costs = plugin.getConfig().getIntegerList("unlock.tier-costs");
        if (costs.isEmpty()) costs = List.of(40, 90, 160);
        return UnlockRules.costForTier(costs, tier(f));
    }

    /** Whether the player may become this form. Adds forms they clearly used before to their unlocked set. */
    public boolean owns(PlayerData d, Form f) {
        if (!f.isMonster() || !enabled() || isFree(f)) return true;
        if (d.unlocked == null) d.unlocked = new HashSet<>();
        if (d.unlocked.contains(f.id())) return true;
        if (usedBefore(d, f)) {
            d.unlocked.add(f.id());
            return true;
        }
        return false;
    }

    private boolean usedBefore(PlayerData d, Form f) {
        // nightForm is only a night-mode record. In permanent mode it can be a stale leftover, so it proves nothing.
        boolean nightFormCounts = !plugin.forms().permanent();
        if (f.id().equals(d.form) || (nightFormCounts && f.id().equals(d.nightForm)) || d.essence(f) > 0) return true;
        for (Skill s : Skill.forForm(f)) if (d.tier(s) > 0) return true;
        return false;
    }

    /** Keeps what players already had when this system arrived. Run on join. */
    public void grandfather(Player p) {
        PlayerData d = plugin.store().get(p);
        for (Form f : Form.monsters()) owns(d, f);
        plugin.store().save(p);
    }

    /** Owned, or open because this is the free first pick and any form may be the starter. */
    public boolean available(PlayerData d, Form f) {
        if (owns(d, f)) return true;
        return plugin.getConfig().getBoolean("unlock.starter-any", true)
                && plugin.forms().permanent() && plugin.forms().firstChoicePending(d);
    }

    /** Admin grant: no cost. */
    public void grant(PlayerData d, Form f) {
        if (!f.isMonster()) return;
        if (d.unlocked == null) d.unlocked = new HashSet<>();
        d.unlocked.add(f.id());
    }

    public List<Form> owned(PlayerData d) {
        List<Form> out = new ArrayList<>();
        for (Form f : Form.monsters()) if (owns(d, f)) out.add(f);
        return out;
    }

    /** Essence the player can spend: the sum over every form they own. */
    public int spendable(PlayerData d) {
        int sum = 0;
        for (Form o : Form.monsters()) if (owns(d, o)) sum += Math.max(0, d.essence(o));
        return sum;
    }

    /**
     * Takes {@code cost} Essence from the forms the player owns, the form they currently wear first and then the
     * largest balance first. Returns what was taken per form id, or null (and takes nothing) if they cannot afford it.
     */
    public Map<String, Integer> charge(PlayerData d, int cost) {
        Map<String, Integer> balances = new LinkedHashMap<>();
        for (Form o : Form.monsters()) {
            if (owns(d, o) && d.essence(o) > 0) balances.put(o.id(), d.essence(o));
        }
        Map<String, Integer> plan = UnlockRules.plan(cost, d.form, balances);
        if (plan == null) return null;
        for (Map.Entry<String, Integer> e : plan.entrySet()) d.addEssence(Form.byId(e.getKey()), -e.getValue());
        return plan;
    }

    public Outcome unlock(Player p, Form f) {
        PlayerData d = plugin.store().get(p);
        if (!f.isMonster()) return new Outcome(Result.NOT_A_FORM, 0, 0, Map.of());
        if (!enabled()) return new Outcome(Result.DISABLED, 0, 0, Map.of());
        if (owns(d, f)) return new Outcome(Result.ALREADY, 0, 0, Map.of());

        int cost = cost(f);
        Map<String, Integer> balances = new LinkedHashMap<>();
        for (Form o : Form.monsters()) {
            if (o != f && owns(d, o) && d.essence(o) > 0) balances.put(o.id(), d.essence(o));
        }
        Map<String, Integer> plan = UnlockRules.plan(cost, d.form, balances);
        if (plan == null) return new Outcome(Result.NOT_ENOUGH, cost, UnlockRules.total(balances), Map.of());

        for (Map.Entry<String, Integer> e : plan.entrySet()) d.addEssence(Form.byId(e.getKey()), -e.getValue());
        grant(d, f);
        plugin.store().save(p);
        p.saveData(); // a purchase should survive a crash
        return new Outcome(Result.OK, cost, UnlockRules.total(balances), plan);
    }
}
