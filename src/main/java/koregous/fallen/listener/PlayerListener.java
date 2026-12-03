package koregous.fallen.listener;

import koregous.fallen.FallenPlugin;
import koregous.fallen.core.Session;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

public final class PlayerListener implements Listener {
    private final FallenPlugin plugin;

    public PlayerListener(FallenPlugin plugin) { this.plugin = plugin; }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        plugin.hotbar().recover(e.getPlayer()); // server went down in skill mode: put the real items back
        plugin.forms().onJoin(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.forms().onQuit(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getPlayer();
        Session s = plugin.forms().peek(p);
        if (s != null) {
            boolean wasSkillMode = s.skillMode;
            plugin.skills().endTransientStates(p, s);
            if (wasSkillMode) {
                if (e.getKeepInventory()) {
                    // The inventory survives death as it is, panes included, and respawn scrubs the panes. Put the real
                    // items back into their slots now; listing them in getItemsToKeep() was not enough on its own.
                    plugin.hotbar().restoreOnKeptDeath(p, s);
                } else {
                    // The drop list was built from the inventory, which holds our panes. Swap in the real items instead.
                    e.getDrops().addAll(plugin.hotbar().takeForDeath(p, s));
                }
            }
            if (s.xpModified) s.xpModified = false;
        }
        e.getDrops().removeIf(plugin.hotbar()::isPluginItem);
        e.getItemsToKeep().removeIf(plugin.hotbar()::isPluginItem);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        // effects were removed while dead; re-apply shortly after respawn
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            plugin.hotbar().scrub(p); // a kept inventory must not carry our panes into the next life
            Session s = plugin.forms().peek(p);
            if (s != null) plugin.forms().sync(p, s, plugin.store().get(p));
        }, 2L);
    }
}
