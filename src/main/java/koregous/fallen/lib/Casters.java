package koregous.fallen.lib;

import koregous.fallen.core.Session;
import koregous.fallen.model.Form;
import org.bukkit.entity.Player;

/** Checks every delayed or repeating skill task has to make. */
public final class Casters {
    private Casters() { }

    /**
     * True when a wind-up or channel that began on {@code started} must stop: the player left or died, the
     * transformation ended or restarted, or the form changed.
     *
     * @param current the player's session now ({@code plugin.forms().peek(p)}), may be null
     */
    public static boolean interrupted(Player p, Session started, Session current, Form form) {
        return current == null || current != started || !p.isOnline() || p.isDead()
                || !current.effectsApplied || current.form != form;
    }
}
