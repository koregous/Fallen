package koregous.fallen.progression;

import koregous.fallen.core.Session;
import koregous.fallen.FallenPlugin;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;

import java.util.List;

/**
 * Changing form in permanent mode: a small Essence price by the target form's price tier, a cooldown, and free
 * exceptions (becoming human, re-selecting the current form, the first choice). Wraps {@link SwitchRules} with
 * config and player data. Paid from the same pool as unlocks (the worn form's Essence first, then the largest).
 */
public final class SwitchService {
    private final FallenPlugin plugin;

    public SwitchService(FallenPlugin plugin) { this.plugin = plugin; }

    /** Essence to become {@code target}. Human is always free. */
    public int cost(Form target) {
        if (!target.isMonster()) return 0;
        List<Integer> costs = plugin.getConfig().getIntegerList("switch.cost-by-tier");
        if (costs.isEmpty()) costs = List.of(5, 10, 15);
        return SwitchRules.costForTier(costs, plugin.unlocks().tier(target));
    }

    public long cooldownMs() {
        return Math.max(0L, plugin.getConfig().getLong("switch.cooldown-seconds", 30)) * 1000L;
    }

    public SwitchRules.Decision decide(Session s, PlayerData d, Form target, boolean firstChoice, long now) {
        return SwitchRules.decide(target == s.form, firstChoice, now < s.switchReadyAt,
                cost(target), plugin.unlocks().spendable(d));
    }

    /** Takes the price from the pooled Essence. Returns false (and takes nothing) if the player cannot cover it. */
    public boolean pay(PlayerData d, int cost) {
        return cost <= 0 || plugin.unlocks().charge(d, cost) != null;
    }

    public void startCooldown(Session s, long now) { s.switchReadyAt = now + cooldownMs(); }

    public int secondsLeft(Session s, long now) {
        return (int) Math.max(0, Math.ceil((s.switchReadyAt - now) / 1000.0));
    }
}
