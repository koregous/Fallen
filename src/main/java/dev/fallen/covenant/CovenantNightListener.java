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
        // Permanent mode never reacts to dusk, but the stored night id still has to advance: if the server is
        // switched back to night mode, a stale id would resume an old night with an old form.
        plugin.clock().onCovenantNightStart(event.getWorld());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onNightEnd(NightEndEvent event) {
        if (plugin.forms().permanent()) return; // forms do not end at dawn (Adversary's fake dawns included)
        plugin.clock().onCovenantNightEnd(event.getWorld());
    }
}
