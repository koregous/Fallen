package koregous.fallen.progression;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plain-Java checks for the pure rules ({@link SwitchRules}, {@link UnlockRules}). No test framework is needed:
 * <pre>
 *   javac -d /tmp/chk src/main/java/koregous/fallen/progression/SwitchRules.java src/main/java/koregous/fallen/progression/UnlockRules.java \
 *         src/test/java/koregous/fallen/progression/SwitchRulesCheck.java
 *   java -cp /tmp/chk koregous.fallen.progression.SwitchRulesCheck
 * </pre>
 * Exits non-zero on the first failure.
 */
public final class SwitchRulesCheck {
    private static int checks;

    public static void main(String[] args) {
        List<Integer> costs = List.of(5, 10, 15);
        eq(5, SwitchRules.costForTier(costs, 1), "tier 1");
        eq(10, SwitchRules.costForTier(costs, 2), "tier 2");
        eq(15, SwitchRules.costForTier(costs, 3), "tier 3");
        eq(15, SwitchRules.costForTier(costs, 9), "tier past the end costs the last entry");
        eq(5, SwitchRules.costForTier(costs, 0), "tier below 1 clamps to tier 1");
        eq(0, SwitchRules.costForTier(List.of(), 2), "empty list is free");

        // decide(same, first, cooling, cost, spendable)
        is(SwitchRules.Decision.SAME, SwitchRules.decide(true, false, true, 10, 0), "same form beats cooldown and price");
        is(SwitchRules.Decision.SAME, SwitchRules.decide(true, true, false, 10, 99), "same form beats first choice");
        is(SwitchRules.Decision.FIRST_FREE, SwitchRules.decide(false, true, true, 15, 0), "first choice ignores cooldown and price");
        is(SwitchRules.Decision.COOLDOWN, SwitchRules.decide(false, false, true, 5, 99), "cooldown blocks a change you could afford");
        is(SwitchRules.Decision.COOLDOWN, SwitchRules.decide(false, false, true, 0, 0), "cooldown blocks even becoming human");
        is(SwitchRules.Decision.FREE, SwitchRules.decide(false, false, false, 0, 0), "human is free");
        is(SwitchRules.Decision.NOT_ENOUGH, SwitchRules.decide(false, false, false, 10, 9), "one Essence short");
        is(SwitchRules.Decision.PAY, SwitchRules.decide(false, false, false, 10, 10), "exactly enough pays");
        is(SwitchRules.Decision.PAY, SwitchRules.decide(false, false, false, 10, 500), "plenty pays");

        // Paying uses the unlock plan: the worn form first, then the largest balance.
        Map<String, Integer> bal = new LinkedHashMap<>();
        bal.put("lycan", 3);
        bal.put("fiend", 8);
        bal.put("ghoul", 4);
        Map<String, Integer> plan = UnlockRules.plan(10, "lycan", bal);
        eq(3, plan.get("lycan"), "worn form is drained first");
        eq(7, plan.get("fiend"), "then the largest balance");
        eq(2, plan.size(), "and nothing else is touched");
        if (UnlockRules.plan(16, "lycan", bal) != null) fail("a plan over the pooled total must be null");
        checks++;

        System.out.println("OK, " + checks + " checks passed");
    }

    private static void eq(int want, int got, String what) {
        checks++;
        if (want != got) fail(what + ": want " + want + ", got " + got);
    }

    private static void is(Object want, Object got, String what) {
        checks++;
        if (want != got) fail(what + ": want " + want + ", got " + got);
    }

    private static void fail(String msg) {
        System.err.println("FAIL: " + msg);
        System.exit(1);
    }
}
