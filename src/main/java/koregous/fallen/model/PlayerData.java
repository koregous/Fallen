package koregous.fallen.model;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Serialized as JSON into the player's PersistentDataContainer. */
public final class PlayerData {
    public String form = null;            // last chosen monster form
    public boolean alwaysAsk = false;
    public boolean optOut = false;
    public boolean introSeen = false;
    public Map<String, Integer> essence = new HashMap<>();   // per form
    public Map<String, Integer> tiers = new HashMap<>();     // per skill
    public Map<String, Integer> choices = new HashMap<>();   // per active skill (1=A, 2=B)
    public Set<String> milestones = new HashSet<>();
    public Set<String> unlocked = new HashSet<>();           // forms bought with Essence (see UnlockService)
    public long lifetimeKills;
    public int lifetimeEssence;

    // current-night state (persisted so relogging cannot reset the switch window)
    public long nightId = Long.MIN_VALUE;
    public boolean nightActive;
    public boolean nightPending;
    public String nightForm = "human";
    public long windowEndMs;
    public boolean windowClosed;
    public int nightEssence;
    public int nightKills;

    /** Brings data saved under old skill ids up to date. */
    public void migrate() {
        for (Map<String, Integer> m : java.util.List.of(tiers, choices)) {
            rename(m, "glacial_pulse", "cold_snap");
            rename(m, "bone_spear", "soulpiercer");
        }
    }

    private static void rename(Map<String, Integer> m, String from, String to) {
        Integer old = m.remove(from);
        if (old != null) m.putIfAbsent(to, old);
    }

    public Form preferred() { return Form.byId(form); }
    public int tier(Skill s) { return tiers.getOrDefault(s.id(), 0); }
    public void setTier(Skill s, int t) { tiers.put(s.id(), t); }
    public int choice(Skill s) { return choices.getOrDefault(s.id(), 0); }
    public void setChoice(Skill s, int c) { choices.put(s.id(), c); }
    public int essence(Form f) { return essence.getOrDefault(f.id(), 0); }
    public void addEssence(Form f, int n) { essence.put(f.id(), Math.max(0, essence(f) + n)); }
}
