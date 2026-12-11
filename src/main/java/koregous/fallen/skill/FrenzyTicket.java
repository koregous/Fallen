package koregous.fallen.skill;

import org.bukkit.entity.Player;

/**
 * Frenzy stacks offered to one cast. Casting does not spend them: the skill commits the ticket when it actually
 * lands, so a missed Savage Leap or a bolt that hits a wall keeps the player's Frenzy.
 */
public final class FrenzyTicket {
    private final SkillManager manager;
    private final Player player;
    private final int stacks;
    private boolean committed;

    public FrenzyTicket(SkillManager manager, Player player, int stacks) {
        this.manager = manager;
        this.player = player;
        this.stacks = stacks;
    }

    /** Stacks available when the skill was cast (use for damage scaling). */
    public int stacks() { return stacks; }

    public boolean committed() { return committed; }

    /** Spends the stacks. Safe to call more than once. */
    public void commit() {
        if (committed) return;
        committed = true;
        manager.spendFrenzy(player, stacks);
    }
}
