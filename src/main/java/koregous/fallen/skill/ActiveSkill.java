package koregous.fallen.skill;

import koregous.fallen.model.PlayerData;
import org.bukkit.entity.Player;

public interface ActiveSkill {
    /**
     * tier 0..3, choice 0 (none), 1 (A) or 2 (B). The ticket holds the Frenzy stacks the cast may spend; they are
     * only removed when the skill calls {@link FrenzyTicket#commit()} (on a hit, or on cast for skills that always resolve).
     */
    public void cast(Player p, PlayerData d, int tier, int choice, FrenzyTicket ticket);
}
