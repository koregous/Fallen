package koregous.fallen.progression;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure rules for paying a form unlock with Essence. No Bukkit here, so they can be tested on their own. */
public final class UnlockRules {
    private UnlockRules() {}

    public static int total(Map<String, Integer> balances) {
        int sum = 0;
        for (int v : balances.values()) if (v > 0) sum += v;
        return sum;
    }

    /** Price of a tier (1-based). A tier past the end of the list costs the last entry. */
    public static int costForTier(List<Integer> costs, int tier) {
        if (costs.isEmpty()) return 0;
        int i = Math.max(1, tier) - 1;
        return Math.max(0, costs.get(Math.min(i, costs.size() - 1)));
    }

    /**
     * Splits {@code cost} over the balances: the preferred form first, then the others, largest balance first
     * (ties by id, so the result is stable). Returns how much to take from each form, or null if the balances
     * cannot cover the cost.
     */
    public static Map<String, Integer> plan(int cost, String preferred, Map<String, Integer> balances) {
        if (cost < 0 || total(balances) < cost) return null;
        List<String> order = new ArrayList<>(balances.keySet());
        order.sort(Comparator.comparingInt((String id) -> id.equals(preferred) ? 0 : 1)
                .thenComparingInt(id -> -balances.getOrDefault(id, 0))
                .thenComparing(Comparator.naturalOrder()));
        Map<String, Integer> taken = new LinkedHashMap<>();
        int left = cost;
        for (String id : order) {
            if (left <= 0) break;
            int take = Math.min(left, Math.max(0, balances.getOrDefault(id, 0)));
            if (take > 0) {
                taken.put(id, take);
                left -= take;
            }
        }
        return taken;
    }
}
