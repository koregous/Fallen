package koregous.fallen.progression;

import java.util.List;

/**
 * Pure rules for changing form in permanent mode. No Bukkit here, so they can be tested on their own
 * (see {@code SwitchRulesCheck} under src/test). Paying uses the same pooled plan as unlocks ({@link UnlockRules}).
 */
public final class SwitchRules {
    private SwitchRules() {}

    /** What a change of form comes to. */
    public enum Decision {
        /** The player already is that form: nothing happens, nothing is charged. */
        SAME,
        /** The free first choice. No cost and no cooldown. */
        FIRST_FREE,
        /** Changed too recently. */
        COOLDOWN,
        /** Allowed and costs nothing (becoming human). Starts the cooldown. */
        FREE,
        /** Allowed and costs Essence the player does not have. */
        NOT_ENOUGH,
        /** Allowed: charge the cost, then start the cooldown. */
        PAY
    }

    /** Essence to become a form of the given price tier (1-based). A tier past the end of the list costs the last entry. */
    public static int costForTier(List<Integer> costByTier, int tier) {
        return UnlockRules.costForTier(costByTier, tier);
    }

    /**
     * Order matters: re-selecting the current form is always free and never blocked by the cooldown; the first
     * choice is free and ignores the cooldown; after that the cooldown is checked before the price.
     *
     * @param cost      what the target form costs (0 for becoming human)
     * @param spendable the player's pooled Essence over every form they own
     */
    public static Decision decide(boolean sameForm, boolean firstChoice, boolean cooling, int cost, int spendable) {
        if (sameForm) return Decision.SAME;
        if (firstChoice) return Decision.FIRST_FREE;
        if (cooling) return Decision.COOLDOWN;
        if (cost <= 0) return Decision.FREE;
        if (spendable < cost) return Decision.NOT_ENOUGH;
        return Decision.PAY;
    }
}
