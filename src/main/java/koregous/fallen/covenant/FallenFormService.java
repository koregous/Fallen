package koregous.fallen.covenant;

import com.fallenserver.fallencovenant.api.service.FormService;
import koregous.fallen.FallenPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Objects;
import java.util.UUID;

/**
 * Fallen's provider of Covenant's {@link FormService}. A player is a monster only while the transformation is
 * live: it is night, they chose (or were forced into) a monster form and the effects are applied. At dawn, after
 * death, or in a world where Fallen is off, they are human again, so the answer follows what other players see.
 * Main thread only, as the contract says.
 */
public final class FallenFormService implements FormService {
    private final FallenPlugin plugin;

    public FallenFormService(FallenPlugin plugin) { this.plugin = plugin; }

    @Override
    public boolean isMonster(UUID player) {
        Objects.requireNonNull(player, "player");
        Player p = Bukkit.getPlayer(player);
        return p != null && plugin.forms().isActive(p);
    }
}
