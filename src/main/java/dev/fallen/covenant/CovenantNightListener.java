package dev.fallen.covenant;

import com.fallenserver.fallencovenant.api.event.NightEndEvent;
import com.fallenserver.fallencovenant.api.event.NightStartEvent;
import dev.fallen.FallenPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public final class CovenantNightListener implements Listener {
    private final FallenPlugin plugin;

    public CovenantNightListener(FallenPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onNightStart(NightStartEvent event) {
        plugin.clock().onCovenantNightStart(event.getWorld());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onNightEnd(NightEndEvent event) {
        plugin.clock().onCovenantNightEnd(event.getWorld());
    }
}
