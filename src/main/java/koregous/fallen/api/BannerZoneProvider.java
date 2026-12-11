package koregous.fallen.api;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;

/** Implement in Realm (or a bridge) to give Fallen banner-zone awareness. */
public interface BannerZoneProvider {
    boolean isInBannerZone(Player player);

    /** Enemies currently capturing a banner near the player (used by Hunter's Howl tier 3). */
    default Collection<? extends LivingEntity> capturingEnemies(Player player) {
        return List.of();
    }
}
