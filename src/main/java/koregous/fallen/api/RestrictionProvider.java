package koregous.fallen.api;

import org.bukkit.entity.Player;

/** Implement to block skill casting (e.g. siege restrictions). */
public interface RestrictionProvider {
    boolean isCastingRestricted(Player player);
}
